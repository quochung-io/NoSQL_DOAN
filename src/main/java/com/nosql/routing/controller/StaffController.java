package com.nosql.routing.controller;

import com.nosql.routing.dao.LecturerDao;
import com.nosql.routing.dao.RoutingDao;
import com.nosql.routing.dao.UserDao;
import com.nosql.routing.security.AuthInterceptor;
import com.nosql.routing.security.FlashHelper;
import com.nosql.routing.security.RequireRole;
import com.nosql.routing.util.JsonHelper;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.*;

@Controller
@RequestMapping("/staff")
@RequireRole({"staff", "admin"})
public class StaffController {

    private final LecturerDao lecturerDao;
    private final UserDao userDao;
    private final RoutingDao routingDao;

    public StaffController(LecturerDao lecturerDao, UserDao userDao, RoutingDao routingDao) {
        this.lecturerDao = lecturerDao;
        this.userDao = userDao;
        this.routingDao = routingDao;
    }

    @GetMapping("/dashboard")
    @SuppressWarnings("unchecked")
    public String dashboard(HttpSession session, Model model) {
        Map<String, Object> currentUser = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        String userUid = String.valueOf(currentUser.get("uid"));

        String facCode = null;
        String facName = "Khoa";
        List<Map<String, Object>> facultyLecturers = Collections.emptyList();
        List<Map<String, Object>> facultyStudents = Collections.emptyList();
        List<Map<String, Object>> topics = Collections.emptyList();

        try {
            Map<String, Object> userDetail = userDao.getByUid(userUid);
            Map<String, Object> facObj = userDetail != null ? JsonHelper.firstMap(userDetail.get("in_faculty")) : null;
            if (facObj != null) {
                facCode = JsonHelper.str(facObj, "code", null);
                facName = JsonHelper.str(facObj, "name", "Khoa");
            }

            facultyLecturers = lecturerDao.searchLecturers("", facCode != null ? facCode : "", "", "");

            List<Map<String, Object>> allUsers = userDao.getAllUsers();
            final String targetFacCode = facCode;
            facultyStudents = allUsers.stream()
                    .filter(u -> "student".equals(u.get("role")) && (targetFacCode == null || targetFacCode.equals(u.get("faculty_code"))))
                    .toList();

            topics = routingDao.searchTopics();
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi tải dữ liệu khoa: " + e.getMessage());
        }

        model.addAttribute("fac_code", facCode);
        model.addAttribute("fac_name", facName);
        model.addAttribute("lecturers", facultyLecturers);
        model.addAttribute("students", facultyStudents);
        model.addAttribute("topics", topics);
        model.addAttribute("all_lecturers", facultyLecturers);
        return "staff/dashboard";
    }

    @PostMapping("/topics/add")
    public String addTopic(
            @RequestParam(name = "topic_name", required = false) String topicName,
            @RequestParam(defaultValue = "") String description,
            @RequestParam(name = "lecturer_uids", required = false) List<String> lecturerUids,
            RedirectAttributes redirectAttributes) {
        if (topicName != null && !topicName.isBlank()) {
            try {
                List<String> uids = lecturerUids != null ? lecturerUids : Collections.emptyList();
                routingDao.createTopic(topicName, description, uids);
                FlashHelper.add(redirectAttributes, "success",
                        "Đã tạo chủ đề \"" + topicName + "\" và phân công " + uids.size() + " giảng viên phụ trách thành công!");
            } catch (Exception e) {
                FlashHelper.add(redirectAttributes, "danger", "Lỗi tạo chủ đề: " + e.getMessage());
            }
        }
        return "redirect:/staff/dashboard";
    }

    @PostMapping("/topics/update/{topicUid}")
    public String updateTopic(
            @PathVariable String topicUid,
            @RequestParam(name = "topic_name", required = false) String topicName,
            @RequestParam(defaultValue = "") String description,
            @RequestParam(name = "lecturer_uids", required = false) List<String> lecturerUids,
            RedirectAttributes redirectAttributes) {
        if (topicName != null && !topicName.isBlank()) {
            try {
                List<String> uids = lecturerUids != null ? lecturerUids : Collections.emptyList();
                routingDao.updateTopic(topicUid, topicName, description, uids);
                FlashHelper.add(redirectAttributes, "success", "Đã cập nhật chủ đề \"" + topicName + "\" thành công!");
            } catch (Exception e) {
                FlashHelper.add(redirectAttributes, "danger", "Lỗi cập nhật chủ đề: " + e.getMessage());
            }
        }
        return "redirect:/staff/dashboard";
    }

    @PostMapping("/topics/delete/{topicUid}")
    public String deleteTopic(@PathVariable String topicUid, RedirectAttributes redirectAttributes) {
        try {
            routingDao.deleteTopic(topicUid);
            FlashHelper.add(redirectAttributes, "info", "Đã xóa chủ đề xử lý.");
        } catch (Exception e) {
            FlashHelper.add(redirectAttributes, "danger", "Lỗi xóa chủ đề: " + e.getMessage());
        }
        return "redirect:/staff/dashboard";
    }
}
