package com.nosql.routing.controller;

import com.nosql.routing.dao.UserDao;
import com.nosql.routing.security.AuthInterceptor;
import com.nosql.routing.security.FlashHelper;
import com.nosql.routing.security.PasswordUtil;
import com.nosql.routing.util.JsonHelper;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashMap;
import java.util.Map;

@Controller
public class AuthController {

    private final UserDao userDao;

    public AuthController(UserDao userDao) {
        this.userDao = userDao;
    }

    @GetMapping("/")
    @SuppressWarnings("unchecked")
    public String index(HttpSession session) {
        Object rawUser = session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        if (rawUser instanceof Map<?, ?> map) {
            return redirectByRole(JsonHelper.str((Map<String, Object>) map, "role", ""));
        }
        return "redirect:/login";
    }

    @GetMapping("/login")
    public String loginForm() {
        return "auth/login";
    }

    @PostMapping("/login")
    public String loginSubmit(
            @RequestParam(defaultValue = "") String username,
            @RequestParam(defaultValue = "") String password,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {

        String trimmedUsername = username.trim();
        Map<String, Object> user;
        try {
            user = userDao.getByUsername(trimmedUsername);
        } catch (Exception e) {
            FlashHelper.add(model, "danger",
                    "Không thể kết nối tới CSDL Dgraph (Port 8080). Hãy đảm bảo Docker đang chạy container dgraph-alpha! Chi tiết lỗi: " + e.getMessage());
            return "auth/login";
        }

        if (user == null || !PasswordUtil.checkPassword(password, JsonHelper.str(user, "password_hash", ""))) {
            FlashHelper.add(model, "danger", "Tên đăng nhập hoặc mật khẩu không chính xác.");
            return "auth/login";
        }

        if (!JsonHelper.boolVal(user, "is_active", true)) {
            FlashHelper.add(model, "danger", "Tài khoản của bạn đã bị khóa. Vui lòng liên hệ Admin.");
            return "auth/login";
        }

        boolean mustChange = JsonHelper.boolVal(user, "must_change_password", false);
        Map<String, Object> sessionUser = new HashMap<>();
        sessionUser.put("uid", user.get("uid"));
        sessionUser.put("username", user.get("username"));
        sessionUser.put("full_name", user.get("full_name"));
        sessionUser.put("email", user.get("email"));
        sessionUser.put("phone", JsonHelper.str(user, "phone", ""));
        sessionUser.put("role", user.get("role"));
        sessionUser.put("must_change_password", mustChange);
        session.setAttribute(AuthInterceptor.SESSION_USER_KEY, sessionUser);

        FlashHelper.add(redirectAttributes, "success", "Xin chào, " + user.get("full_name") + "!");

        if (mustChange) {
            FlashHelper.add(redirectAttributes, "info", "Bạn cần đổi mật khẩu trong lần đăng nhập đầu tiên.");
            return "redirect:/change-password";
        }

        return "redirect:/dashboard";
    }

    @GetMapping("/logout")
    public String logout(HttpSession session, RedirectAttributes redirectAttributes) {
        session.invalidate();
        FlashHelper.add(redirectAttributes, "info", "Đã đăng xuất thành công.");
        return "redirect:/login";
    }

    @GetMapping("/change-password")
    public String changePasswordForm() {
        return "auth/change_password";
    }

    @PostMapping("/change-password")
    @SuppressWarnings("unchecked")
    public String changePasswordSubmit(
            @RequestParam(name = "old_password", defaultValue = "") String oldPassword,
            @RequestParam(name = "new_password", defaultValue = "") String newPassword,
            @RequestParam(name = "confirm_password", defaultValue = "") String confirmPassword,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {

        Map<String, Object> userSession = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        Map<String, Object> user;
        try {
            user = userDao.getByUid(String.valueOf(userSession.get("uid")));
        } catch (Exception e) {
            FlashHelper.add(model, "danger", "Lỗi truy vấn CSDL: " + e.getMessage());
            return "auth/change_password";
        }

        if (user == null || !PasswordUtil.checkPassword(oldPassword, JsonHelper.str(user, "password_hash", ""))) {
            FlashHelper.add(model, "danger", "Mật khẩu hiện tại không đúng.");
            return "auth/change_password";
        }

        if (newPassword.length() < 6) {
            FlashHelper.add(model, "danger", "Mật khẩu mới phải có tối thiểu 6 ký tự.");
            return "auth/change_password";
        }

        if (!newPassword.equals(confirmPassword)) {
            FlashHelper.add(model, "danger", "Xác nhận mật khẩu mới không khớp.");
            return "auth/change_password";
        }

        String newHash = PasswordUtil.hashPassword(newPassword);
        userDao.changePassword(String.valueOf(user.get("uid")), newHash);
        userSession.put("must_change_password", false);

        FlashHelper.add(redirectAttributes, "success", "Đổi mật khẩu thành công!");
        return "redirect:/dashboard";
    }

    @GetMapping("/dashboard")
    @SuppressWarnings("unchecked")
    public String dashboard(HttpSession session) {
        Map<String, Object> userSession = (Map<String, Object>) session.getAttribute(AuthInterceptor.SESSION_USER_KEY);
        if (userSession == null) {
            return "redirect:/login";
        }
        return redirectByRole(JsonHelper.str(userSession, "role", ""));
    }

    private String redirectByRole(String role) {
        return switch (role) {
            case "student" -> "redirect:/student/search";
            case "lecturer" -> "redirect:/lecturer/dashboard";
            case "staff" -> "redirect:/staff/dashboard";
            case "admin" -> "redirect:/admin/dashboard";
            default -> "redirect:/login";
        };
    }
}
