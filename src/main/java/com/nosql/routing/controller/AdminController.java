package com.nosql.routing.controller;

import com.nosql.routing.dao.LecturerDao;
import com.nosql.routing.dao.LogDao;
import com.nosql.routing.dao.RoutingDao;
import com.nosql.routing.dao.UserDao;
import com.nosql.routing.db.DgraphClient;
import com.nosql.routing.security.FlashHelper;
import com.nosql.routing.security.PasswordUtil;
import com.nosql.routing.security.RequireRole;
import com.nosql.routing.service.DgraphSetupService;
import com.nosql.routing.util.JsonHelper;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Controller
@RequestMapping("/admin")
@RequireRole({"admin"})
public class AdminController {

    private final UserDao userDao;
    private final LogDao logDao;
    private final LecturerDao lecturerDao;
    private final RoutingDao routingDao;
    private final DgraphClient dgraph;
    private final DgraphSetupService setupService;

    public AdminController(UserDao userDao, LogDao logDao, LecturerDao lecturerDao,
                           RoutingDao routingDao, DgraphClient dgraph, DgraphSetupService setupService) {
        this.userDao = userDao;
        this.logDao = logDao;
        this.lecturerDao = lecturerDao;
        this.routingDao = routingDao;
        this.dgraph = dgraph;
        this.setupService = setupService;
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        List<Map<String, Object>> users = Collections.emptyList();
        List<Map<String, Object>> recentLogs = Collections.emptyList();
        List<Map<String, Object>> topLecturers = Collections.emptyList();
        List<Map<String, Object>> topics = Collections.emptyList();

        try {
            users = userDao.getAllUsers();
            recentLogs = logDao.getRecentLogs(10);
            List<Map<String, Object>> allStats = logDao.getViewStatistics();
            topLecturers = allStats.subList(0, Math.min(5, allStats.size()));
            topics = routingDao.searchTopics();
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi kết nối CSDL: " + e.getMessage());
        }

        model.addAttribute("total_users", users.size());
        model.addAttribute("recent_logs", recentLogs);
        model.addAttribute("top_lecturers", topLecturers);
        model.addAttribute("total_topics", topics.size());
        return "admin/dashboard";
    }

    @GetMapping("/users")
    public String userList(@RequestParam(defaultValue = "") String role, Model model) {
        List<Map<String, Object>> users = Collections.emptyList();
        String roleFilter = role;
        try {
            List<Map<String, Object>> allUsers = userDao.getAllUsers();
            if (roleFilter != null && !roleFilter.isBlank()) {
                final String targetRole = roleFilter;
                users = allUsers.stream().filter(u -> targetRole.equals(u.get("role"))).toList();
            } else {
                users = allUsers;
            }
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi kết nối CSDL khi tải danh sách người dùng: " + e.getMessage());
            roleFilter = "";
        }

        model.addAttribute("users", users);
        model.addAttribute("selected_role", roleFilter);
        return "admin/users";
    }

    @GetMapping("/topics")
    public String manageTopics(Model model) {
        List<Map<String, Object>> topics = Collections.emptyList();
        List<Map<String, Object>> lecturers = Collections.emptyList();
        try {
            topics = routingDao.searchTopics();
            lecturers = lecturerDao.searchLecturers();
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi tải chủ đề: " + e.getMessage());
        }
        model.addAttribute("topics", topics);
        model.addAttribute("lecturers", lecturers);
        return "admin/topics";
    }

    @PostMapping("/topics/add")
    public String addTopic(
            @RequestParam(name = "topic_name", required = false) String topicName,
            @RequestParam(defaultValue = "") String description,
            @RequestParam(name = "lecturer_uids", required = false) List<String> lecturerUids,
            RedirectAttributes redirectAttributes) {
        if (topicName != null && !topicName.isBlank()) {
            List<String> uids = lecturerUids != null ? lecturerUids : Collections.emptyList();
            routingDao.createTopic(topicName, description, uids);
            FlashHelper.add(redirectAttributes, "success",
                    "Đã tạo chủ đề \"" + topicName + "\" và phân công " + uids.size() + " giảng viên thành công!");
        }
        return "redirect:/admin/topics";
    }

    @PostMapping("/topics/update/{topicUid}")
    public String updateTopic(
            @PathVariable String topicUid,
            @RequestParam(name = "topic_name", required = false) String topicName,
            @RequestParam(defaultValue = "") String description,
            @RequestParam(name = "lecturer_uids", required = false) List<String> lecturerUids,
            RedirectAttributes redirectAttributes) {
        if (topicName != null && !topicName.isBlank()) {
            List<String> uids = lecturerUids != null ? lecturerUids : Collections.emptyList();
            routingDao.updateTopic(topicUid, topicName, description, uids);
            FlashHelper.add(redirectAttributes, "success", "Đã cập nhật chủ đề \"" + topicName + "\" thành công!");
        }
        return "redirect:/admin/topics";
    }

    @PostMapping("/topics/delete/{topicUid}")
    public String deleteTopic(@PathVariable String topicUid, RedirectAttributes redirectAttributes) {
        routingDao.deleteTopic(topicUid);
        FlashHelper.add(redirectAttributes, "info", "Đã xóa chủ đề.");
        return "redirect:/admin/topics";
    }

    @PostMapping("/users/toggle/{uid}")
    public String toggleUser(@PathVariable String uid, RedirectAttributes redirectAttributes) {
        try {
            Map<String, Object> user = userDao.getByUid(uid);
            if (user != null) {
                boolean currentState = JsonHelper.boolVal(user, "is_active", true);
                userDao.toggleActive(uid, currentState);
                String statusText = currentState ? "đã khóa" : "đã mở khóa";
                FlashHelper.add(redirectAttributes, "success", "Tài khoản " + user.get("username") + " " + statusText + " thành công.");
            } else {
                FlashHelper.add(redirectAttributes, "warning", "Không tìm thấy tài khoản người dùng.");
            }
        } catch (Exception e) {
            FlashHelper.add(redirectAttributes, "danger", "Lỗi thao tác: " + e.getMessage());
        }
        return "redirect:/admin/users";
    }

    @PostMapping("/users/reset-password/{uid}")
    public String resetPassword(@PathVariable String uid, RedirectAttributes redirectAttributes) {
        try {
            Map<String, Object> user = userDao.getByUid(uid);
            if (user != null) {
                userDao.resetPassword(uid, "Sv@123");
                FlashHelper.add(redirectAttributes, "success",
                        "Đã đặt lại mật khẩu cho " + user.get("username") + " thành \"Sv@123\" (bắt buộc đổi khi đăng nhập).");
            } else {
                FlashHelper.add(redirectAttributes, "warning", "Không tìm thấy tài khoản người dùng.");
            }
        } catch (Exception e) {
            FlashHelper.add(redirectAttributes, "danger", "Lỗi đặt lại mật khẩu: " + e.getMessage());
        }
        return "redirect:/admin/users";
    }

    @GetMapping("/import-students")
    public String importStudentsForm() {
        return "admin/import_students";
    }

    @PostMapping("/import-students")
    public String importStudentsSubmit(@RequestParam(name = "file", required = false) MultipartFile file,
                                       Model model,
                                       RedirectAttributes redirectAttributes) {
        if (file == null || file.isEmpty() || file.getOriginalFilename() == null || !file.getOriginalFilename().endsWith(".csv")) {
            FlashHelper.add(model, "danger", "Vui lòng chọn một file CSV hợp lệ.");
            return "admin/import_students";
        }

        try (Reader reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8);
             CSVParser parser = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).setTrim(true).build().parse(reader)) {

            Map<String, String> faculties = new HashMap<>();
            for (Map<String, Object> f : lecturerDao.getAllFacultiesAndMajors()) {
                faculties.put(JsonHelper.str(f, "code", ""), JsonHelper.str(f, "uid", ""));
            }

            List<Map<String, Object>> mutations = new ArrayList<>();
            String defaultHash = PasswordUtil.hashPassword("Sv@123");
            int count = 0;

            for (CSVRecord row : parser) {
                String sId = row.get("student_id");
                String fCode = row.isMapped("faculty_code") ? row.get("faculty_code") : "";
                String facUid = faculties.get(fCode);

                Map<String, Object> userNode = new LinkedHashMap<>();
                userNode.put("uid", "_:new_sv_" + sId);
                userNode.put("dgraph.type", "User");
                userNode.put("username", "sv_" + sId);
                userNode.put("password_hash", defaultHash);
                userNode.put("full_name", row.get("full_name"));
                userNode.put("email", row.get("email"));
                userNode.put("role", "student");
                userNode.put("must_change_password", true);
                userNode.put("is_active", true);
                if (facUid != null && !facUid.isBlank()) {
                    userNode.put("in_faculty", Map.of("uid", facUid));
                }
                mutations.add(userNode);
                count++;
            }

            if (!mutations.isEmpty()) {
                dgraph.mutateSet(mutations);
                FlashHelper.add(redirectAttributes, "success", "Đã import thành công " + count + " tài khoản sinh viên từ CSV!");
            } else {
                FlashHelper.add(redirectAttributes, "warning", "File CSV không có dữ liệu.");
            }
            return "redirect:/admin/users";
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi khi xử lý file CSV: " + e.getMessage());
            return "admin/import_students";
        }
    }

    @GetMapping("/backup")
    public String backupRestorePage() {
        return "admin/backup";
    }

    @PostMapping("/backup")
    public String backupRestoreAction(@RequestParam(defaultValue = "") String action, Model model) {
        if ("backup".equals(action)) {
            try {
                String filepath = setupService.exportJsonBackup("backup_data.json");
                FlashHelper.add(model, "success", "Đã tạo bản sao lưu thành công tại: " + filepath);
            } catch (Exception e) {
                FlashHelper.add(model, "danger", "Lỗi sao lưu: " + e.getMessage());
            }
        } else if ("restore".equals(action)) {
            try {
                setupService.restore();
                FlashHelper.add(model, "success", "Đã phục hồi CSDL đồ thị nguyên trạng thành công!");
            } catch (Exception e) {
                FlashHelper.add(model, "danger", "Lỗi phục hồi: " + e.getMessage());
            }
        } else if ("simulate_disaster".equals(action)) {
            try {
                dgraph.dropAll();
                FlashHelper.add(model, "danger",
                        "CẢNH BÁO: Đã giả lập sự cố xóa sạch toàn bộ CSDL (Drop All)! Hãy bấm nút Phục hồi (Restore) để khôi phục.");
            } catch (Exception e) {
                FlashHelper.add(model, "danger", "Lỗi giả lập: " + e.getMessage());
            }
        }
        return "admin/backup";
    }

    @GetMapping("/logs")
    public String logs(Model model) {
        List<Map<String, Object>> recentLogs = Collections.emptyList();
        List<Map<String, Object>> stats = Collections.emptyList();
        try {
            recentLogs = logDao.getRecentLogs(100);
            stats = logDao.getViewStatistics();
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi truy vấn nhật ký: " + e.getMessage());
        }
        model.addAttribute("logs", recentLogs);
        model.addAttribute("stats", stats);
        return "admin/logs";
    }
}
