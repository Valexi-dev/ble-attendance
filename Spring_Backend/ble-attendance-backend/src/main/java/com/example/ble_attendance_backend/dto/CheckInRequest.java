package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 学生按班级签到：场次由服务端在事务内决定。
 * code / qrToken 仅在对应签到方式的场次中需要，普通签到可为空。
 */
public record CheckInRequest(
        @NotNull(message = "studentId is required") Long studentId,
        String code,
        String qrToken) {
    public CheckInRequest(Long studentId) {
        this(studentId, null, null);
    }
}
