package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import java.time.Instant;

public record AttendanceRecordResponse(Long studentId, String email, String name, String studentNo,
                                       AttendanceStatus status, Instant attendanceTime,
                                       Instant firstCheckInAt, Instant updatedAt, Long updatedBy,
                                       boolean manuallyAdjusted) {
    /** 兼容旧调用：按记录存储状态返回。 */
    public static AttendanceRecordResponse from(AttendanceRecord record) {
        return from(record, true);
    }

    /** @param sessionEnded 场次是否已结束；未结束未签到且未手工更正时状态为 PENDING（不落库）。 */
    public static AttendanceRecordResponse from(AttendanceRecord record, boolean sessionEnded) {
        return new AttendanceRecordResponse(
                record.getStudent().getId(),
                record.getStudent().getEmail(),
                record.getStudent().getName(),
                record.getStudent().getStudentNo(),
                record.effectiveStatus(sessionEnded),
                record.getAttendanceTime(),
                record.effectiveFirstCheckInAt(),
                record.getUpdatedAt(),
                record.getUpdatedBy(),
                record.isManuallyAdjusted());
    }
}
