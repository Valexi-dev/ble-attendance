// 文件作用：权限不足异常（角色或身份不匹配），映射为 HTTP 403 + ApiError JSON。
// 关联入口：非任课教师操作班级/场次、非班级成员查看或签到、学生访问教师接口等场景抛出。
package com.example.ble_attendance_backend.exception;

// 非受检异常，message 说明无权限原因。
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
