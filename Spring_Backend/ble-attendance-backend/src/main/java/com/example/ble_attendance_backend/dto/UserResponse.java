// 文件作用：用户信息响应 DTO（注册/登录及用户查询通用）。
// 关联入口：AuthController 注册返回、UserController 使用；LoginResponse.from 也基于本类转换；对应前端 Models.kt 的 User。
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;

public record UserResponse(Long userId, String email, Role role, String name, String avatar,
                           String studentNo, String major, String adminClass) {
// from：从 User 实体提取对外字段（不包含密码）。
    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getRole(), user.getName(),
                user.getAvatar(), user.getStudentNo(), user.getMajor(), user.getAdminClass());
    }
}
