package com.nosql.routing.security;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Tiện ích mã hóa và kiểm tra mật khẩu bằng BCrypt.
 * Tương thích hoàn toàn với các hash tạo từ Python bcrypt.
 */
public final class PasswordUtil {

    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();

    private PasswordUtil() {
    }

    public static String hashPassword(String password) {
        return ENCODER.encode(password);
    }

    public static boolean checkPassword(String password, String hashed) {
        if (password == null || hashed == null || hashed.isBlank()) {
            return false;
        }
        try {
            return ENCODER.matches(password, hashed);
        } catch (Exception e) {
            return false;
        }
    }
}
