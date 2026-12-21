// 文件作用：教师端考勤记录响应 DTO（学生信息、展示状态、考勤时间、首次签到时间、最近更正信息与是否人工调整）。
// 关联入口：AttendanceService 场次考勤明细返回；对应前端 Models.kt 的 AttendanceRecord。
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import java.time.Instant;

public record AttendanceRecordResponse(Long studentId, String email, String name, String studentNo,
                                       AttendanceStatus status, Instant attendanceTime,
                                       Instant firstCheckInAt, Instant updatedAt, Long updatedBy,
                                       boolean manuallyAdjusted) {
    /** 兼容旧调用：按记录存储状态返回。 */
// from(record)：兼容旧调用，默认场次已结束。
    public static AttendanceRecordResponse from(AttendanceRecord record) {
        return from(record, true);
    }

    /** @param sessionEnded 场次是否已结束；未结束未签到且未手工更正时状态为 PENDING（不落库）。 */
// from(record, sessionEnded)：未结束且未签到未更正时输出 PENDING 展示态；firstCheckInAt 使用 effectiveFirstCheckInAt。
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
