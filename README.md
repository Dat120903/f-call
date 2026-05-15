# DỰ ÁN 1: F-CALL — ỨNG DỤNG ANDROID TELESALE

---

## 1. Tài Liệu Kỹ Thuật

### 1.1 Tổng quan
F-Call là ứng dụng Android dành cho đội ngũ Telesale. App tự động hiển thị thông tin khách hàng khi gọi/nhận cuộc gọi, ghi âm, gắn tag kết quả (Chốt đơn, Hẹn gọi lại, Sai số...), và đồng bộ dữ liệu lên server qua API + Socket.IO real-time.

- **Người dùng cuối:** Nhân viên Telesale
- **Version hiện tại:** `2.2.7` (versionCode `228`)
- **Package name:** `com.fcall.app.fix`
- **Triển khai bằng:** Magisk Module (cài như app hệ thống)

### 1.2 Tech Stack

| Thành phần | Công nghệ |
|---|---|
| Ngôn ngữ | Kotlin |
| Min SDK | 26 (Android 8.0) |
| Target SDK | 34 (Android 14) |
| DI | Dagger Hilt 2.51.1 |
| Database | Room (SQLite) |
| Network | Retrofit 2.9.0 + OkHttp 4.12.0 |
| Real-time | Socket.IO Client 2.1.0 |
| Background | WorkManager + Foreground Service |
| Build | Gradle (Java 17) |

### 1.3 Kiến trúc & Cấu trúc thư mục

```text
C:\Users\thanh\F-Call\
├── app\src\main\java\com\fcall\app\
│   ├── FCallApplication.kt          ← Entry point, Hilt setup
│   ├── core\                         ← Business Logic
│   │   ├── CallManager.kt           ← ⭐ TRUNG TÂM ĐIỀU KHIỂN (40KB, file quan trọng nhất)
│   │   ├── AppUpdateManager.kt      ← Auto-update APK từ server
│   │   ├── SystemCallRecorder.kt    ← Ghi âm cuộc gọi
│   │   ├── SystemWiper.kt           ← Xóa log cuộc gọi khỏi hệ thống
│   │   ├── RootManager.kt           ← Quản lý quyền Root (Magisk)
│   │   ├── security\                ← Mã hóa/giải mã số điện thoại
│   │   └── network\                 ← API client, Socket manager
│   ├── data\
│   │   ├── model\                   ← Data class: Customer, CallLog, CallStatus...
│   │   ├── local\                   ← Room Database, UserPreferences
│   │   ├── api\                     ← Retrofit API interface
│   │   └── repository\              ← Repository pattern (Bridge giữa API ↔ DB)
│   ├── service\
│   │   ├── TelecomCallService.kt    ← InCallService: Nhận sự kiện gọi từ Android
│   │   ├── CallAccessibilityService.kt ← Accessibility Service (đã disable UI overlay)
│   │   ├── CallRecordingService.kt  ← Foreground service ghi âm
│   │   ├── HeartbeatService.kt      ← Gửi heartbeat lên server
│   │   └── CallNotificationListenerService.kt ← Ẩn notification hệ thống
│   ├── receiver\
│   │   ├── CallBroadcastReceiver.kt ← Legacy: Nhận state qua BroadcastReceiver
│   │   └── EndCallReceiver.kt       ← Xử lý nút "Dập máy" trên notification
│   ├── ui\
│   │   ├── call\InCallActivity.kt   ← ⭐ Giao diện cuộc gọi (thay thế dialer mặc định)
│   │   ├── MainActivity.kt          ← Màn hình chính (danh sách khách hàng)
│   │   ├── CustomerListActivity.kt  ← Quản lý khách hàng
│   │   ├── SecurityLockActivity.kt  ← Màn hình khóa bảo mật
│   │   └── ...
│   ├── di\                          ← Hilt Module (DI config)
│   └── worker\                      ← WorkManager: Sync, Upload
├── fcall-admin\                     ← ⭐ ADMIN WEB DASHBOARD (Next.js)
│   ├── app\                         ← Next.js App Router pages
│   ├── components\                  ← React UI components (shadcn/ui)
│   ├── lib\                         ← Prisma client, Socket.IO, Auth context
│   ├── prisma\                      ← Database schema (SQLite via Prisma)
│   ├── server.js                    ← Custom server (Socket.IO + Next.js)
│   └── deploy.bat                   ← Script deploy lên VPS
├── magisk_module\                   ← Template Magisk Module
├── create_magisk_zip.ps1            ← ⭐ Script đóng gói Magisk Module
├── deploy.bat                       ← Script deploy admin dashboard lên VPS
└── version.json                     ← Config auto-update (version, download URL)
```

### 1.4 Data Flow — Luồng cuộc gọi đi

```text
User bấm Gọi → CallManager.makeCall()
  → Giải mã số (AES) → TelecomManager.placeCall()
  → Android OS tạo cuộc gọi
  → TelecomCallService.onCallAdded() nhận Call object
  → CallManager.onCallStateChanged() cập nhật state
  → InCallActivity hiển thị UI (Đang kết nối → Đang gọi → Kết thúc)
  → Post-Call: User chọn tag → Lưu CallLog vào Room DB
  → SyncWorker đẩy lên Server qua API
```

---

## 2. Source Code & Credentials

### Source Code
- **Đường dẫn local:** `C:\Users\thanh\F-Call`
- **Git:** Kiểm tra `fcall-admin` có `.git` — cần push code mới nhất

### Credentials (từ codebase)

| Mục | Giá trị |
|---|---|
| **Backend API Base URL** | `http://103.98.151.188:3002/api/` (file `AppModule.kt` dòng 28) |
| **Socket.IO Server** | `http://103.98.151.188:3002` (file `SocketManager.kt` dòng 28) |
| **Version Check URL** | `http://103.98.151.188:3002/version.json` (file `AppUpdateManager.kt` dòng 30) |
| **VPS Admin Dashboard** | `root@103.159.51.122` (file `deploy.bat` dòng 2-3) |
| **Dashboard Port** | `3002` (file `server.js` dòng 8) |
| **Database** | SQLite — `file:./dev.db` (file `.env`) |
| **Magisk Module Path** | `/data/adb/modules/fcall_system_app/system/priv-app/FCall/FCall.apk` |
| **Auth Token Storage** | SharedPreferences key `fcall_auth` → field `token` |
| **Staff ID Storage** | SharedPreferences key `fcall_auth` → field `sale_id` |

### Encryption Keys (file `FCallSecurityManager.kt`)

| Key | Giá trị |
|---|---|
| **Algorithm** | `AES/CBC/PKCS5Padding` (256-bit, PBKDF2) |
| **SALT** | `FCallSecureSalt2024` |
| **IV (16 bytes)** | `FCallInitVector!` |
| **HASH_SALT** | `FCallSecretHashingSalt2024` |
| **Iteration Count** | `65536` |

> ✅ **Keystore:** App dùng `signingConfigs.debug` (debug keystore mặc định Android Studio), **KHÔNG CÓ keystore riêng**. File nằm tại `~/.android/debug.keystore`, password mặc định: `android`, alias: `androiddebugkey`.
>
> ✅ **VPS SSH:** Đăng nhập bằng SSH key (không cần password). Key files nằm tại:
> - `C:\Users\thanh\.ssh\id_ed25519` (private)
> - `C:\Users\thanh\.ssh\id_rsa` (private)
> - Cần copy 2 file key này cho người nhận bàn giao

### Auto-Update Config
File `version.json` (nằm trên VPS tại `~/fcall-admin/public/`):
```json
{
  "version": "2.1.7",
  "build": "218", 
  "downloadUrl": "http://103.98.151.188:3002/FCall_Modulev1.zip",
  "apkUrl": "http://103.98.151.188:3002/download/fcall-2.1.7.apk"
}
```

### Database Schema (Prisma — `fcall-admin/prisma/schema.prisma`)

| Bảng | Mô tả | Quan hệ |
|---|---|---|
| **User** | Nhân viên (username, password bcrypt, role ADMIN/STAFF) | → Customer, Device, CallLog, SmsLog |
| **Customer** | Khách hàng (name, phone unique, status, gender) | → User (assignedTo), CallLog, SmsLog |
| **CallLog** | Lịch sử gọi (duration, type, resultTag, recordingPath) | → Customer, User |
| **SmsLog** | Lịch sử SMS (content, type IN/OUT) | → Customer, User |
| **Device** | Thiết bị (battery, isOnline, lastSeen, appVersion) | → User |
| **Alert** | Cảnh báo (SIM_CHANGE, OFFLINE, GEOFENCE) | — |
| **ImportBatch** | Batch import khách hàng (filename, totalRows) | — |
| **SharedAssignment** | Chia sẻ khách hàng giữa nhân viên | → Customer, User |
| **DeletedRecord** | Bản ghi đã xóa (để sync) | — |

---

## 3. Môi Trường & Hạ Tầng

### Android App
- **IDE:** Android Studio (Gradle, Java 17)
- **Build type:** Debug APK (release dùng `signingConfig signingConfigs.debug`)
- **Triển khai:** Đóng gói thành Magisk Module → Cài qua Magisk Manager trên điện thoại root

### Admin Web Dashboard
- **VPS IP:** `103.159.51.122`
- **SSH User:** `root`
- **Framework:** Next.js 15 + React 19 + Prisma + Socket.IO
- **Database:** SQLite (qua Prisma ORM) — file nằm tại `~/fcall-admin/prisma/`
- **Process Manager:** PM2 — tên process: `fcall-admin`
- **Port:** `3002`
- **Firewall:** UFW — đã mở port `3002/tcp` và `22/tcp`

---

## 4. Hướng Dẫn Vận Hành

### 4.1 Build APK (Android Studio)
```bash
# Mở project C:\Users\thanh\F-Call trong Android Studio
# Build > Build Bundle(s) / APK(s) > Build APK(s)
# Output: app\build\outputs\apk\debug\app-debug.apk
```

### 4.2 Đóng gói Magisk Module
```powershell
# Chạy script PowerShell:
cd C:\Users\thanh\F-Call
.\create_magisk_zip.ps1

# Output: fcall-admin\public\fcall_module_v2.0.9.zip
# Script tự động:
#   1. Copy APK vào cấu trúc Magisk (system/priv-app/FCall/)
#   2. Copy permissions XML
#   3. Zip thành module
```

### 4.3 Deploy Admin Dashboard lên VPS
```batch
cd C:\Users\thanh\F-Call\fcall-admin
deploy.bat

:: Tự động thực hiện:
:: 1. Robocopy code (loại node_modules)
:: 2. SCP lên VPS
:: 3. npm install + prisma generate + build
:: 4. PM2 restart
```

### 4.4 Cập nhật version mới cho app
1. Sửa `versionCode` và `versionName` trong `app/build.gradle`
2. Build APK
3. Chạy `create_magisk_zip.ps1`
4. Upload file `.zip` và `.apk` lên VPS: `scp ... root@103.159.51.122:~/fcall-admin/public/`
5. Sửa `version.json` trên VPS với version mới
6. App trên điện thoại sẽ tự phát hiện và update

### 4.5 Xử lý sự cố thường gặp

| Lỗi | Nguyên nhân | Cách fix |
|---|---|---|
| Màn hình đen khi gọi | InCallActivity chưa nhận state DIALING | Đã fix: thêm `CallStatus.INITIATED` vào `setupStateDiffing` |
| App crash BadTokenException | Activity bị destroy nhưng vẫn cố show Toast/UI | Đã fix: thêm `safeToast()` và `safeFinish()` wrapper |
| "Khách Vô Danh" trên dashboard | BroadcastReceiver gửi null phone number | Đã fix: filter `hasPhoneNumber` trước khi save CallLog |
| Admin dashboard không load | PM2 process crash | SSH vào VPS: `pm2 restart fcall-admin` rồi `pm2 logs` |
| Không ghi âm được | Thiếu quyền RECORD_AUDIO hoặc service chưa start | Kiểm tra Logcat tag `CallRecordingService` |
