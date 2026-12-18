package com.example.ble_attendance_backend.entity;

public enum AttendanceStatus {
    PRESENT,
    ABSENT,
    LATE,
    LEAVE,
    /** 仅用于响应展示：非结束场次未签到（绝不写入数据库）。 */
    PENDING
}
