// 文件作用：修改个人资料请求 DTO（昵称、头像、学号/工号、专业、行政班，均可选且带长度上限）。
// 关联入口：UserController PUT api/users/me；UserService 调用 User.updateProfile（null 字段保持原值）。
// 【答辩定位：个人资料】
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.Size;

// 长度约束：name<=120、avatar<=64、studentNo<=64、major<=120、adminClass<=120；字段可为 null 表示不修改。
public record UpdateProfileRequest(
        @Size(max = 120, message = "name must be at most 120 characters")
        String name,
        @Size(max = 64, message = "avatar must be at most 64 characters")
        String avatar,
        @Size(max = 64, message = "studentNo/staffNo must be at most 64 characters")
        String studentNo,
        @Size(max = 120, message = "major must be at most 120 characters")
        String major,
        @Size(max = 120, message = "adminClass must be at most 120 characters")
        String adminClass) {
}
