// 文件作用：教师创建班级请求 DTO（teacherId 必填，班级名非空且不超过 150 字）。
// 关联入口：ClassroomController POST api/classrooms；ClassroomService 校验教师角色并生成唯一邀请码。
// 【答辩定位：建班】
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 字段校验：teacherId 非空；name 非空白且最多 150 字符。
public record CreateClassroomRequest(
        @jakarta.validation.constraints.NotNull(message = "teacherId is required")
        Long teacherId,
        @NotBlank(message = "classroom name is required")
        @Size(max = 150, message = "classroom name must be at most 150 characters")
        String name) {
}