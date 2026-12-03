# HỆ THỐNG TRA CỨU VÀ ĐỊNH TUYẾN LIÊN LẠC GIẢNG VIÊN (DGRAPH & RATEL - JAVA + HTML)

Đề tài: **Tìm hiểu công cụ Dgraph Ratel để quản trị CSDL đồ thị cho hệ thống tra cứu và định tuyến liên lạc giảng viên. Xây dựng ứng dụng minh họa.**  
Tài liệu báo cáo chi tiết theo Barem chấm điểm: Xem tại file [NOI_DUNG_DE_TAI_THEO_BAREM.md](file:///D:/Năm%204/NoSQL/NOI_DUNG_DE_TAI_THEO_BAREM.md)

---

## 1. Cấu trúc thư mục dự án (Java 17 + Spring Boot + Thymeleaf HTML5)
- `docker-compose.yml`: Cấu hình cụm Dgraph Zero, Alpha và giao diện Ratel.
- `data_sample/`: 8 file CSV dữ liệu học tập chuẩn nghiệp vụ (Khoa, Ngành, Giảng viên, Môn, Lớp HP, Sinh viên, Chủ đề).
- `scripts/dql_queries.dql`: Bộ câu lệnh DQL cơ bản và nâng cao để chạy và chụp ảnh trên Ratel.
- `pom.xml`: Cấu hình Maven & dependencies (`Spring Boot 3.3.5`, `Thymeleaf`, `Spring Security Crypto (BCrypt)`, `Apache Commons CSV`).
- `src/main/java/com/nosql/routing/`:
  - `db/DgraphClient.java`: Kết nối Dgraph Alpha HTTP API (`localhost:8080`).
  - `security/`: `AuthInterceptor`, `@RequireRole`, `PasswordUtil` (BCrypt), `FlashHelper`.
  - `dao/`: `UserDao`, `LecturerDao`, `RoutingDao`, `GraphDao`, `ChatDao`, `LogDao`.
  - `service/`: `VisibilityService` (ReBAC + kiểm tra khung giờ), `RoutingService` (Escalation & đồng nghiệp), `DgraphSetupService` (Schema, Seed CSV, Backup JSON, Restore).
  - `controller/`: `AuthController`, `StudentController`, `LecturerController`, `StaffController`, `AdminController`, `ChatController`.
- `src/main/resources/templates/`: Toàn bộ giao diện HTML5 + Thymeleaf (Bootstrap 5, FontAwesome 6, vis.js).
- `src/main/resources/static/css/style.css`: Stylesheet giao diện hiện đại và Messenger UI.

---

## 2. Hướng dẫn cài đặt và chạy (JDK 17 + Maven)

### Bước 1: Khởi động Dgraph và Ratel (Docker)
```bash
docker compose up -d
```
- **Dgraph Ratel Web UI:** [http://localhost:8000](http://localhost:8000) (Kết nối Alpha: `http://localhost:8080`)
- **Dgraph Alpha HTTP API:** `localhost:8080` (Cổng kết nối của ứng dụng Java Spring Boot)

### Bước 2: Nạp Schema và Dữ liệu mẫu vào Dgraph
Có 2 cách thực hiện:
- **Cách 1 (Chạy qua tham số dòng lệnh Java/Maven):**
  ```bash
  mvn spring-boot:run -Dspring-boot.run.arguments="--set-schema --seed"
  ```
- **Cách 2 (Hoặc qua script `run.cmd`):**
  ```bash
  run.cmd --set-schema --seed
  ```

### Bước 3: Khởi chạy Ứng dụng Web Java Spring Boot
```bash
run.cmd
```
Hoặc dùng Maven trực tiếp:
```bash
mvn spring-boot:run
```
Mở trình duyệt truy cập: **[http://localhost:5000](http://localhost:5000)**

*(Ngoài ra có thể sao lưu / phục hồi qua dòng lệnh với `--backup` hoặc `--restore`, hoặc thao tác trực tiếp trên giao diện Admin `/admin/backup`.)*

---

## 3. Danh sách tài khoản đăng nhập mẫu (4 Roles)

| Vai trò | Tên đăng nhập | Mật khẩu mặc định | Quyền hạn và phạm vi hiển thị |
| :--- | :--- | :--- | :--- |
| **Admin** | `admin` | `Admin@123` | • Quản trị toàn bộ tài khoản toàn trường (Khóa/Mở, Reset MK).<br>• Import CSV sinh viên.<br>• Phân công chủ đề xử lý N - N toàn trường.<br>• Backup/Restore và xem nhật ký `AccessLog`. |
| **Cán bộ khoa (Trưởng khoa)** | `canbo_cntt` | `Canbo@123` | • Xem danh sách Giảng viên và Sinh viên **thuộc khoa mình**.<br>• Quản lý và phân công Giảng viên trong khoa cho các chủ đề xử lý (N - N).<br>• Nhắn tin với Giảng viên / Sinh viên trong khoa. |
| **Giảng viên** | `gv_gv01` | `Gv@123` | • Quản lý kênh liên lạc, giờ tiếp sinh viên, mức hiển thị.<br>• **Tự cấu hình Người tiếp nhận thay thế khi vắng mặt** (`escalates_to`).<br>• Nhắn tin với Sinh viên và Giảng viên khác. |
| **Sinh viên** | `sv_20210001` | `Sv@123` | • Bắt buộc đổi mật khẩu trong lần đăng nhập đầu tiên.<br>• Xem thông tin cá nhân và cập nhật số điện thoại (`/student/profile`).<br>• Xem danh sách **toàn bộ giảng viên** toàn trường để tra cứu và lựa chọn người liên lạc.<br>• Xem kênh liên lạc theo phân quyền đồ thị (`all_students`, `same_faculty`, `enrolled_only`, `hidden`).<br>• Xem chuỗi thay thế khi vắng mặt và tìm theo nhu cầu (`Topic`).<br>• Khung chat Messenger nhắn tin với Giảng viên / Trưởng khoa / Admin. |
