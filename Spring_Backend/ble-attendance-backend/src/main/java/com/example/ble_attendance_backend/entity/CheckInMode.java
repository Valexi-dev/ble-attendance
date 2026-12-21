// 文件作用：签到方式枚举：NORMAL 普通一键、CODE 数字口令、QR 动态二维码。
// 关联入口：AttendanceSession.checkInMode、CreateSessionRequest 校验、AttendanceService 签到校验分支。
package com.example.ble_attendance_backend.entity;

/** 签到方式：普通一键、数字口令、动态二维码。 */
public enum CheckInMode {
    NORMAL,
    CODE,
    QR
}
