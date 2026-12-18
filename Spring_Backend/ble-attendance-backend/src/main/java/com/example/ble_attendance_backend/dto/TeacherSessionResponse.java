package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.CheckInMode;
import com.example.ble_attendance_backend.entity.SessionStatus;
import java.time.LocalDate;
import java.time.LocalTime;

/** 教师场次信息：包含数字口令，仅任课教师可访问。 */
public record TeacherSessionResponse(Long sessionId, Long classId, LocalDate date, LocalTime startTime,
                                     LocalTime endTime, SessionStatus status, CheckInMode checkInMode,
                                     String checkInCode, int allowEarlyMinutes, int lateThresholdMinutes,
                                     boolean allowMakeup) {
    public static TeacherSessionResponse from(AttendanceSession session, SessionStatus status) {
        return new TeacherSessionResponse(session.getId(), session.getClassroom().getId(), session.getDate(),
                session.getStartTime(), session.getEndTime(), status, session.getCheckInMode(),
                session.getCheckInCode(), session.getAllowEarlyMinutes(), session.getLateThresholdMinutes(),
                session.isAllowMakeup());
    }
}
