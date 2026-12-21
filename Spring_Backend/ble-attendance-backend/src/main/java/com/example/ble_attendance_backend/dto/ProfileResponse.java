// 文件作用：个人资料响应 DTO（在 UserResponse 基础上增加 classCount：教师为创建班级数，学生为加入班级数）。
// 关联入口：UserController GET api/users/me；对应前端 Models.kt 的 Profile。
// 【答辩定位：个人资料】
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.User;

public record ProfileResponse(Long userId, String email, String role, String name, String avatar,
                              String studentNo, String major, String adminClass, long classCount) {
// from：角色输出为字符串 name；classCount 由 UserService 统计后传入。
    public static ProfileResponse from(User user, long classCount) {
        return new ProfileResponse(user.getId(), user.getEmail(), user.getRole().name(), user.getName(),
                user.getAvatar(), user.getStudentNo(), user.getMajor(), user.getAdminClass(), classCount);
    }
}
