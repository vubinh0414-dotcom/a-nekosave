package com.nekosave.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.util.Base64
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class MainActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private lateinit var auth: Auth
    private val io = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())
    private val stateFile get() = File(filesDir, "state.json")

    private class Pending(val reply: (Boolean, String) -> Unit, val clientId: String, val verifier: String)
    private var pendingAuth: Pending? = null
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var contactReply: ((Boolean, String) -> Unit)? = null
    private var themeSetting = ""

    private val pickFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        fileCb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data)); fileCb = null
    }
    private val pickContact = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val reply = contactReply ?: return@registerForActivityResult; contactReply = null
        var name = ""; var phone = ""
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null) {
            contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use {
                if (it.moveToFirst()) { name = it.getString(0) ?: ""; phone = it.getString(1) ?: "" }
            }
        }
        reply(true, JSONObject().put("name", name).put("phone", phone).toString())
    }

    // ---------- khởi động ----------
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        auth = Auth(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        web = WebView(this)
        web.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setContentView(web)
        ViewCompat.setOnApplyWindowInsetsListener(web) { v, insets ->
            val i = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(i.left, i.top, i.right, i.bottom); insets
        }
        themeSetting = readTheme(); applyBars()

        web.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true
            allowFileAccess = false; allowContentAccess = false
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? = loader.shouldInterceptRequest(r.url)
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                if (r.url.host == WebViewAssetLoader.DEFAULT_DOMAIN) return false
                try { startActivity(Intent(Intent.ACTION_VIEW, r.url)) } catch (e: Exception) {}
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onJsAlert(v: WebView, url: String, message: String, result: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity).setMessage(message)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
                    .setOnCancelListener { result.cancel() }.show(); return true
            }
            override fun onJsConfirm(v: WebView, url: String, message: String, result: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity).setMessage(message)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
                    .setNegativeButton(android.R.string.cancel) { _, _ -> result.cancel() }
                    .setOnCancelListener { result.cancel() }.show(); return true
            }
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null); fileCb = cb
                try { pickFile.launch(p.createIntent()) } catch (e: Exception) { fileCb = null; cb.onReceiveValue(null) }
                return true
            }
        }
        web.addJavascriptInterface(Native(), "NekoNative")
        web.setBackgroundColor(ContextCompat.getColor(this, R.color.paper))
        web.loadUrl("https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/web/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                web.evaluateJavascript("(()=>{const d=document.querySelector('#dlg');if(d&&d.open){closeDlg();return 1}return 0})()") {
                    if (it != "1") moveTaskToBack(true)
                }
            }
        })
    }

    // ---------- giao diện hệ thống ----------
    private fun readTheme(): String = try {
        JSONObject(stateFile.readText()).optString("taisan.theme", "").trim('"')
    } catch (e: Exception) { "" }

    private fun applyBars() {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val dark = themeSetting == "dark" || (themeSetting != "light" && night)
        val bg = Color.parseColor(if (dark) "#171110" else "#E8E0D2")
        window.decorView.setBackgroundColor(bg); web.setBackgroundColor(bg)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
        }
    }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); applyBars() }

    // ---------- vòng đời ----------
    private fun hasLock() = try { JSONObject(stateFile.readText()).has("taisan.lock") } catch (e: Exception) { false }
    override fun onPause() {
        // có khoá app thì che xem trước ở màn hình đa nhiệm và chặn chụp màn hình khi rời app
        if (hasLock()) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        web.onPause(); super.onPause()
    }
    override fun onResume() {
        super.onResume(); web.onResume()
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        main.postDelayed({ // đóng trình duyệt đăng nhập mà chưa xong
            pendingAuth?.let { pendingAuth = null; it.reply(false, JSONObject.quote("đã huỷ")) }
        }, 900)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val p = pendingAuth ?: return
        val uri = intent.data ?: return
        if (uri.scheme != packageName) return
        pendingAuth = null
        val err = uri.getQueryParameter("error"); val code = uri.getQueryParameter("code")
        if (code == null) { p.reply(false, JSONObject.quote(err ?: "Google không trả mã đăng nhập")); return }
        io.execute {
            try { auth.finish(code, p.clientId, p.verifier); p.reply(true, "true") }
            catch (e: Exception) { p.reply(false, JSONObject.quote(e.message ?: "lỗi đăng nhập")) }
        }
    }

    // ---------- cầu nối với trang web ----------
    private fun lit(v: Any?): String = if (v == null) "null" else JSONArray().put(v).toString().let { it.substring(1, it.length - 1) }

    inner class Native {
        @JavascriptInterface fun name(): String = getString(R.string.app_name)
        @JavascriptInterface fun restore(): String = try { stateFile.readText().ifBlank { "{}" } } catch (e: Exception) { "{}" }

        @JavascriptInterface fun call(id: Int, msg: String) {
            val m = JSONObject(msg)
            val reply: (Boolean, String) -> Unit = { ok, js ->
                main.post { web.evaluateJavascript("__nekoReply($id,$ok,$js)", null) }
            }
            val ok = { v: Any? -> reply(true, lit(v)) }
            val err = { s: String -> reply(false, JSONObject.quote(s)) }
            try { dispatch(m.getString("op"), m, reply, ok, err) } catch (e: Exception) { err(e.message ?: "lỗi") }
        }
    }

    private fun dispatch(op: String, m: JSONObject, reply: (Boolean, String) -> Unit, ok: (Any?) -> Unit, err: (String) -> Unit) {
        when (op) {
            "http" -> io.execute { http(m, ok, err) }
            "signIn" -> main.post {
                val id = m.optString("clientId")
                val url = auth.loginUrl(id)
                pendingAuth = Pending(reply, id, auth.verifier)
                try { CustomTabsIntent.Builder().build().launchUrl(this, url) }
                catch (e: Exception) { pendingAuth = null; err("không mở được trang đăng nhập") }
            }
            "signOut" -> { auth.signOut(); ok(true) }
            "persist" -> io.execute {
                try { val f = File(filesDir, "state.json.tmp"); f.writeText(m.getJSONObject("data").toString()); f.renameTo(stateFile) } catch (e: Exception) {}
                themeSetting = readTheme(); ok(true)
            }
            "pbkdf2" -> io.execute {
                val salt = Base64.decode(m.optString("salt"), Base64.DEFAULT)
                val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(PBEKeySpec(m.optString("pin").toCharArray(), salt, 150000, 256)).encoded
                ok(Base64.encodeToString(key, Base64.NO_WRAP))
            }
            "bioAvailable" -> main.post {
                ok(BiometricManager.from(this).canAuthenticate(AUTHS) == BiometricManager.BIOMETRIC_SUCCESS)
            }
            "bio" -> main.post { bio(ok, err) }
            "contact" -> main.post {
                contactReply = reply
                pickContact.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
            }
            "share" -> io.execute { share(m.optString("name", "neko.json"), m.optString("text")); ok(true) }
            "haptic" -> main.post { web.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); ok(true) }
            "theme" -> main.post { themeSetting = m.optString("t"); applyBars(); ok(true) }
            else -> err("unknown op")
        }
    }

    private val AUTHS = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK

    private fun bio(ok: (Any?) -> Unit, err: (String) -> Unit) {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) = ok(true)
            override fun onAuthenticationError(code: Int, s: CharSequence) = err(s.toString())
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.bio_title))
            .setNegativeButtonText(getString(R.string.use_pin))
            .setAllowedAuthenticators(AUTHS).build())
    }

    private fun share(name: String, text: String) {
        val dir = File(cacheDir, "share").apply { mkdirs() }
        val file = File(dir, name.replace("/", "-")).apply { writeText(text) }
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/json")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        main.post { startActivity(Intent.createChooser(send, getString(R.string.share_title))) }
    }

    /** Gọi mạng (Drive, giá coin, giá vàng) không dính CORS. */
    private fun http(m: JSONObject, ok: (Any?) -> Unit, err: (String) -> Unit) {
        try {
            val url = URL(m.getString("url"))
            val host = url.host
            val google = host == "www.googleapis.com"
            if (url.protocol != "https" || !(google || host == "api.coingecko.com" || host == "api.coinbase.com" || host == "giavang.org" || host == "script.google.com" || host == "script.googleusercontent.com"))
                return err("địa chỉ không được phép")
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 20000; c.readTimeout = 25000
            val method = m.optString("method", "GET")
            // HttpURLConnection không có PATCH; Google chấp nhận header này thay thế
            c.requestMethod = if (method == "PATCH") "POST" else method
            if (method == "PATCH") c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            m.optJSONObject("headers")?.let { h -> h.keys().forEach { k -> c.setRequestProperty(k, h.getString(k)) } }
            if (host == "giavang.org") c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
            if (google) c.setRequestProperty("Authorization", "Bearer " + auth.accessToken())
            val body = m.optString("body")
            if (body.isNotEmpty()) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) } }
            val code = c.responseCode
            val text = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            ok(JSONObject().put("status", code).put("body", text))
        } catch (e: AppError) { err(e.message ?: "LOGIN") }
        catch (e: Exception) { err("không có mạng hoặc máy chủ không trả lời") }
    }
}
