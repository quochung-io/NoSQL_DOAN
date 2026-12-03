package com.nosql.routing.service;

import com.nosql.routing.util.JsonHelper;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Nghiệp vụ kiểm tra quyền xem kênh liên lạc theo quan hệ đồ thị (ReBAC)
 * và kiểm tra khung giờ hoạt động theo thời gian thực.
 * Giữ nguyên logic từ app/services/visibility_service.py.
 */
@Service
public class VisibilityService {

    private static final Map<DayOfWeek, String> DAY_MAP = Map.of(
            DayOfWeek.MONDAY, "Mon",
            DayOfWeek.TUESDAY, "Tue",
            DayOfWeek.WEDNESDAY, "Wed",
            DayOfWeek.THURSDAY, "Thu",
            DayOfWeek.FRIDAY, "Fri",
            DayOfWeek.SATURDAY, "Sat",
            DayOfWeek.SUNDAY, "Sun"
    );

    public record ChannelStatus(boolean active, String message) {}

    @SuppressWarnings("unchecked")
    public ChannelStatus isChannelActiveNow(Map<String, Object> channel) {
        LocalDateTime now = LocalDateTime.now();
        String currentDayStr = DAY_MAP.get(now.getDayOfWeek());
        String currentTimeStr = now.format(DateTimeFormatter.ofPattern("HH:mm"));

        List<String> activeDays = Collections.emptyList();
        Object rawDays = channel.get("active_days");
        if (rawDays instanceof List<?> list) {
            activeDays = list.stream().map(String::valueOf).toList();
        }

        String startTime = JsonHelper.str(channel, "start_time", "");
        String endTime = JsonHelper.str(channel, "end_time", "");

        if (activeDays.isEmpty() || startTime.isEmpty() || endTime.isEmpty()) {
            return new ChannelStatus(true, "Sẵn sàng nhận tin");
        }

        if (!activeDays.contains(currentDayStr)) {
            String daysVn = String.join(", ", activeDays);
            return new ChannelStatus(false, "Chỉ hoạt động vào các ngày: " + daysVn);
        }

        if (startTime.compareTo(currentTimeStr) <= 0 && currentTimeStr.compareTo(endTime) <= 0) {
            return new ChannelStatus(true, "Đang khả dụng (" + startTime + " - " + endTime + ")");
        } else {
            return new ChannelStatus(false, "Ngoài giờ làm việc (Khung giờ: " + startTime + " - " + endTime + ")");
        }
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> filterChannels(
            List<Map<String, Object>> channels,
            Map<String, Object> studentRelations,
            String lecturerFacultyUid,
            String lecturerUid,
            String viewerRole) {

        if (channels == null) {
            return Collections.emptyList();
        }

        if (List.of("lecturer", "staff", "admin").contains(viewerRole)) {
            List<Map<String, Object>> result = new ArrayList<>();
            for (Map<String, Object> ch : channels) {
                ChannelStatus st = isChannelActiveNow(ch);
                Map<String, Object> chCopy = new LinkedHashMap<>(ch);
                chCopy.put("is_active_now", st.active());
                chCopy.put("status_message", st.message());
                chCopy.put("accessible", true);
                result.add(chCopy);
            }
            return result;
        }

        String studentFacUid = studentRelations != null ? (String) studentRelations.get("faculty_uid") : null;
        Set<String> enrolledGvUids = studentRelations != null && studentRelations.get("enrolled_lecturer_uids") instanceof Set<?> s
                ? (Set<String>) s
                : Collections.emptySet();

        boolean isSameFaculty = studentFacUid != null && lecturerFacultyUid != null && studentFacUid.equals(lecturerFacultyUid);
        boolean isEnrolled = lecturerUid != null && enrolledGvUids.contains(lecturerUid);

        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> ch : channels) {
            String vis = JsonHelper.str(ch, "visibility", "all_students");
            if ("hidden".equals(vis)) {
                continue;
            }

            boolean accessible = false;
            String reason = "";

            if ("all_students".equals(vis)) {
                accessible = true;
            } else if ("same_faculty".equals(vis)) {
                if (isSameFaculty) {
                    accessible = true;
                } else {
                    reason = "Kênh này chỉ dành cho sinh viên cùng Khoa";
                }
            } else if ("enrolled_only".equals(vis)) {
                if (isEnrolled) {
                    accessible = true;
                } else {
                    reason = "Chỉ sinh viên đang học lớp học phần của Thầy/Cô mới được xem";
                }
            }

            Map<String, Object> chCopy = new LinkedHashMap<>(ch);
            if (accessible) {
                ChannelStatus st = isChannelActiveNow(ch);
                chCopy.put("is_active_now", st.active());
                chCopy.put("status_message", st.message());
                chCopy.put("accessible", true);
            } else {
                chCopy.put("channel_value", "****** (Bị giới hạn)");
                chCopy.put("is_active_now", false);
                chCopy.put("status_message", reason);
                chCopy.put("accessible", false);
            }
            filtered.add(chCopy);
        }

        return filtered;
    }
}
