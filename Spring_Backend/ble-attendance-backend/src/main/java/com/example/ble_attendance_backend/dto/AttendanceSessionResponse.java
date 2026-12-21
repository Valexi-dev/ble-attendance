// 文件作用：通用/学生端场次响应 DTO（不含数字口令与二维码令牌，防止泄露）；status 为服务端计算的展示状态。
// 关联入口：AttendanceService 场次列表/结束场次返回；对应前端 Models.kt 的 AttendanceSession。
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.CheckInMode;
import com.example.ble_attendance_backend.entity.SessionStatus;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 学生/通用场次响应：绝不包含数字口令或二维码令牌。
 *
 * @param status 服务端判定的有效状态：SCHEDULED 未开始、ACTIVE 可签到、INACTIVE 已结束
 */
public record AttendanceSessionResponse(Long sessionId, Long classId, LocalDate date, LocalTime startTime, LocalTime endTime,
                                        SessionStatus status, CheckInMode checkInMode, int allowEarlyMinutes,
                                        int lateThresholdMinutes, boolean allowMakeup) {
// from：从实体与计算好的有效状态构造响应。
    public static AttendanceSessionResponse from(AttendanceSession session, SessionStatus status) {
        return new AttendanceSessionResponse(session.getId(), session.getClassroom().getId(), session.getDate(),
                session.getStartTime(), session.getEndTime(), status, session.getCheckInMode(),
                session.getAllowEarlyMinutes(), session.getLateThresholdMinutes(), session.isAllowMakeup());
    }
}
