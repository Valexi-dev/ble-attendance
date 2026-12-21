// 文件作用：考勤状态枚举：PRESENT 出勤、ABSENT 缺勤、LATE 迟到、LEAVE 请假、PENDING 待签到（仅响应展示，不入库）。
// 关联入口：AttendanceRecord.status / LeaveRequest 审批覆盖 / MakeupAppeal 状态 / 统计与导出。
package com.example.ble_attendance_backend.entity;

public enum AttendanceStatus {
    PRESENT,
    ABSENT,
    LATE,
    LEAVE,
    /** 仅用于响应展示：非结束场次未签到（绝不写入数据库）。 */
    PENDING
}
