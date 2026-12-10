# Mèo tiết kiệm / NekoSave cho Android (Samsung One UI)

## 1. Build file APK trên GitHub (máy Ubuntu, thường 3 đến 5 phút)
1. Tạo repo mới (private cũng được), ví dụ `nekosave-android`.
2. Giải nén zip, upload **toàn bộ** nội dung lên repo, nhớ có `neko.keystore`, thư mục `app` và `.github`. Nếu kéo thả không lên `.github`: vào tab **Actions > set up a workflow yourself**, dán nội dung `android.yml.txt`.
3. Tab **Actions > Build APK > Run workflow**.
4. Xong thì mở lần chạy đó, phần **Artifacts** tải `NekoSave-apk` (zip, bên trong là `app-release.apk`).
5. Lỗi thì chụp 30 dòng cuối của bước **Build** gửi tao.

(Có sẵn Android Studio hoặc Gradle trên máy: mở thư mục, chạy `gradle :app:assembleRelease`, APK nằm ở `app/build/outputs/apk/release/`.)

## 2. Cài lên Samsung
Chép APK sang điện thoại, mở bằng **Tệp của tôi (My Files)**. Máy hỏi quyền "Cài đặt ứng dụng không rõ nguồn": bật cho My Files. Nếu Google Play Protect cảnh báo thì chọn **Cài đặt dù sao (Install anyway)**.
Bản sau cài đè lên bản trước được, dữ liệu giữ nguyên, vì dùng cùng khoá `neko.keystore`. **Giữ file này cẩn thận**, mất là phải gỡ app cài lại.

## 3. Sync Google bằng Apps Script (không cần Google Cloud, không hết hạn 7 ngày)
Làm theo file `HUONG-DAN-APPS-SCRIPT.md`: dán `Code.gs` vào Apps Script, đổi TOKEN, Deploy. Rồi trong app: **Cài đặt > Google Sheet / Drive > Cấu hình**, dán URL `/exec` và TOKEN. Mày đã làm cho bản web thì dùng lại đúng URL và TOKEN cũ, không cần làm lại.
(Bản app này không còn dùng đăng nhập Google trực tiếp nữa, nên bỏ qua mọi bước tạo Client ID.)

## 4. Có gì trong bản Android
- Tên theo ngôn ngữ máy: tiếng Việt "Mèo tiết kiệm", còn lại "NekoSave".
- Icon adaptive hợp One UI: nền da nâu có đường may, mèo nằm trong vùng an toàn nên không bị cắt dù Samsung bo kiểu nào. Có thêm lớp một màu cho **Themed icons** (Android 13+, bật trong Hình nền và phong cách > Biểu tượng).
- Vuốt ngang đổi tab, hiệu ứng chuyển tab và popup, rung nhẹ khi đổi tab.
- Khoá app bằng vân tay / khuôn mặt của Samsung, có PIN dự phòng. Khi bật khoá, màn hình đa nhiệm bị che và không chụp màn hình được lúc rời app.
- Chọn người mượn từ danh bạ (không xin quyền đọc toàn bộ danh bạ), xuất file JSON qua menu chia sẻ.
- Nút Back đóng popup trước, rồi mới thu app xuống nền.
- Backup lên Google qua Apps Script, giá vàng và coin app tự lấy (giá vàng không cần script).

## 5. Chuyển dữ liệu từ bản web
Bản web: **Cài đặt > Xuất file JSON**. Bản app: **Cài đặt > Nhập file JSON**.
