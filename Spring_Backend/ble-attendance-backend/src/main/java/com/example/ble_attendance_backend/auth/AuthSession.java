// 文件作用：登录会话辅助类——从 HttpSession 中读取登录时写入的当前用户 ID（属性名 AUTH_USER_ID），未登录抛 401。
// 关联入口：AuthController 登录成功后写入 session；退班/删班等破坏性操作（ClassroomController / ClassroomService）用 requireUserId 校验身份，不信任请求里可伪造的 userId。
// 【答辩定位：登录】
package com.example.ble_attendance_backend.auth;

import com.example.ble_attendance_backend.exception.UnauthorizedException;
import jakarta.servlet.http.HttpSession;

/**
 * 登录会话中的账号标识。
 *
 * <p>退班与删除班级等破坏性操作只信任登录时写入 HttpSession 的账号 ID，
 * 不接受请求体或路径中可伪造的用户 ID。</p>
 */
// 工具类：私有构造禁止实例化；USER_ID 为 session 属性键。
public final class AuthSession {
    public static final String USER_ID = "AUTH_USER_ID";

    private AuthSession() {
    }

// requireUserId：session 为空、属性不存在或类型不是 Long 时抛 UnauthorizedException（由 RestExceptionHandler 转为 401 JSON）；否则返回登录用户 id。
    public static Long requireUserId(HttpSession session) {
        Object value = session == null ? null : session.getAttribute(USER_ID);
        if (value instanceof Long userId) {
            return userId;
        }
        throw new UnauthorizedException("Login required");
    }
}
