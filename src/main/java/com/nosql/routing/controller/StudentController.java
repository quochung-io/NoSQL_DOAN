package com.nosql.routing.controller;

import com.nosql.routing.dao.GraphDao;
import com.nosql.routing.dao.LecturerDao;
import com.nosql.routing.dao.LogDao;
import com.nosql.routing.dao.RoutingDao;
import com.nosql.routing.dao.UserDao;
import com.nosql.routing.security.AuthInterceptor;
import com.nosql.routing.security.FlashHelper;
import com.nosql.routing.service.RoutingService;
import com.nosql.routing.service.VisibilityService;
import com.nosql.routing.util.JsonHelper;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.*;

@Controller
@RequestMapping("/student")
public class StudentController {

    private final LecturerDao lecturerDao;
    private final UserDao userDao;
    private final RoutingDao routingDao;
    private final LogDao logDao;
    private final GraphDao graphDao;
    private final VisibilityService visibilityService;
    private final RoutingService routingService;

    public StudentController(LecturerDao lecturerDao, UserDao userDao, RoutingDao routingDao,
                             LogDao logDao, GraphDao graphDao, VisibilityService visibilityService,
                             RoutingService routingService) {
        this.lecturerDao = lecturerDao;
        this.userDao = userDao;
        this.routingDao = routingDao;
        this.logDao = logDao;
        this.graphDao = graphDao;
        this.visibilityService = visibilityService;
        this.routingService = routingService;
    }

    @GetMapping("/profile")
    @SuppressWarnings("unchecked")
    public String profile(HttpSession session, Model model) {
        Map<String, Object> currentUser = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        Map<String, Object> studentData = null;
        try {
            studentData = userDao.getStudentFullProfile(JsonHelper.str(currentUser, "username", ""));
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi tải hồ sơ sinh viên: " + e.getMessage());
        }

        if (studentData == null) {
            studentData = new LinkedHashMap<>();
            studentData.put("username", currentUser.get("username"));
            studentData.put("full_name", currentUser.get("full_name"));
            studentData.put("email", currentUser.get("email"));
            studentData.put("phone", currentUser.getOrDefault("phone", ""));
            studentData.put("faculty_name", "Chưa cập nhật");
            studentData.put("faculty_code", "-");
            studentData.put("enrolled_in", Collections.emptyList());
        }

        model.addAttribute("student", studentData);
        return "student/profile";
    }

    @PostMapping("/profile")
    @SuppressWarnings("unchecked")
    public String updateProfilePhone(@RequestParam(defaultValue = "") String phone,
                                     HttpSession session,
                                     RedirectAttributes redirectAttributes) {
        Map<String, Object> currentUser = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        String trimmedPhone = phone.trim();
        try {
            userDao.updatePhone(String.valueOf(currentUser.get("uid")), trimmedPhone);
            currentUser.put("phone", trimmedPhone);
            FlashHelper.add(redirectAttributes, "success", "Đã cập nhật số điện thoại liên hệ thành công!");
        } catch (Exception e) {
            FlashHelper.add(redirectAttributes, "danger", "Lỗi cập nhật: " + e.getMessage());
        }
        return "redirect:/student/profile";
    }

    @GetMapping("/search")
    public String search(
            @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "") String faculty,
            @RequestParam(defaultValue = "") String major,
            @RequestParam(defaultValue = "") String subject,
            Model model) {

        String trimmedKw = keyword.trim();
        List<Map<String, Object>> lecturers = Collections.emptyList();
        List<Map<String, Object>> faculties = Collections.emptyList();
        List<Map<String, Object>> subjects = Collections.emptyList();

        try {
            lecturers = lecturerDao.searchLecturers(trimmedKw, faculty, major, subject);
            faculties = lecturerDao.getAllFacultiesAndMajors();
            subjects = lecturerDao.getAllSubjects();
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi kết nối CSDL: " + e.getMessage());
        }

        model.addAttribute("lecturers", lecturers);
        model.addAttribute("faculties", faculties);
        model.addAttribute("subjects", subjects);
        model.addAttribute("selected_faculty", faculty);
        model.addAttribute("selected_major", major);
        model.addAttribute("selected_subject", subject);
        model.addAttribute("keyword", trimmedKw);
        return "student/search";
    }

    @GetMapping("/lecturer/{uid}")
    @SuppressWarnings("unchecked")
    public String lecturerDetail(@PathVariable String uid, HttpSession session, Model model, RedirectAttributes redirectAttributes) {
        Map<String, Object> lecturer;
        try {
            lecturer = lecturerDao.getByUid(uid);
        } catch (Exception e) {
            FlashHelper.add(redirectAttributes, "danger", "Lỗi truy vấn CSDL: " + e.getMessage());
            return "redirect:/student/search";
        }

        if (lecturer == null) {
            FlashHelper.add(redirectAttributes, "danger", "Không tìm thấy thông tin giảng viên.");
            return "redirect:/student/search";
        }

        Map<String, Object> currentUser = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        String userRole = JsonHelper.str(currentUser, "role", "student");

        logDao.recordAccess(String.valueOf(currentUser.get("uid")), uid);

        Map<String, Object> studentRelations;
        try {
            studentRelations = userDao.getStudentRelations(JsonHelper.str(currentUser, "username", ""));
        } catch (Exception e) {
            studentRelations = Map.of("faculty_uid", "", "enrolled_lecturer_uids", Collections.emptySet());
        }

        Map<String, Object> major = JsonHelper.firstMap(lecturer.get("belongs_to"));
        Map<String, Object> fac = major != null ? JsonHelper.firstMap(major.get("~has_major")) : null;
        if (fac == null) fac = Collections.emptyMap();
        String lecturerFacUid = JsonHelper.str(fac, "uid", null);

        List<Map<String, Object>> rawChannels = JsonHelper.asMapList(lecturer.get("has_channel"));
        List<Map<String, Object>> filteredChannels = visibilityService.filterChannels(
                rawChannels, studentRelations, lecturerFacUid, uid, userRole
        );

        model.addAttribute("lecturer", lecturer);
        model.addAttribute("channels", filteredChannels);
        model.addAttribute("faculty", fac);
        return "student/lecturer_detail";
    }

    @GetMapping("/lecturer/{uid}/fallback")
    public String lecturerFallback(@PathVariable String uid, Model model, RedirectAttributes redirectAttributes) {
        try {
            Map<String, Object> lecturer = lecturerDao.getByUid(uid);
            if (lecturer == null) {
                FlashHelper.add(redirectAttributes, "danger", "Không tìm thấy giảng viên.");
                return "redirect:/student/search";
            }
            Map<String, List<Map<String, Object>>> fallbackPlan = routingService.getFullFallbackPlan(uid);
            model.addAttribute("lecturer", lecturer);
            model.addAttribute("colleagues", fallbackPlan.getOrDefault("colleagues", Collections.emptyList()));
            model.addAttribute("escalation_targets", fallbackPlan.getOrDefault("escalation_targets", Collections.emptyList()));
            return "student/fallback_plan";
        } catch (Exception e) {
            FlashHelper.add(redirectAttributes, "danger", "Lỗi tải phương án thay thế: " + e.getMessage());
            return "redirect:/student/search";
        }
    }

    @GetMapping("/topics")
    public String topicSearch(@RequestParam(defaultValue = "") String keyword, Model model) {
        String trimmed = keyword.trim();
        List<Map<String, Object>> topics = Collections.emptyList();
        try {
            topics = routingDao.searchTopics(trimmed);
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi tìm kiếm chủ đề: " + e.getMessage());
        }
        model.addAttribute("topics", topics);
        model.addAttribute("keyword", trimmed);
        return "student/topic_search";
    }

    @GetMapping("/graph")
    public String graphExplorer() {
        return "student/graph_explorer";
    }

    @GetMapping("/api/graph-data")
    @ResponseBody
    public Map<String, Object> apiGraphData() {
        try {
            return graphDao.getNetworkGraph();
        } catch (Exception e) {
            return Map.of("nodes", Collections.emptyList(), "edges", Collections.emptyList());
        }
    }
}
