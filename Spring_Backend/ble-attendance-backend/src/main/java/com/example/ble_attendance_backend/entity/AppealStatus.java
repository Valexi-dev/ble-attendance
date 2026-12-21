// 文件作用：补签申诉审批状态枚举：PENDING 待审批、APPROVED 已同意、REJECTED 已驳回。
// 关联入口：MakeupAppeal.status、AppealService 审批与列表过滤。
// 【答辩定位：补签】
package com.example.ble_attendance_backend.entity;

public enum AppealStatus {
    PENDING,
    APPROVED,
    REJECTED
}
