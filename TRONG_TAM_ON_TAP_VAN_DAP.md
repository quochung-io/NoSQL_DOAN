# TRỌNG TÂM ÔN TẬP LOGIC MÃ NGUỒN ĐỂ VẤN ĐÁP (JAVA SPRING BOOT + THYMELEAF + DGRAPH)

Tài liệu này tổng hợp các phần **logic cốt lõi nhất** trong project `D:\Năm 4\NoSQL` giúp bạn nắm vững kiến trúc, câu truy vấn DQL và luồng xử lý khi trả lời vấn đáp với giảng viên.

---

## 1. Kiến trúc tổng thể & Luồng xử lý Request

Hệ thống được thiết kế theo mô hình phân tầng chuẩn của Java Spring Boot kết hợp với CSDL đồ thị Dgraph:

```text
Trình duyệt (HTML5 / Thymeleaf / Bootstrap 5 / vis.js)
   │  HTTP Request (GET / POST / JSON Fetch)
   ▼
AuthInterceptor (Kiểm tra Session & @RequireRole)
   │
   ▼
Controller (AuthController, StudentController, LecturerController, StaffController, AdminController, ChatController)
   │
   ▼
Service (VisibilityService, RoutingService, DgraphSetupService)
   │
   ▼
DAO (UserDao, LecturerDao, RoutingDao, GraphDao, ChatDao, LogDao)
   │  DQL Query & JSON Mutation
   ▼
DgraphClient (Java 17 HttpClient ──► Dgraph Alpha HTTP API :8080)
```

* **Điểm khởi chạy:** [CampusRoutingApplication.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/CampusRoutingApplication.java) — ngoài chạy web trên cổng `5000`, còn có `ApplicationRunner` hỗ trợ tham số dòng lệnh `--set-schema`, `--seed`, `--backup`, `--restore`.
* **Giao tiếp Dgraph:** [DgraphClient.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/db/DgraphClient.java) dùng `java.net.http.HttpClient` gọi trực tiếp 3 endpoint HTTP của Dgraph Alpha (`http://localhost:8080`):
  * `POST /query` (`Content-Type: application/dql`): Thực thi truy vấn đọc DQL, trả về node `data`.
  * `POST /mutate?commitNow=true` (`Content-Type: application/json`): Ghi/xóa dữ liệu dạng `{"set": ..., "delete": ...}` và commit ngay lập tức.
  * `POST /alter`: Nạp Schema (`alterSchema`) hoặc xóa toàn bộ dữ liệu (`dropAll` gửi `{"drop_all": true}`).
  * **Lưu ý phòng lỗi DQL Injection:** Hàm `DgraphClient.escapeDql(...)` escape ký tự `\` và `"` trước khi ghép chuỗi vào câu DQL.

> **Câu hỏi hay gặp:** *Tại sao Java kết nối Dgraph qua HTTP port `8080` thay vì gRPC `9080`?*  
> **Trả lời:** Dgraph Alpha hỗ trợ song song cả gRPC (`9080`) và HTTP (`8080`). Dùng HTTP API với `java.net.http.HttpClient` tích hợp sẵn trong JDK 17 giúp gửi DQL và JSON mutation trực tiếp, gọn nhẹ và tránh xung đột thư viện Netty/Protobuf của `dgraph4j`.

---

## 2. Thiết kế Schema Đồ thị, Indexes & Cơ chế Seed dữ liệu

* **File cần đọc:** [DgraphSetupService.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/service/DgraphSetupService.java) (`setSchema` & `seedData`) và [dql_queries.dql](file:///D:/Năm%204/NoSQL/scripts/dql_queries.dql).

### 2.1. 11 Loại Node (Types) trong đồ thị
1. `Faculty` (Khoa) $\xrightarrow{\text{has\_major}}$ `Major` (Bộ môn/Ngành)
2. `Faculty` $\xrightarrow{\text{has\_office}}$ `Office` (Văn phòng khoa/phòng ban)
3. `Major` $\xrightarrow{\text{offers}}$ `Subject` (Môn học)
4. `Section` (Lớp học phần) $\xrightarrow{\text{of\_subject}}$ `Subject` và $\xrightarrow{\text{taught\_by}}$ `Lecturer`
5. `Lecturer` (Giảng viên) $\xrightarrow{\text{belongs\_to}}$ `Major`, $\xrightarrow{\text{has\_channel}}$ `Channel`, $\xrightarrow{\text{escalates\_to}}$ `Lecturer | Office`
6. `Channel` (Kênh liên lạc: `email`, `phone`, `zalo`, `teams`, `office_hours`)
7. `Topic` (Chủ đề nhu cầu) $\xrightarrow{\text{handles}}$ `Lecturer | Office` (quan hệ N–N)
8. `User` (Tài khoản hệ thống: `admin`, `staff`, `lecturer`, `student`) $\xrightarrow{\text{in\_faculty}}$ `Faculty`, $\xrightarrow{\text{enrolled\_in}}$ `Section`
9. `AccessLog` (Nhật ký tra cứu) $\xrightarrow{\text{viewed\_by}}$ `User`, $\xrightarrow{\text{target}}$ `Lecturer`
10. `Message` (Tin nhắn Messenger) $\xrightarrow{\text{sender}}$ `User`, $\xrightarrow{\text{receiver}}$ `User | Lecturer`

### 2.2. Ý nghĩa các chỉ mục (Indexes) & `@reverse`
* **`@index(exact)`**: Dùng cho toán tử so sánh chính xác `eq(...)` trên `code`, `username`, `email`, `role`, `channel_type`, `visibility`.
* **`@index(term, exact)`**: Tách từ để tìm kiếm bằng `anyofterms(...)` / `allofterms(...)` trên `name`, `full_name`, `topic_name`.
* **`@index(hour)`**: Đánh chỉ mục theo giờ trên kiểu `datetime` (`viewed_at`, `sent_at`) để sắp xếp `orderdesc` / `orderasc`.
* **`@reverse`**: Cho phép duyệt ngược cạnh bằng dấu `~` mà không phải lưu cạnh 2 chiều thủ công. Ví dụ:
  * `belongs_to: uid @reverse .` $\Rightarrow$ Từ `Major` đi ngược `~belongs_to` để lấy tất cả `Lecturer` thuộc ngành.
  * `taught_by: uid @reverse .` $\Rightarrow$ Từ `Lecturer` đi ngược `~taught_by` để lấy tất cả `Section` giảng viên đang dạy.
  * `target: uid @reverse .` $\Rightarrow$ Từ `Lecturer` dùng `count(~target)` để đếm tổng lượt sinh viên đã xem hồ sơ.

### 2.3. Kỹ thuật Blank Node (`_:...`) khi Seed từ CSV
Trong `DgraphSetupService.seedData()`, khi đọc 8 file CSV từ `data_sample/`, các node chưa tồn tại nên chưa có `UID` thật (`0x...`). Hệ thống đặt UID tạm dạng `_:faculty_CNTT`, `_:major_KTPM`, `_:lecturer_GV01` để nối các cạnh với nhau trong **một mảng mutation JSON duy nhất**. Khi gửi lên Dgraph, hệ thống tự cấp UID thật và tự động ánh xạ toàn bộ cạnh nối tương ứng.

---

## 3. Bốn Logic Nghiệp Vụ Trọng Tâm (Phải nắm thật chắc)

### 3.1. Định tuyến thay thế khi giảng viên vắng mặt (`@recurse` & `uid_in`)
* **File cần đọc:** [RoutingDao.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/dao/RoutingDao.java), [RoutingService.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/service/RoutingService.java), [fallback_plan.html](file:///D:/Năm%204/NoSQL/src/main/resources/templates/student/fallback_plan.html).
* **Cách hoạt động:** Khi sinh viên bấm *"Xem Chuỗi Thay Thế / Leo Thang"* ở trang chi tiết giảng viên (`/student/lecturer/{uid}/fallback`), `RoutingService.getFullFallbackPlan` kết hợp 2 hướng:
  1. **Chuỗi leo thang cấp bậc (`getEscalationChain`):**
     Dùng chỉ thị `@recurse(depth: 5)` đi theo cạnh `escalates_to`:
     ```dql
     chain(func: uid(0x...)) @recurse(depth: 5) {
       uid name title email phone location escalates_to
       has_channel { ... }
     }
     ```
     Trong Java, hàm `flattenEscalation(...)` (có `Set<String> visited` để chống lặp vô hạn nếu dữ liệu tạo thành vòng tròn) trải phẳng cây lồng nhau thành danh sách theo thứ tự: Giảng viên $\rightarrow$ Trưởng bộ môn $\rightarrow$ Văn phòng Khoa, sau đó bỏ phần tử đầu tiên (chính giảng viên đó).
  2. **Đồng nghiệp dạy cùng môn (`getColleagueSubstitutes`):**
     Dùng khối `var` lưu các môn giảng viên hiện tại đang dạy vào biến `Subjects`, rồi tìm các giảng viên khác (`not(uid(...))`) có lớp học phần trỏ tới `Subjects`:
     ```dql
     var(func: uid(0x...)) {
       ~taught_by { of_subject { Subjects as uid } }
     }
     colleagues(func: type(Lecturer)) @filter(not(uid(0x...))) {
       ...
       ~taught_by @filter(uid_in(of_subject, uid(Subjects))) { ... }
     }
     ```

### 3.2. Định tuyến theo chủ đề nhu cầu (Quan hệ N–N `Topic` $\leftrightarrow$ `handles`)
* **File cần đọc:** [RoutingDao.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/dao/RoutingDao.java) (`searchTopics`, `createTopic`, `updateTopic`), [StaffController.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/controller/StaffController.java), [AdminController.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/controller/AdminController.java).
* **Điểm kỹ thuật quan trọng:**
  * Sinh viên gõ từ khóa tự nhiên (vd: `"hoãn thi"`, `"đồ án"`), `searchTopics` dùng `anyofterms(topic_name, "...")` để tìm các `Topic` khớp và lấy thông tin những người/đơn vị ở cạnh `handles`.
  * **Xử lý khi cập nhật `updateTopic`:** Trong Dgraph, `handles` là predicate kiểu mảng `[uid]`. Nếu chỉ gửi mutation `set`, Dgraph sẽ **nối thêm** UID mới vào danh sách cũ chứ không bỏ người cũ. Do đó `RoutingDao.updateTopic` gửi đồng thời cả `delete: {"uid": topicUid, "handles": null}` (xóa các cạnh `handles` cũ) và `set` danh sách mới trong cùng 1 mutation.

### 3.3. Phân quyền xem kênh liên lạc theo ngữ cảnh đồ thị (ReBAC) & Giờ thực tế
* **File cần đọc:** [UserDao.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/dao/UserDao.java) (`getStudentRelations`), [VisibilityService.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/service/VisibilityService.java), [StudentController.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/controller/StudentController.java) (`lecturerDetail`).
* **Luồng xử lý từng bước khi mở `/student/lecturer/{uid}`:**
  1. `LogDao.recordAccess` ghi nhận 1 node `AccessLog` vào Dgraph.
  2. `UserDao.getStudentRelations` truy vấn đồ thị của sinh viên đang đăng nhập để lấy:
     * `faculty_uid`: Khoa của sinh viên (qua cạnh `in_faculty`).
     * `enrolled_lecturer_uids`: Tập các UID giảng viên đang dạy sinh viên (qua 2 bước cạnh `enrolled_in -> taught_by`).
  3. `VisibilityService.filterChannels` kiểm tra từng kênh `Channel` của giảng viên:
     * Nếu người xem là `lecturer`, `staff`, hoặc `admin`: cho xem tất cả.
     * Nếu người xem là `student`:
       * `hidden`: loại bỏ khỏi danh sách trả về.
       * `all_students`: mở khóa (`accessible = true`).
       * `same_faculty`: chỉ mở nếu `studentFacUid.equals(lecturerFacultyUid)`; ngược lại che giá trị thành `"****** (Bị giới hạn)"`.
       * `enrolled_only`: chỉ mở nếu `enrolledGvUids.contains(lecturerUid)`; ngược lại che giá trị và báo lý do.
  4. Với các kênh được phép xem, `isChannelActiveNow` lấy `LocalDateTime.now()`, đối chiếu thứ (`Mon`..`Sun`) với `active_days` và giờ (`HH:mm`) với `[start_time, end_time]` để gắn trạng thái *"Đang khả dụng"* hay *"Ngoài giờ làm việc"*.

### 3.4. Trực quan hóa Đồ thị (`vis.js`) & Thống kê `AccessLog`
* **Graph Explorer:** [GraphDao.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/dao/GraphDao.java) truy vấn đa tầng `Faculty -> has_major -> ~belongs_to -> ~taught_by -> of_subject`, dùng `nodesMap` chống trùng lặp node và dựng danh sách `nodes` + `edges` theo đúng định dạng của `vis.DataSet` cho [graph_explorer.html](file:///D:/Năm%204/NoSQL/src/main/resources/templates/student/graph_explorer.html).
* **Thống kê lượt xem:** [LogDao.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/dao/LogDao.java) dùng `view_count: count(~target)` ngay trong DQL để đếm số cạnh ngược từ `AccessLog` trỏ vào từng `Lecturer`, sau đó sắp xếp giảm dần lấy Top giảng viên được tra cứu nhiều nhất.

---

## 4. Xác thực, Phân quyền Role, Chat & Backup/Restore

* **Xác thực & Session ([AuthController.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/controller/AuthController.java), [PasswordUtil.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/security/PasswordUtil.java)):**
  * Mật khẩu được hash bằng `BCryptPasswordEncoder` (tương thích chuẩn `$2a$`/`$2b$`).
  * Tài khoản bị khóa (`is_active == false`) bị chặn đăng nhập; tài khoản mới (`must_change_password == true`) bị điều hướng sang `/change-password` trước khi dùng hệ thống.
* **Chặn truy cập trái phép ([AuthInterceptor.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/security/AuthInterceptor.java), [WebMvcConfig.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/config/WebMvcConfig.java)):**
  * Chặn mọi route trừ `/`, `/login`, `/logout`, `/css/**`, `/error`. Nếu chưa có `session['user']` sẽ chuyển về `/login` (hoặc trả HTTP `401` nếu là API `/chat/api/...`, `/student/api/...`).
  * Đọc annotation `@RequireRole({"..."})` trên Controller/Method để kiểm tra vai trò (`admin`, `staff`, `lecturer`).
* **Messenger Chat ([ChatDao.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/dao/ChatDao.java), [ChatController.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/controller/ChatController.java), [messenger.html](file:///D:/Năm%204/NoSQL/src/main/resources/templates/chat/messenger.html)):**
  * Tin nhắn lưu thành node `Message` với 2 cạnh `sender` và `receiver`.
  * Frontend dùng `fetch()` gửi tin qua `POST /chat/api/send` và polling `GET /chat/api/messages/{partnerUid}` mỗi 3 giây (`setInterval(..., 3000)`).
* **Import CSV & Backup/Restore ([AdminController.java](file:///D:/Năm%204/NoSQL/src/main/java/com/nosql/routing/controller/AdminController.java)):**
  * Import CSV dùng `Apache Commons CSV` đọc file upload, tạo hàng loạt node `User` kèm `must_change_password = true` và liên kết `in_faculty`.
  * Backup xuất cấu trúc đồ thị ra `backup_data.json`; Giả lập sự cố gọi `dgraph.dropAll()`; Restore nạp lại schema và dữ liệu chuẩn qua `DgraphSetupService.restore()`.

---

## 5. Bộ 10 câu hỏi vấn đáp nhanh (Gợi ý tự kiểm tra)

1. **Dgraph lưu dữ liệu dưới dạng gì?** $\rightarrow$ Bộ ba ngữ nghĩa (Subject – Predicate – Object), mỗi thực thể là một node có mã `UID` duy nhất.
2. **Tại sao cần `type(...)` trong Schema Dgraph?** $\rightarrow$ Để phân loại node (`User`, `Lecturer`, `Topic`...) và dùng được trong `func: type(...)`, `@filter(type(...))`, hoặc `expand(_all_)`.
3. **Điểm khác nhau giữa `@index(exact)` và `@index(term)` là gì?** $\rightarrow$ `exact` khớp nguyên chuỗi (`eq`), còn `term` tách từng từ để tìm kiếm gần đúng (`anyofterms`, `allofterms`).
4. **Hàm nào quyết định việc che hay mở kênh liên lạc của giảng viên?** $\rightarrow$ `VisibilityService.filterChannels` kết hợp với `UserDao.getStudentRelations`.
5. **Làm sao hệ thống biết sinh viên có đang học lớp của giảng viên không?** $\rightarrow$ Duyệt đồ thị 2 bước: `User` $\xrightarrow{\text{enrolled\_in}}$ `Section` $\xrightarrow{\text{taught\_by}}$ `Lecturer`.
6. **Chuỗi leo thang `escalates_to` dùng cú pháp DQL nào để truy vấn nhiều cấp?** $\rightarrow$ `@recurse(depth: 5)` trong `RoutingDao.getEscalationChain`.
7. **Tại sao khi cập nhật `Topic` phải xóa cạnh `handles` cũ trước?** $\rightarrow$ Vì `handles` có kiểu `[uid]`; nếu chỉ `set` thì Dgraph sẽ giữ cả UID cũ lẫn UID mới.
8. **Tính năng thống kê lượt xem giảng viên hoạt động ra sao?** $\rightarrow$ Mỗi lần mở trang chi tiết giảng viên tạo 1 node `AccessLog` trỏ `target` tới giảng viên; thống kê dùng `count(~target)`.
9. **Làm sao ngăn người dùng truy cập thẳng URL `/admin/users` nếu chưa đăng nhập hoặc sai vai trò?** $\rightarrow$ `AuthInterceptor` kiểm tra `session` và annotation `@RequireRole({"admin"})` trước khi vào Controller.
10. **Có những cách nào để nạp lại dữ liệu mẫu sau khi Demo xóa sạch CSDL (`Drop All`)?** $\rightarrow$ Bấm nút **Phục Hồi (Restore)** trên giao diện `/admin/backup` hoặc chạy `run.cmd --restore`.
