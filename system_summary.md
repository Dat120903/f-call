# HỆ THỐNG HIỆN TẠI CỦA APP F-CALL (v5.2.5)

Dưới đây là tổng hợp toàn bộ các module và chức năng đang chạy trong source code hiện tại để B nắm rõ trước khi quyết định "đập đi xây lại".

## 1. CORE LOGIC (Trái tim của App)
*   **`CallManager.kt`**: Trung tâm điều khiển mọi thứ.
    *   Quản lý trạng thái gọi (Ringing, Dialing, Connected).
    *   Xử lý logic "ngầm": Tự động xóa log cuộc gọi (SystemWiper), chặn thông báo hệ thống.
    *   **Logic Overlay**: Điều khiển `CallAccessibilityService` để hiện UI đè lên hệ thống.
    *   **Logic Gọi đi**: `makeCall` -> decrypt số -> gửi Intent gọi -> bật Overlay ngay lập tức.

## 2. SYSTEM SERVICES (Các Service chạy ngầm)
*   **`CallAccessibilityService.kt` (QUAN TRỌNG NHẤT)**:
    *   Vẽ giao diện tùy chỉnh (Incoming, Ongoing, Post-Call) đè lên mọi ứng dụng khác.
    *   Dùng quyền "Hỗ trợ tiếp cận" (Accessibility) để lắng nghe sự kiện và vẽ UI.
    *   Hiện tại đang gánh toàn bộ UI cuộc gọi.
*   **`TelecomCallService.kt`**:
    *   Service chuẩn của Android để nhận biết cuộc gọi đến/đi từ kịch bản gốc.
    *   Cầu nối để `CallManager` biết khi nào có cuộc gọi.
*   **`CallNotificationListenerService.kt`**:
    *   Chuyên để **ẩn thông báo cuộc gọi của hệ thống** (để người dùng ko thấy giao diện mặc định trên thanh thông báo).
*   **`HeadlessSmsSendService.kt`**:
    *   Chạy ngầm để gửi SMS mà không cần mở app nhắn tin (đã khôi phục ở v5.2.4).

## 3. UI LAYER (Giao diện người dùng)
*   **Overlay Views (XML Layouts)**:
    *   `overlay_incoming.xml`: Màn hình gọi đến (Xanh dương, Avatar, Tên khách).
    *   `overlay_ongoing.xml`: Màn hình đang gọi (Đếm giờ, Loa, Mic, Tắt máy).
    *   `overlay_post_call.xml`: Màn hình sau cuộc gọi (Tag trạng thái: Chốt đơn, Hẹn gọi lại...).
*   **Activity**:
    *   `InCallActivity.kt`: Hiện tại là một Activity **trong suốt (Transparent)**. Nhiệm vụ duy nhất là giữ màn hình sáng và làm "bình phong" để che UI hệ thống nếu cần.
    *   `MainActivity`, `CustomerListActivity`, `CallHistoryActivity`: Các màn hình quản lý khách hàng, lịch sử (hoạt động bình thường).

## 4. DATA & SECURITY (Dữ liệu & Bảo mật)
*   **Room Database**: Lưu trữ danh sách Khách hàng (`Customer`) và Lịch sử cuộc gọi (`CallLog`).
*   **Encryption**: Số điện thoại được mã hóa trong DB, chỉ giải mã khi thực hiện cuộc gọi.
*   **SyncWorker**: Cơ chế đồng bộ dữ liệu với Server (VPS).

## 5. VẤN ĐỀ HIỆN TẠI (Lý do muốn đập)
*   **Xung đột Outgoing Call**: Khi gọi đi (`makeCall`), Android mặc định luôn ưu tiên hiện UI của "Ứng dụng gọi điện mặc định" (System Dialer).
*   **Cơ chế hiện tại**: App F-Call cố gắng vẽ Overlay đè lên System Dialer.
    *   *Thành công*: Nếu Overlay hiện đủ nhanh -> Che được System Dialer.
    *   *Thất bại (Hiện tại)*: System Dialer hiện lên trước -> Chiếm quyền kiểm soát -> Overlay bị ẩn hoặc nằm dưới -> Trải nghiệm xấu.

## TỔNG KẾT
Hệ thống Backend (Quản lý khách, Sync, SMS, Log) đang hoạt động tốt.
Vấn đề duy nhất nằm ở **tầng UI cuộc gọi (Call Overlay vs System Dialer)**.

Nếu B muốn "xóa code", mình có 2 phương án:
1.  **Chỉ xóa phần Call UI (`CallAccessibilityService`, `InCallActivity`)**: Giữ lại Core & Data. Viết lại UI theo hướng thay thế hoàn toàn App Gọi Mặc Định (Default Dialer App) thay vì dùng Overlay đè (Khó hơn nhưng triệt để).
2.  **Đập hết làm lại**: Sẽ mất rất nhiều công sức xây lại các module đã chạy ổn định (SMS, Sync, DB).

T khuyên nên theo hướng 1: **Refactor module Call UI** thay vì đập bỏ toàn bộ app.
