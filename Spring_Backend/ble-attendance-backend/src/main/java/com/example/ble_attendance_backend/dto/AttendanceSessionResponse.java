package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.SessionStatus;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * @param status 服务端判定的有效状态：SCHEDULED 未开始、ACTIVE 可签到、INACTIVE 已结束
 */
public record AttendanceSessionResponse(Long sessionId, Long classId, LocalDate date, LocalTime startTime, LocalTime endTime,
                                        SessionStatus status) {
    public static AttendanceSessionResponse from(AttendanceSession session, SessionStatus status) {
        return new AttendanceSessionResponse(session.getId(), session.getClassroom().getId(), session.getDate(),
                session.getStartTime(), session.getEndTime(), status);
    }
}
