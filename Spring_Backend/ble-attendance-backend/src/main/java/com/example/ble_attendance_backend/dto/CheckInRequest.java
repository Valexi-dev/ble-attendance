// 文件作用：学生签到请求 DTO：学生 id 必填，code 为数字口令、qrToken 为动态二维码令牌；普通模式可为空，CODE/QR 模式必须提供对应凭证。
// 关联入口：AttendanceController POST api/classes/{classId}/attendance/check-in；AttendanceService 校验口令/令牌与时间窗。
// 【答辩定位：学生签到】
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 学生按班级签到：场次由服务端在事务内决定。
 * code / qrToken 仅在对应签到方式的场次中需要，普通签到可为空。
 */
public record CheckInRequest(
        @NotNull(message = "studentId is required") Long studentId,
        String code,
        String qrToken) {
// 兼容旧调用：单参构造仅把 code 与 qrToken 置为 null，服务端仍按场次模式调用 verifyCheckInCredential 校验（CODE/QR 模式会因缺少凭证失败）。
    public CheckInRequest(Long studentId) {
        this(studentId, null, null);
    }
}
