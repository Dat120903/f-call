# 📞 F-Call - Hệ Thống Telesale & Quản Lý Cuộc Gọi

Hệ thống bao gồm 2 thành phần chính: **Ứng dụng Android** (dành cho nhân viên Telesale) và **Admin Dashboard Web** (dành cho quản lý).

## 1. Cấu Trúc Dự Án
- `app/` - Source code Android App (Kotlin)
- `fcall-admin/` - Source code Admin Dashboard (Next.js 15 + Prisma + Socket.IO)
- `magisk_module/` - Template để đóng gói App thành module hệ thống Magisk

## 2. Những Gì Bạn Cần Cài Đặt / Tải Về
1. **Android Studio**: Để mở, chỉnh sửa và build App Android.
2. **Node.js (v18+)**: Để chạy và build Admin Dashboard.
3. **Môi trường VPS**: Ubuntu Linux để host Admin Dashboard.

## 3. Hướng Dẫn Vận Hành

### App Android
1. Mở thư mục gốc bằng Android Studio.
2. Build APK (dùng debug keystore mặc định).
3. Chạy file `create_magisk_zip.ps1` (bằng PowerShell) để tự động đóng gói APK thành Magisk Module `.zip`.
4. Cài file zip qua Magisk Manager trên điện thoại đã Root.

### Admin Dashboard
1. Chạy `deploy.bat` để tự động đóng gói code và upload lên VPS (yêu cầu cấu hình SSH key trước).
2. Trên VPS, dùng PM2 để quản lý tiến trình: `pm2 restart fcall-admin`.

## 4. Chú Ý Quan Trọng
- **Credentials & API URL**: Các URL API và Socket.IO được lưu cứng trong code Android (`AppModule.kt`, `SocketManager.kt`).
- Cấu hình auto-update của App được định nghĩa trong file `version.json` nằm trên VPS.
