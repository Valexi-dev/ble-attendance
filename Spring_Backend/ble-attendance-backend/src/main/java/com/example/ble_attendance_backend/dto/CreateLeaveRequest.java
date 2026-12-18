package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public record CreateLeaveRequest(
        @NotNull(message = "classId is required") Long classId,
        @NotBlank(message = "type is required")
        @Size(max = 40, message = "type must be at most 40 characters") String type,
        @NotNull(message = "startAt is required") LocalDateTime startAt,
        @NotNull(message = "endAt is required") LocalDateTime endAt,
        @NotBlank(message = "reason is required")
        @Size(max = 500, message = "reason must be at most 500 characters") String reason) {
}
