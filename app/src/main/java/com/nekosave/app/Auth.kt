package com.nekosave.app

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

class AppError(message: String) : Exception(message)

/** Đăng nhập Google bằng OAuth + PKCE qua trình duyệt, chỉ xin quyền drive.file. */
class Auth(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("auth", Context.MODE_PRIVATE)
    private var access: String? = null
    private var expires = 0L
    var verifier = ""
    var clientId = ""
    val redirect get() = "${ctx.packageName}:/oauth2redirect"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Địa chỉ trang đăng nhập; giữ lại verifier để đổi mã sau. */
    fun loginUrl(id: String): Uri {
        clientId = id
        val raw = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val flags = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        verifier = Base64.encodeToString(raw, flags)
        val challenge = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()), flags)
        return Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon()
            .appendQueryParameter("client_id", id)
            .appendQueryParameter("redirect_uri", redirect)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", "https://www.googleapis.com/auth/drive.file")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .build()
    }

    private fun token(params: Map<String, String>): JSONObject {
        val c = URL("https://oauth2.googleapis.com/token").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20000; c.readTimeout = 20000
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.outputStream.use { it.write(params.entries.joinToString("&") { e -> "${e.key}=${enc(e.value)}" }.toByteArray()) }
        val text = (if (c.responseCode >= 400) c.errorStream else c.inputStream).bufferedReader().use { it.readText() }
        val j = try { JSONObject(text) } catch (e: Exception) { JSONObject() }
        if (j.has("error")) {
            if (j.optString("error") == "invalid_grant") throw AppError("LOGIN")
            throw AppError(j.optString("error_description", j.optString("error")))
        }
        return j
    }

    /** Gọi trên luồng nền sau khi Google trả mã về. */
    fun finish(code: String, id: String, ver: String) {
        val j = token(mapOf("client_id" to id, "code" to code, "code_verifier" to ver,
            "grant_type" to "authorization_code", "redirect_uri" to redirect))
        val refresh = j.optString("refresh_token")
        if (refresh.isEmpty() || !j.has("access_token")) throw AppError("Google không trả về quyền truy cập")
        prefs.edit().putString("client", id).putString("refresh", refresh).apply()
        access = j.getString("access_token"); expires = System.currentTimeMillis() + j.optLong("expires_in", 3000) * 1000
    }

    @Synchronized
    fun accessToken(): String {
        if (access != null && expires - 60000 > System.currentTimeMillis()) return access!!
        val r = prefs.getString("refresh", null); val id = prefs.getString("client", null)
        if (r == null || id == null) throw AppError("LOGIN")
        val j = token(mapOf("client_id" to id, "refresh_token" to r, "grant_type" to "refresh_token"))
        if (!j.has("access_token")) throw AppError("LOGIN")
        access = j.getString("access_token"); expires = System.currentTimeMillis() + j.optLong("expires_in", 3000) * 1000
        return access!!
    }

    fun signOut() { prefs.edit().clear().apply(); access = null }
}
