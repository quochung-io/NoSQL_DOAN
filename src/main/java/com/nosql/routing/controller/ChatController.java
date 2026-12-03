package com.nosql.routing.controller;

import com.nosql.routing.dao.ChatDao;
import com.nosql.routing.dao.LecturerDao;
import com.nosql.routing.dao.UserDao;
import com.nosql.routing.security.AuthInterceptor;
import com.nosql.routing.security.FlashHelper;
import com.nosql.routing.util.JsonHelper;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@Controller
@RequestMapping("/chat")
public class ChatController {

    private final ChatDao chatDao;
    private final LecturerDao lecturerDao;
    private final UserDao userDao;

    public ChatController(ChatDao chatDao, LecturerDao lecturerDao, UserDao userDao) {
        this.chatDao = chatDao;
        this.lecturerDao = lecturerDao;
        this.userDao = userDao;
    }

    @GetMapping({"", "/"})
    @SuppressWarnings("unchecked")
    public String messenger(@RequestParam(name = "with", required = false) String selectedUid,
                            HttpSession session,
                            Model model) {
        Map<String, Object> currentUser = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        String userUid = String.valueOf(currentUser.get("uid"));

        String facCode = null;
        List<Map<String, Object>> contacts = Collections.emptyList();
        Map<String, Object> supportContacts = new HashMap<>();
        supportContacts.put("admin", null);
        supportContacts.put("staff", null);

        try {
            Map<String, Object> userDetail = userDao.getByUid(userUid);
            if (userDetail != null) {
                Map<String, Object> facObj = JsonHelper.firstMap(userDetail.get("in_faculty"));
                if (facObj != null) {
                    facCode = JsonHelper.str(facObj, "code", null);
                }
            }
            contacts = chatDao.getActiveConversations(userUid);
            supportContacts = chatDao.getSupportContacts(facCode);
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi kết nối CSDL tin nhắn: " + e.getMessage());
        }

        Map<String, Object> selectedPartner = null;
        if (selectedUid != null && !selectedUid.isBlank()) {
            for (Map<String, Object> c : contacts) {
                if (Objects.equals(String.valueOf(c.get("uid")), selectedUid)) {
                    selectedPartner = c;
                    break;
                }
            }

            if (selectedPartner == null) {
                try {
                    Map<String, Object> u = userDao.getByUid(selectedUid);
                    if (u != null) {
                        String role = JsonHelper.str(u, "role", "");
                        String roleVn = switch (role) {
                            case "admin" -> "Quản Trị Viên";
                            case "staff" -> "Cán Bộ Khoa (Trưởng Khoa)";
                            case "lecturer" -> "Giảng Viên";
                            case "student" -> "Sinh Viên";
                            default -> role;
                        };
                        selectedPartner = new LinkedHashMap<>();
                        selectedPartner.put("uid", u.get("uid"));
                        selectedPartner.put("name", u.get("full_name"));
                        selectedPartner.put("sub_info", roleVn + " • @" + u.get("username"));
                        selectedPartner.put("email", JsonHelper.str(u, "email", ""));
                        selectedPartner.put("role", role);
                    } else {
                        Map<String, Object> gv = lecturerDao.getByUid(selectedUid);
                        if (gv != null) {
                            selectedPartner = new LinkedHashMap<>();
                            selectedPartner.put("uid", gv.get("uid"));
                            selectedPartner.put("name", gv.get("name"));
                            selectedPartner.put("sub_info", JsonHelper.str(gv, "title", "Giảng viên") + " • " + gv.get("code"));
                            selectedPartner.put("email", JsonHelper.str(gv, "email", ""));
                            selectedPartner.put("role", "lecturer");
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }

        if (selectedPartner == null && !contacts.isEmpty()) {
            selectedPartner = contacts.get(0);
        }

        model.addAttribute("contacts", contacts);
        model.addAttribute("selected_partner", selectedPartner);
        model.addAttribute("support_contacts", supportContacts);
        return "chat/messenger";
    }

    @GetMapping("/api/messages/{partnerUid}")
    @ResponseBody
    @SuppressWarnings("unchecked")
    public Map<String, Object> getMessages(@PathVariable String partnerUid, HttpSession session) {
        Map<String, Object> currentUser = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        List<Map<String, Object>> messages = Collections.emptyList();
        try {
            messages = chatDao.getConversation(String.valueOf(currentUser.get("uid")), partnerUid, 50);
        } catch (Exception ignored) {
        }
        return Map.of("messages", messages);
    }

    @PostMapping("/api/send")
    @ResponseBody
    @SuppressWarnings("unchecked")
    public ResponseEntity<Map<String, Object>> sendMessage(@RequestBody(required = false) Map<String, Object> body,
                                                           HttpSession session) {
        Map<String, Object> currentUser = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        if (body == null) body = Collections.emptyMap();

        String receiverUid = body.get("receiver_uid") != null ? String.valueOf(body.get("receiver_uid")) : "";
        String text = body.get("text") != null ? String.valueOf(body.get("text")).trim() : "";

        if (receiverUid.isBlank() || text.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Dữ liệu không hợp lệ"));
        }

        try {
            String msgId = chatDao.sendMessage(String.valueOf(currentUser.get("uid")), receiverUid, text);
            Map<String, Object> res = new HashMap<>();
            res.put("success", true);
            res.put("msg_id", msgId);
            return ResponseEntity.ok(res);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("error", e.getMessage()));
        }
    }
}
