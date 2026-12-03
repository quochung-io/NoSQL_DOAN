package com.nosql.routing.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Arrays;
import java.util.Map;

/**
 * Interceptor kiểm tra đăng nhập và phân quyền theo vai trò (@RequireRole).
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String SESSION_USER_KEY = "user";

    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        HttpSession session = request.getSession(false);
        Map<String, Object> user = session != null ? (Map<String, Object>) session.getAttribute(SESSION_USER_KEY) : null;

        if (user == null) {
            if (request.getRequestURI().startsWith("/chat/api/") || request.getRequestURI().startsWith("/student/api/")) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"error\":\"Vui lòng đăng nhập.\"}");
                return false;
            }
            FlashHelper.addForRedirect(request, response, "warning", "Vui lòng đăng nhập để tiếp tục truy cập.");
            response.sendRedirect(request.getContextPath() + "/login");
            return false;
        }

        RequireRole requireRole = handlerMethod.getMethodAnnotation(RequireRole.class);
        if (requireRole == null) {
            requireRole = handlerMethod.getBeanType().getAnnotation(RequireRole.class);
        }

        if (requireRole != null) {
            String userRole = String.valueOf(user.getOrDefault("role", ""));
            boolean allowed = Arrays.asList(requireRole.value()).contains(userRole);
            if (!allowed) {
                FlashHelper.addForRedirect(request, response, "danger", "Bạn không có quyền thực hiện chức năng này.");
                response.sendRedirect(request.getContextPath() + "/dashboard");
                return false;
            }
        }

        return true;
    }
}
