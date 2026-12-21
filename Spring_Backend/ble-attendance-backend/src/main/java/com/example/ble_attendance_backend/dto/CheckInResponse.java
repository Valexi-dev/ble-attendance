// 文件作用：学生签到成功响应 DTO（场次/班级/学生 id、日期时间、签到后状态与首次签到时间）。
// 关联入口：AttendanceService.checkIn 返回；对应前端 Models.kt 的 CheckInResponse。
// 【答辩定位：学生签到】
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record CheckInResponse(Long sessionId, Long classId, Long studentId, LocalDate date, LocalTime startTime,
                              LocalTime endTime, AttendanceStatus status, Instant firstCheckInAt) {
// from：从签到后的考勤记录构造响应，firstCheckInAt 使用 effectiveFirstCheckInAt。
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
