// 文件作用：教师结束签到请求 DTO：必须提供 teacherId，服务端校验其为该场次班级的任课教师。
// 关联入口：AttendanceController POST api/attendance/sessions/{id}/stop；AttendanceService.stopSession。
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotNull;

/** 教师结束签到：只有该班级的任课教师可以操作。 */
// teacherId 必填。
public record StopSessionRequest(
        @NotNull(message = "teacherId is required") Long teacherId) {
}
