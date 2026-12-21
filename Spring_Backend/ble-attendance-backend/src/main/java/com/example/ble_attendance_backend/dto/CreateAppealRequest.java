// 文件作用：提交补签申诉请求 DTO（场次 id 必填，原因必填且不超过 500 字）。
// 关联入口：AppealController POST api/appeals；AppealService 校验场次已结束/允许补签/状态异常后创建申诉单。
// 【答辩定位：补签】
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 校验约束：sessionId 非空，reason 非空白且长度上限 500。
public record CreateAppealRequest(
        @NotNull(message = "sessionId is required") Long sessionId,
        @NotBlank(message = "reason is required")
        @Size(max = 500, message = "reason must be at most 500 characters") String reason) {
}
