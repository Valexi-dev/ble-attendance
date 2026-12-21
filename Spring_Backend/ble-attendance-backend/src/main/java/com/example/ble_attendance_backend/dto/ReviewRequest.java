// 文件作用：请假/补签统一审批请求 DTO（approve 必填，comment 最多 500 字，targetStatus 仅补签同意时使用）。
// 关联入口：LeaveController POST api/leaves/{id}/review；AppealController POST api/appeals/{id}/review；对应前端 Models.kt 的 ReviewRequest。
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.AttendanceStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 请假 / 补签申诉的统一审批请求。 */
// 字段：approve=true 同意、false 驳回；comment 写入审批意见；targetStatus 为补签同意后的目标考勤状态（PRESENT/LATE 等）。
public record ReviewRequest(
        @NotNull(message = "approve is required") Boolean approve,
        @Size(max = 500, message = "comment must be at most 500 characters") String comment,
        AttendanceStatus targetStatus) {
}
