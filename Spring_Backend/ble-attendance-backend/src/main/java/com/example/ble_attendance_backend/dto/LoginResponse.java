// 文件作用：登录/用户信息响应 DTO（与 UserResponse 字段一致，供登录接口返回前端 User 模型）。
// 关联入口：AuthController 登录返回；对应前端 Models.kt 的 User。
// 【答辩定位：登录】
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.Role;

public record LoginResponse(Long userId, String email, Role role, String name, String avatar,
                            String studentNo, String major, String adminClass) {
// from：由 UserResponse 转换，保留角色枚举序列化为 TEACHER/STUDENT 字符串。
    public static LoginResponse from(UserResponse user) {
        return new LoginResponse(user.userId(), user.email(), user.role(), user.name(), user.avatar(),
                user.studentNo(), user.major(), user.adminClass());
    }
}
