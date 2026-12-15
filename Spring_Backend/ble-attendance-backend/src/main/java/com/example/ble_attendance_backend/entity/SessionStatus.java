package com.example.ble_attendance_backend.entity;

/**
 * 考勤场次状态。
 *
 * <p>数据库里只存 ACTIVE（教师已发起，未手动结束）和 INACTIVE（教师已结束）。
 * SCHEDULED 只是接口返回的有效状态：场次仍在 ACTIVE，但当前时间还没到开始时间。</p>
 */
public enum SessionStatus {
    SCHEDULED,
    ACTIVE,
    INACTIVE
}
