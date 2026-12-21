// 文件作用：请假审批状态枚举：PENDING 待审批、APPROVED 已同意、REJECTED 已驳回；撤销请假会直接删除 PENDING 记录。
// 关联入口：LeaveRequest.status、LeaveService 审批与列表过滤。
// 【答辩定位：请假】
package com.example.ble_attendance_backend.entity;

public enum LeaveStatus {
    PENDING,
    APPROVED,
    REJECTED
}
