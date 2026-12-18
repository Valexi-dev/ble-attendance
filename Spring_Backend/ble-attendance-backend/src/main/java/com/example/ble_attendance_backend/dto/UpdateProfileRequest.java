package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.Size;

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
