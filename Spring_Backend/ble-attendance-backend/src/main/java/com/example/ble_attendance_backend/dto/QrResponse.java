// 文件作用：动态二维码响应 DTO：token、二维码内容 payload（格式 BLEATT:<sessionId>:<token>）、过期时间字符串与刷新间隔秒数。
// 关联入口：AttendanceController GET api/attendance/sessions/{id}/qr；AttendanceService.issueQr 每次签发都会先删除该场次旧令牌再生成新令牌；前端 LiveSessionScreen 轮询并用 QrCodeImage 绘制。
package com.example.ble_attendance_backend.dto;

import java.time.Instant;

// refreshAfterSeconds 告诉教师端多少秒后刷新二维码；expiresAt 来源是 Instant.toString()，为 UTC 时间字符串而非业务时区本地时间。
public record QrResponse(Long sessionId, String token, String payload, String expiresAt, int refreshAfterSeconds) {
}
