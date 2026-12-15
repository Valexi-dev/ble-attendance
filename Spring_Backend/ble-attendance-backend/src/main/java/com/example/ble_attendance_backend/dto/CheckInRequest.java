package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotNull;

/** 学生按班级签到：场次由服务端在事务内决定，客户端不传 sessionId 或时间。 */
public record CheckInRequest(
        @NotNull(message = "studentId is required") Long studentId) {
}
