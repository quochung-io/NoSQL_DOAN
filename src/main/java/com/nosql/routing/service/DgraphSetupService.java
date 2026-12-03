package com.nosql.routing.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.nosql.routing.db.DgraphClient;
import com.nosql.routing.security.PasswordUtil;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

/**
 * Dịch vụ quản trị Schema, Seed CSV, Export Backup JSON và Restore cho Dgraph.
 * Chuyển đổi trực tiếp từ scripts/set_schema.py, seed_data.py, export_backup.py, restore_data.py.
 */
@Service
public class DgraphSetupService {

    private final DgraphClient dgraph;
    private final String dataDir;

    public DgraphSetupService(DgraphClient dgraph, @Value("${dgraph.data-dir:data_sample}") String dataDir) {
        this.dgraph = dgraph;
        this.dataDir = dataDir;
    }

    public void setSchema(boolean dropAll) {
        if (dropAll) {
            System.out.println("Đang xóa toàn bộ dữ liệu và schema cũ (Drop All)...");
            dgraph.dropAll();
        }

        String schema = """
                # Định danh & thông tin cơ bản
                code: string @index(exact) .
                name: string @index(term, exact) .
                full_name: string @index(term, exact) .
                email: string @index(exact) .
                phone: string .
                location: string .
                title: string .
                is_head: bool .
                credits: int .
                semester: string .
                room: string .
                description: string .

                # Tài khoản & xác thực
                username: string @index(exact) .
                password_hash: string .
                role: string @index(exact) .
                must_change_password: bool .
                is_active: bool .

                # Quan hệ cơ cấu tổ chức & đào tạo
                has_major: [uid] @reverse .
                has_office: [uid] @reverse .
                belongs_to: uid @reverse .
                offers: [uid] @reverse .
                of_subject: uid @reverse .
                taught_by: uid @reverse .

                # Kênh liên lạc & định tuyến
                channel_type: string @index(exact) .
                channel_value: string .
                visibility: string @index(exact) .
                active_days: [string] .
                start_time: string .
                end_time: string .
                has_channel: [uid] @reverse .

                # Chuỗi thay thế leo thang (Escalation)
                escalates_to: uid @reverse .

                # Chủ đề xử lý theo nhu cầu
                topic_name: string @index(term, exact) .
                handles: [uid] @reverse .

                # Quan hệ sinh viên & phân quyền ngữ cảnh
                enrolled_in: [uid] @reverse .
                in_faculty: uid @reverse .

                # Nhật ký truy cập (Audit Log)
                viewed_at: datetime @index(hour) .
                viewed_by: uid @reverse .
                target: uid @reverse .

                # Tin nhắn trò chuyện (Messenger Chat)
                message_text: string .
                sent_at: datetime @index(hour) .
                sender: uid @reverse .
                receiver: uid @reverse .

                type Faculty {
                    code
                    name
                    has_major
                    has_office
                }

                type Major {
                    code
                    name
                    offers
                }

                type Office {
                    name
                    phone
                    email
                    location
                    has_channel
                }

                type Subject {
                    code
                    name
                    credits
                }

                type Section {
                    code
                    semester
                    room
                    of_subject
                    taught_by
                }

                type Lecturer {
                    code
                    name
                    email
                    title
                    is_head
                    belongs_to
                    has_channel
                    escalates_to
                }

                type Channel {
                    channel_type
                    channel_value
                    visibility
                    active_days
                    start_time
                    end_time
                }

                type Topic {
                    topic_name
                    description
                    handles
                }

                type User {
                    username
                    password_hash
                    full_name
                    email
                    phone
                    role
                    must_change_password
                    is_active
                    enrolled_in
                    in_faculty
                }

                type AccessLog {
                    viewed_at
                    viewed_by
                    target
                }

                type Message {
                    message_text
                    sent_at
                    sender
                    receiver
                }
                """;

        dgraph.alterSchema(schema);
        System.out.println(">>> THÀNH CÔNG: Đã khởi tạo Schema và Indexes trên Dgraph!");
    }

    private List<CSVRecord> readCsv(String fileName) throws IOException {
        Path path = Paths.get(dataDir, fileName);
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8);
             CSVParser parser = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).setTrim(true).build().parse(reader)) {
            return parser.getRecords();
        }
    }

    public void seedData() throws IOException {
        System.out.println("1. Nạp Faculties...");
        Map<String, String> facultiesMap = new LinkedHashMap<>();
        List<CSVRecord> facultyRecords = readCsv("faculties.csv");
        for (CSVRecord row : facultyRecords) {
            facultiesMap.put(row.get("code"), "_:faculty_" + row.get("code"));
        }

        System.out.println("2. Nạp Majors...");
        Map<String, String> majorsMap = new LinkedHashMap<>();
        Map<String, List<String>> majorsByFaculty = new HashMap<>();
        List<CSVRecord> majorRecords = readCsv("majors.csv");
        for (CSVRecord row : majorRecords) {
            String code = row.get("code");
            String uidRef = "_:major_" + code;
            majorsMap.put(code, uidRef);
            majorsByFaculty.computeIfAbsent(row.get("faculty_code"), k -> new ArrayList<>()).add(uidRef);
        }

        System.out.println("3. Nạp Offices...");
        Map<String, String> officesMap = new LinkedHashMap<>();
        Map<String, List<String>> officesByFaculty = new HashMap<>();
        List<CSVRecord> officeRecords = readCsv("offices.csv");
        for (int idx = 0; idx < officeRecords.size(); idx++) {
            CSVRecord row = officeRecords.get(idx);
            String uidRef = "_:office_" + idx;
            officesMap.put(row.get("name"), uidRef);
            officesByFaculty.computeIfAbsent(row.get("faculty_code"), k -> new ArrayList<>()).add(uidRef);
        }

        System.out.println("4. Nạp Subjects...");
        Map<String, String> subjectsMap = new LinkedHashMap<>();
        Map<String, List<String>> subjectsByMajor = new HashMap<>();
        List<CSVRecord> subjectRecords = readCsv("subjects.csv");
        for (CSVRecord row : subjectRecords) {
            String code = row.get("code");
            String uidRef = "_:subject_" + code;
            subjectsMap.put(code, uidRef);
            subjectsByMajor.computeIfAbsent(row.get("major_code"), k -> new ArrayList<>()).add(uidRef);
        }

        System.out.println("5. Nạp Lecturers...");
        Map<String, Map<String, Object>> lecturersMap = new LinkedHashMap<>();
        Map<String, String> deptHeads = new HashMap<>();
        List<CSVRecord> lecturerRecords = readCsv("lecturers.csv");
        for (CSVRecord row : lecturerRecords) {
            String code = row.get("code");
            String uidRef = "_:lecturer_" + code;
            String majorCode = row.get("major_code");
            boolean isHead = "true".equalsIgnoreCase(row.get("is_head"));

            Map<String, Object> gv = new LinkedHashMap<>();
            gv.put("uid", uidRef);
            gv.put("code", code);
            gv.put("name", row.get("name"));
            gv.put("email", row.get("email"));
            gv.put("major_code", majorCode);
            gv.put("title", row.get("title"));
            gv.put("is_head", isHead);
            lecturersMap.put(code, gv);

            if (isHead) {
                deptHeads.put(majorCode, uidRef);
            }
        }

        System.out.println("6. Xây dựng Nodes & Mutations...");
        List<Map<String, Object>> mutations = new ArrayList<>();

        // Faculty mutations
        for (CSVRecord row : facultyRecords) {
            String code = row.get("code");
            List<Map<String, String>> fMajors = majorsByFaculty.getOrDefault(code, List.of())
                    .stream().map(u -> Map.of("uid", u)).toList();
            List<Map<String, String>> fOffices = officesByFaculty.getOrDefault(code, List.of())
                    .stream().map(u -> Map.of("uid", u)).toList();

            Map<String, Object> node = new LinkedHashMap<>();
            node.put("uid", facultiesMap.get(code));
            node.put("dgraph.type", "Faculty");
            node.put("code", code);
            node.put("name", row.get("name"));
            node.put("has_major", fMajors);
            node.put("has_office", fOffices);
            mutations.add(node);
        }

        // Major mutations
        for (CSVRecord row : majorRecords) {
            String code = row.get("code");
            List<Map<String, String>> mSubs = subjectsByMajor.getOrDefault(code, List.of())
                    .stream().map(u -> Map.of("uid", u)).toList();

            Map<String, Object> node = new LinkedHashMap<>();
            node.put("uid", majorsMap.get(code));
            node.put("dgraph.type", "Major");
            node.put("code", code);
            node.put("name", row.get("name"));
            node.put("offers", mSubs);
            mutations.add(node);
        }

        // Office mutations
        for (int idx = 0; idx < officeRecords.size(); idx++) {
            CSVRecord row = officeRecords.get(idx);
            String oUid = officesMap.get(row.get("name"));
            String cEmail = "_:chan_off_email_" + idx;
            String cPhone = "_:chan_off_phone_" + idx;

            mutations.add(createChannelMap(cEmail, "email", row.get("email"), "all_students",
                    List.of("Mon", "Tue", "Wed", "Thu", "Fri"), "08:00", "17:00"));
            mutations.add(createChannelMap(cPhone, "phone", row.get("phone"), "all_students",
                    List.of("Mon", "Tue", "Wed", "Thu", "Fri"), "08:30", "16:30"));

            Map<String, Object> officeNode = new LinkedHashMap<>();
            officeNode.put("uid", oUid);
            officeNode.put("dgraph.type", "Office");
            officeNode.put("name", row.get("name"));
            officeNode.put("phone", row.get("phone"));
            officeNode.put("email", row.get("email"));
            officeNode.put("location", row.get("location"));
            officeNode.put("has_channel", List.of(Map.of("uid", cEmail), Map.of("uid", cPhone)));
            mutations.add(officeNode);
        }

        // Subject mutations
        for (CSVRecord row : subjectRecords) {
            String code = row.get("code");
            Map<String, Object> subNode = new LinkedHashMap<>();
            subNode.put("uid", subjectsMap.get(code));
            subNode.put("dgraph.type", "Subject");
            subNode.put("code", code);
            subNode.put("name", row.get("name"));
            subNode.put("credits", Integer.parseInt(row.get("credits")));
            mutations.add(subNode);
        }

        // Lecturer mutations
        String facultyOfficeCntt = officesMap.get("Văn phòng Khoa CNTT");
        String facultyOfficeKt = officesMap.get("Văn phòng Khoa Kinh tế");

        for (Map.Entry<String, Map<String, Object>> entry : lecturersMap.entrySet()) {
            String gvCode = entry.getKey();
            Map<String, Object> gv = entry.getValue();
            String lUid = (String) gv.get("uid");
            String mCode = (String) gv.get("major_code");
            String majorUid = majorsMap.get(mCode);
            boolean isHead = (Boolean) gv.get("is_head");

            String escalateTarget;
            if (isHead) {
                if (List.of("KTPM", "KHMT", "HTTT").contains(mCode)) {
                    escalateTarget = facultyOfficeCntt;
                } else {
                    escalateTarget = facultyOfficeKt;
                }
            } else {
                escalateTarget = deptHeads.getOrDefault(mCode, facultyOfficeCntt);
            }

            int numCode = Integer.parseInt(gvCode.substring(2));
            String chEmail = "_:chan_gv_email_" + gvCode;
            String chZalo = "_:chan_gv_zalo_" + gvCode;
            String chPhone = "_:chan_gv_phone_" + gvCode;
            String chOffice = "_:chan_gv_office_" + gvCode;

            mutations.add(createChannelMap(chEmail, "email", (String) gv.get("email"), "all_students",
                    List.of("Mon", "Tue", "Wed", "Thu", "Fri"), "08:00", "20:00"));
            mutations.add(createChannelMap(chZalo, "zalo", String.format("091%07d", numCode), "same_faculty",
                    List.of("Mon", "Tue", "Wed", "Thu", "Fri", "Sat"), "09:00", "18:00"));
            mutations.add(createChannelMap(chPhone, "phone", String.format("098%07d", numCode), "enrolled_only",
                    List.of("Tue", "Thu"), "08:30", "11:30"));
            mutations.add(createChannelMap(chOffice, "office_hours", "Văn phòng Bộ môn - Bàn số " + (numCode % 10 + 1),
                    "all_students", List.of("Mon", "Wed"), "14:00", "16:30"));

            Map<String, Object> lecturerNode = new LinkedHashMap<>();
            lecturerNode.put("uid", lUid);
            lecturerNode.put("dgraph.type", "Lecturer");
            lecturerNode.put("code", gv.get("code"));
            lecturerNode.put("name", gv.get("name"));
            lecturerNode.put("email", gv.get("email"));
            lecturerNode.put("title", gv.get("title"));
            lecturerNode.put("is_head", isHead);
            lecturerNode.put("belongs_to", Map.of("uid", majorUid));
            lecturerNode.put("has_channel", List.of(
                    Map.of("uid", chEmail),
                    Map.of("uid", chZalo),
                    Map.of("uid", chPhone),
                    Map.of("uid", chOffice)
            ));
            if (escalateTarget != null) {
                lecturerNode.put("escalates_to", Map.of("uid", escalateTarget));
            }
            mutations.add(lecturerNode);
        }

        // Section mutations
        Map<String, String> sectionsMap = new LinkedHashMap<>();
        for (CSVRecord row : readCsv("sections.csv")) {
            String code = row.get("code");
            String secUid = "_:sec_" + code;
            sectionsMap.put(code, secUid);

            Map<String, Object> secNode = new LinkedHashMap<>();
            secNode.put("uid", secUid);
            secNode.put("dgraph.type", "Section");
            secNode.put("code", code);
            secNode.put("semester", row.get("semester"));
            secNode.put("room", row.get("room"));
            secNode.put("of_subject", Map.of("uid", subjectsMap.get(row.get("subject_code"))));
            secNode.put("taught_by", Map.of("uid", lecturersMap.get(row.get("lecturer_code")).get("uid")));
            mutations.add(secNode);
        }

        // Topic mutations
        List<CSVRecord> topicRecords = readCsv("topics.csv");
        for (int idx = 0; idx < topicRecords.size(); idx++) {
            CSVRecord row = topicRecords.get(idx);
            String hType = row.get("handler_type");
            String hCode = row.get("handler_code");
            String targetUid = null;
            if ("OFFICE".equals(hType)) {
                targetUid = officesMap.get(hCode);
            } else if ("LECTURER".equals(hType) && lecturersMap.containsKey(hCode)) {
                targetUid = (String) lecturersMap.get(hCode).get("uid");
            }

            Map<String, Object> topicNode = new LinkedHashMap<>();
            topicNode.put("uid", "_:topic_" + idx);
            topicNode.put("dgraph.type", "Topic");
            topicNode.put("topic_name", row.get("topic_name"));
            topicNode.put("description", row.get("description"));
            if (targetUid != null) {
                topicNode.put("handles", List.of(Map.of("uid", targetUid)));
            }
            mutations.add(topicNode);
        }

        // User accounts
        System.out.println("7. Tạo tài khoản User hệ thống...");
        mutations.add(createUserMap("_:user_admin", "admin", PasswordUtil.hashPassword("Admin@123"),
                "Quản Trị Viên Hệ Thống", "admin@truong.edu.vn", "admin", false, true, null, null));

        mutations.add(createUserMap("_:user_canbo_cntt", "canbo_cntt", PasswordUtil.hashPassword("Canbo@123"),
                "Cán Bộ Khoa CNTT", "vp.cntt@truong.edu.vn", "staff", false, true, facultiesMap.get("CNTT"), null));

        mutations.add(createUserMap("_:user_canbo_kt", "canbo_kt", PasswordUtil.hashPassword("Canbo@123"),
                "Cán Bộ Khoa Kinh Tế", "vp.kt@truong.edu.vn", "staff", false, true, facultiesMap.get("KT"), null));

        String defaultGvHash = PasswordUtil.hashPassword("Gv@123");
        for (Map.Entry<String, Map<String, Object>> entry : lecturersMap.entrySet()) {
            String gvCode = entry.getKey();
            Map<String, Object> gv = entry.getValue();
            mutations.add(createUserMap("_:user_" + gvCode, "gv_" + gvCode.toLowerCase(), defaultGvHash,
                    (String) gv.get("name"), (String) gv.get("email"), "lecturer", false, true, null, null));
        }

        String defaultSvHash = PasswordUtil.hashPassword("Sv@123");
        for (CSVRecord row : readCsv("students.csv")) {
            String sId = row.get("student_id");
            String facUid = facultiesMap.get(row.get("faculty_code"));

            List<Map<String, String>> enrolledUids = new ArrayList<>();
            for (String secCode : row.get("enrolled_sections").split(";")) {
                String trimmed = secCode.trim();
                if (sectionsMap.containsKey(trimmed)) {
                    enrolledUids.add(Map.of("uid", sectionsMap.get(trimmed)));
                }
            }

            mutations.add(createUserMap("_:user_sv_" + sId, "sv_" + sId, defaultSvHash,
                    row.get("full_name"), row.get("email"), "student", true, true, facUid, enrolledUids));
        }

        System.out.println("8. Thực thi nạp " + mutations.size() + " Nodes/Edges vào Dgraph...");
        JsonNode res = dgraph.mutateSet(mutations);
        System.out.println(">>> THÀNH CÔNG: Đã nạp toàn bộ dữ liệu mẫu vào Dgraph! UIDs tạo mới: " + res.path("uids").size());
    }

    public String exportJsonBackup(String outputFile) throws IOException {
        String query = """
                {
                  faculties(func: type(Faculty)) {
                    uid
                    expand(_all_) {
                      uid
                      expand(_all_)
                    }
                  }
                  users(func: type(User)) {
                    uid
                    username
                    full_name
                    email
                    role
                    must_change_password
                    is_active
                    in_faculty { uid }
                    enrolled_in { uid }
                  }
                  topics(func: type(Topic)) {
                    uid
                    topic_name
                    description
                    handles { uid }
                  }
                }
                """;
        JsonNode data = dgraph.query(query);
        Path filepath = Paths.get(outputFile).toAbsolutePath();
        dgraph.getObjectMapper().copy()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .writeValue(filepath.toFile(), data);
        System.out.println(">>> THÀNH CÔNG: Đã sao lưu dữ liệu ra file: " + filepath);
        return filepath.toString();
    }

    public void restore() throws IOException {
        System.out.println("=== TIẾN HÀNH PHỤC HỒI DỮ LIỆU TỪ BẢN GỐC ===");
        setSchema(true);
        seedData();
        System.out.println(">>> PHỤC HỒI DỮ LIỆU HOÀN TẤT NGUYÊN TRẠNG!");
    }

    private Map<String, Object> createChannelMap(String uid, String type, String value, String visibility,
                                                 List<String> activeDays, String startTime, String endTime) {
        Map<String, Object> ch = new LinkedHashMap<>();
        ch.put("uid", uid);
        ch.put("dgraph.type", "Channel");
        ch.put("channel_type", type);
        ch.put("channel_value", value);
        ch.put("visibility", visibility);
        ch.put("active_days", activeDays);
        ch.put("start_time", startTime);
        ch.put("end_time", endTime);
        return ch;
    }

    private Map<String, Object> createUserMap(String uid, String username, String pwHash, String fullName,
                                              String email, String role, boolean mustChangePw, boolean isActive,
                                              String facultyUid, List<Map<String, String>> enrolledUids) {
        Map<String, Object> u = new LinkedHashMap<>();
        u.put("uid", uid);
        u.put("dgraph.type", "User");
        u.put("username", username);
        u.put("password_hash", pwHash);
        u.put("full_name", fullName);
        u.put("email", email);
        u.put("role", role);
        u.put("must_change_password", mustChangePw);
        u.put("is_active", isActive);
        if (facultyUid != null) {
            u.put("in_faculty", Map.of("uid", facultyUid));
        }
        if (enrolledUids != null && !enrolledUids.isEmpty()) {
            u.put("enrolled_in", enrolledUids);
        }
        return u;
    }
}
