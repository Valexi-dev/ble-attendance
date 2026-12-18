package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.AttendanceStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 请假 / 补签申诉的统一审批请求。 */
public record ReviewRequest(
        @NotNull(message = "approve is required") Boolean approve,
        @Size(max = 500, message = "comment must be at most 500 characters") String comment,
        AttendanceStatus targetStatus) {
}
