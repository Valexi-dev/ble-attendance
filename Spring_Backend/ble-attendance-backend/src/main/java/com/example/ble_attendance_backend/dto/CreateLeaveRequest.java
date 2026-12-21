// 文件作用：学生提交请假请求 DTO（班级 id、类型、起止本地日期时间、原因）。
// 关联入口：LeaveController POST api/leaves；LeaveService 校验时间范围、班级成员身份后创建请假单。
// 【答辩定位：请假】
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

// 字段校验：classId/startAt/endAt 非空，type 非空白且 <=40 字，reason 非空白且 <=500 字。
public record CreateLeaveRequest(
        @NotNull(message = "classId is required") Long classId,
        @NotBlank(message = "type is required")
        @Size(max = 40, message = "type must be at most 40 characters") String type,
        @NotNull(message = "startAt is required") LocalDateTime startAt,
        @NotNull(message = "endAt is required") LocalDateTime endAt,
        @NotBlank(message = "reason is required")
        @Size(max = 500, message = "reason must be at most 500 characters") String reason) {
}
