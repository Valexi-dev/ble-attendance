package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record AttendanceHistoryResponse(Long sessionId, LocalDate date, LocalTime startTime, LocalTime endTime,
                                        AttendanceStatus status, Instant firstCheckInAt, Instant updatedAt,
                                        boolean ended, boolean allowMakeup) {
    /** 兼容旧调用：按记录存储状态返回。 */
    public static AttendanceHistoryResponse from(AttendanceRecord record) {
        return from(record, true, true);
    }

    /**
     * @param ended 场次是否已结束（教师结束或服务端时间到达结束时刻）
     * @param allowMakeup 该场次是否允许补签申诉
     */
    public static AttendanceHistoryResponse from(AttendanceRecord record, boolean ended, boolean allowMakeup) {
        return new AttendanceHistoryResponse(record.getSession().getId(), record.getSession().getDate(),
                record.getSession().getStartTime(), record.getSession().getEndTime(),
                record.effectiveStatus(ended), record.effectiveFirstCheckInAt(), record.getUpdatedAt(),
                ended, allowMakeup);
    }
}
