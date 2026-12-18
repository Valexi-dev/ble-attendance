package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.User;

public record RandomRollCallResponse(Long studentId, String name, String studentNo, String email, String avatar) {
    public static RandomRollCallResponse from(User user) {
        return new RandomRollCallResponse(user.getId(), user.getName(), user.getStudentNo(), user.getEmail(),
                user.getAvatar());
    }
}
