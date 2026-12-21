// 文件作用：班级改名请求 DTO（name 非空白且最多 150 字）。
// 关联入口：ClassroomController PATCH api/classrooms/{classId}；ClassroomManagementService 改名。
// 【答辩定位：建班】（班级设置）
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// name 校验约束。
public record UpdateClassroomRequest(
        @NotBlank(message = "classroom name is required")
        @Size(max = 150, message = "classroom name must be at most 150 characters")
        String name) {
}
