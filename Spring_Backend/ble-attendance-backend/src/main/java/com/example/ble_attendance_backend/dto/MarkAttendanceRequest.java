// 文件作用：旧版/兼容用的考勤核验请求 DTO（verification 字段必填）；当前主签到流程使用 CheckInRequest。
// 关联入口：保留供兼容接口/测试使用，verification 为核验凭证字符串。
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotBlank;

// verification 非空白校验。
public record MarkAttendanceRequest(
        @NotBlank(message = "verification is required") String verification) {
}