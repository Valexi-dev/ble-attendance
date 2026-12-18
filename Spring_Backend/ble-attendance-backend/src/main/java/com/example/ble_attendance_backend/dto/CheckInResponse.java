package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record CheckInResponse(Long sessionId, Long classId, Long studentId, LocalDate date, LocalTime startTime,
                              LocalTime endTime, AttendanceStatus status, Instant firstCheckInAt) {
    public static CheckInResponse from(AttendanceRecord record) {
        return new CheckInResponse(
                record.getSession().getId(),
                record.getSession().getClassroom().getId(),
                record.getStudent().getId(),
                record.getSession().getDate(),
                record.getSession().getStartTime(),
                record.getSession().getEndTime(),
                record.getStatus(),
                record.effectiveFirstCheckInAt());
    }
}
