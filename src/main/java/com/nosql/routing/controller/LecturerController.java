package com.nosql.routing.controller;

import com.nosql.routing.dao.LecturerDao;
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
@RequestMapping("/lecturer")
@RequireRole({"lecturer"})
public class LecturerController {

    private final LecturerDao lecturerDao;

    public LecturerController(LecturerDao lecturerDao) {
        this.lecturerDao = lecturerDao;
    }

    @GetMapping("/dashboard")
    @SuppressWarnings("unchecked")
    public String dashboard(HttpSession session, Model model) {
        Map<String, Object> user = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        Map<String, Object> lecturer = null;
        try {
            lecturer = lecturerDao.getByEmail(JsonHelper.str(user, "email", ""));
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi tải hồ sơ giảng viên: " + e.getMessage());
        }

        if (lecturer == null) {
            FlashHelper.add(model, "warning", "Chưa tìm thấy hồ sơ giảng viên liên kết.");
            model.addAttribute("lecturer", null);
            model.addAttribute("channels", Collections.emptyList());
            model.addAttribute("all_candidates", Collections.emptyList());
            return "lecturer/dashboard";
        }

        List<Map<String, Object>> channels = JsonHelper.asMapList(lecturer.get("has_channel"));

        List<Map<String, Object>> allLecturers = Collections.emptyList();
        List<Map<String, Object>> faculties = Collections.emptyList();
        try {
            allLecturers = lecturerDao.searchLecturers();
            faculties = lecturerDao.getAllFacultiesAndMajors();
        } catch (Exception ignored) {
        }

        String myUid = String.valueOf(lecturer.get("uid"));
        List<Map<String, Object>> otherLecturers = new ArrayList<>();
        for (Map<String, Object> g : allLecturers) {
            if (!Objects.equals(String.valueOf(g.get("uid")), myUid)) {
                otherLecturers.add(g);
            }
        }

        List<Map<String, Object>> offices = new ArrayList<>();
        for (Map<String, Object> f : faculties) {
            for (Map<String, Object> off : JsonHelper.asMapList(f.get("has_office"))) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("uid", off.get("uid"));
                item.put("name", off.get("name") + " (" + f.get("name") + ")");
                item.put("title", "Văn phòng đơn vị");
                offices.add(item);
            }
        }

        List<Map<String, Object>> allCandidates = new ArrayList<>(otherLecturers);
        allCandidates.addAll(offices);

        model.addAttribute("lecturer", lecturer);
        model.addAttribute("channels", channels);
        model.addAttribute("all_candidates", allCandidates);
        model.addAttribute("days_list", List.of("Mon", "Tue", "Wed", "Thu", "Fri", "Sat"));
        return "lecturer/dashboard";
    }

    @PostMapping("/escalation")
    @SuppressWarnings("unchecked")
    public String updateEscalation(@RequestParam(name = "target_uid", required = false) String targetUid,
                                   HttpSession session,
                                   RedirectAttributes redirectAttributes) {
        Map<String, Object> user = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        try {
            Map<String, Object> lecturer = lecturerDao.getByEmail(JsonHelper.str(user, "email", ""));
            if (lecturer != null && targetUid != null && !targetUid.isBlank()) {
                lecturerDao.updateEscalation(String.valueOf(lecturer.get("uid")), targetUid);
                FlashHelper.add(redirectAttributes, "success", "Đã cập nhật người tiếp nhận thay thế khi vắng mặt thành công!");
            }
        } catch (Exception e) {
            FlashHelper.add(redirectAttributes, "danger", "Lỗi thiết lập người thay thế: " + e.getMessage());
        }
        return "redirect:/lecturer/dashboard";
    }

    @PostMapping("/channels/add")
    @SuppressWarnings("unchecked")
    public String addChannel(
            @RequestParam(name = "channel_type") String channelType,
            @RequestParam(name = "channel_value") String channelValue,
            @RequestParam(defaultValue = "all_students") String visibility,
            @RequestParam(name = "active_days", required = false) List<String> activeDays,
            @RequestParam(name = "start_time", defaultValue = "08:00") String startTime,
            @RequestParam(name = "end_time", defaultValue = "17:00") String endTime,
            HttpSession session,
            RedirectAttributes redirectAttributes) {

        Map<String, Object> user = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        try {
            Map<String, Object> lecturer = lecturerDao.getByEmail(JsonHelper.str(user, "email", ""));
            if (lecturer == null) {
                FlashHelper.add(redirectAttributes, "danger", "Không tìm thấy giảng viên.");
                return "redirect:/lecturer/dashboard";
            }

            Map<String, Object> newChannel = new LinkedHashMap<>();
            newChannel.put("channel_type", channelType);
            newChannel.put("channel_value", channelValue);
            newChannel.put("visibility", visibility);
            newChannel.put("active_days", activeDays != null ? activeDays : Collections.emptyList());
            newChannel.put("start_time", startTime);
            newChannel.put("end_time", endTime);

            lecturerDao.addChannel(String.valueOf(lecturer.get("uid")), newChannel);
            FlashHelper.add(redirectAttributes, "success", "Thêm kênh liên lạc mới thành công!");
        } catch (Exception e) {
            FlashHelper.add(redirectAttributes, "danger", "Lỗi thêm kênh: " + e.getMessage());
        }
        return "redirect:/lecturer/dashboard";
    }

    @PostMapping("/channels/update/{channelUid}")
    public String updateChannel(
            @PathVariable String channelUid,
            @RequestParam(name = "channel_value") String channelValue,
            @RequestParam String visibility,
            @RequestParam(name = "active_days", required = false) List<String> activeDays,
            @RequestParam(name = "start_time", required = false) String startTime,
            @RequestParam(name = "end_time", required = false) String endTime,
            RedirectAttributes redirectAttributes) {

        Map<String, Object> updates = new LinkedHashMap<>();
        updates.put("channel_value", channelValue);
        updates.put("visibility", visibility);
        if (activeDays != null) {
            updates.put("active_days", activeDays);
        }
        updates.put("start_time", startTime != null ? startTime : "");
        updates.put("end_time", endTime != null ? endTime : "");

        try {
            lecturerDao.updateChannel(channelUid, updates);
            FlashHelper.add(redirectAttributes, "success", "Cập nhật kênh liên lạc thành công!");
        } catch (Exception e) {
            FlashHelper.add(redirectAttributes, "danger", "Lỗi cập nhật kênh: " + e.getMessage());
        }
        return "redirect:/lecturer/dashboard";
    }

    @PostMapping("/channels/delete/{channelUid}")
    public String deleteChannel(@PathVariable String channelUid, RedirectAttributes redirectAttributes) {
        try {
            lecturerDao.deleteChannel(channelUid);
            FlashHelper.add(redirectAttributes, "info", "Đã xóa kênh liên lạc.");
        } catch (Exception e) {
            FlashHelper.add(redirectAttributes, "danger", "Lỗi xóa kênh: " + e.getMessage());
        }
        return "redirect:/lecturer/dashboard";
    }
}
