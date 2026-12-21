// 文件作用：未登录/会话失效异常，映射为 HTTP 401 + ApiError JSON。
// 关联入口：AuthSession.requireUserId 读取 HttpSession 失败时抛出；Android 端提示会话过期需重新登录。
// 【答辩定位：登录】
package com.example.ble_attendance_backend.exception;

// 非受检异常，message 一般为 "Login required"。
public class UnauthorizedException extends RuntimeException {
    public UnauthorizedException(String message) {
        super(message);
    }
}
