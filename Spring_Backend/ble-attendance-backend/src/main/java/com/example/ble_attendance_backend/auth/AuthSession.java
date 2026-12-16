package com.example.ble_attendance_backend.auth;

import com.example.ble_attendance_backend.exception.UnauthorizedException;
import jakarta.servlet.http.HttpSession;

/**
 * 登录会话中的账号标识。
 *
 * <p>退班与删除班级等破坏性操作只信任登录时写入 HttpSession 的账号 ID，
 * 不接受请求体或路径中可伪造的用户 ID。</p>
 */
public final class AuthSession {
    public static final String USER_ID = "AUTH_USER_ID";

    private AuthSession() {
    }

    public static Long requireUserId(HttpSession session) {
        Object value = session == null ? null : session.getAttribute(USER_ID);
        if (value instanceof Long userId) {
            return userId;
        }
        throw new UnauthorizedException("Login required");
    }
}
