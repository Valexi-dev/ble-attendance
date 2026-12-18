package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.User;

public record ProfileResponse(Long userId, String email, String role, String name, String avatar,
                              String studentNo, String major, String adminClass, long classCount) {
    public static ProfileResponse from(User user, long classCount) {
        return new ProfileResponse(user.getId(), user.getEmail(), user.getRole().name(), user.getName(),
                user.getAvatar(), user.getStudentNo(), user.getMajor(), user.getAdminClass(), classCount);
    }
}
