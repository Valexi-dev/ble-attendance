// 文件作用：教师手工修改考勤状态请求 DTO（status 必填，取值为 AttendanceStatus 枚举名）。
// 关联入口：AttendanceController PUT api/attendance/sessions/{sessionId}/students/{studentId}；AttendanceService 调用 AttendanceRecord.applyManualUpdate。
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.AttendanceStatus;
import jakarta.validation.constraints.NotNull;

// status 非空校验；非法枚举值由 JSON 反序列化失败转为 400。
public record UpdateAttendanceRequest(@NotNull(message = "status is required") AttendanceStatus status) {
}
