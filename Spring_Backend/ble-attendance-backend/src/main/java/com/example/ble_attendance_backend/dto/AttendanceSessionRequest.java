package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.CheckInMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.time.LocalTime;

/** teacherId 必须是该班级的任课教师，服务端会按现有登录模型核对。 */
public record AttendanceSessionRequest(
        @NotNull(message = "classId is required") Long classId,
        @NotNull(message = "date is required") LocalDate date,
        @NotNull(message = "startTime is required") LocalTime startTime,
        @NotNull(message = "endTime is required") LocalTime endTime,
        @NotNull(message = "teacherId is required") Long teacherId,
        CheckInMode checkInMode,
        @Pattern(regexp = "[0-9]{4}|[0-9]{6}", message = "check-in code must be 4 or 6 digits")
        String checkInCode,
        @Min(value = 0, message = "allowEarlyMinutes must not be negative")
        @Max(value = 240, message = "allowEarlyMinutes must be at most 240")
        Integer allowEarlyMinutes,
        @Min(value = 0, message = "lateThresholdMinutes must not be negative")
        @Max(value = 240, message = "lateThresholdMinutes must be at most 240")
        Integer lateThresholdMinutes,
        Boolean allowMakeup) {

    /** 兼容原有 5 参数调用：默认普通签到、无提前、无迟到阈值、允许补签。 */
    public AttendanceSessionRequest(Long classId, LocalDate date, LocalTime startTime, LocalTime endTime, Long teacherId) {
        this(classId, date, startTime, endTime, teacherId, null, null, null, null, null);
    }
}
