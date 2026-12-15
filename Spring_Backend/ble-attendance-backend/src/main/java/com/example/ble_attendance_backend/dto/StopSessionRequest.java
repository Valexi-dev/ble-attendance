package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotNull;

/** 教师结束签到：只有该班级的任课教师可以操作。 */
public record StopSessionRequest(
        @NotNull(message = "teacherId is required") Long teacherId) {
}
