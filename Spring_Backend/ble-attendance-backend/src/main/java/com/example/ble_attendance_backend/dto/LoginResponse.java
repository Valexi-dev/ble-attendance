package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.Role;

public record LoginResponse(Long userId, String email, Role role, String name, String avatar,
                            String studentNo, String major, String adminClass) {
    public static LoginResponse from(UserResponse user) {
        return new LoginResponse(user.userId(), user.email(), user.role(), user.name(), user.avatar(),
                user.studentNo(), user.major(), user.adminClass());
    }
}
