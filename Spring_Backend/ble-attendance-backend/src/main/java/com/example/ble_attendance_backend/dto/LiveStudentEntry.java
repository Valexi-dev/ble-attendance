package com.example.ble_attendance_backend.dto;

import java.time.Instant;

public record LiveStudentEntry(Long studentId, String name, String studentNo, String email, String status,
                               Instant firstCheckInAt, boolean checkedIn, boolean pending) {
}
