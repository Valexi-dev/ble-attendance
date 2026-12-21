// 文件作用：学生加入班级请求 DTO（studentId 必填，邀请码必须是 6 位字母或数字）。
// 关联入口：ClassroomController POST api/classrooms/join；ClassroomService 校验邀请码、是否允许加入与是否重复入班。
// 【答辩定位：入班】
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

// 字段校验：code 正则 [A-Za-z0-9]{6}，不区分大小写由服务层按大写匹配。
public record JoinClassroomRequest(
        @jakarta.validation.constraints.NotNull(message = "studentId is required")
        Long studentId,
        @NotBlank(message = "classroom code is required")
        @Pattern(regexp = "[A-Za-z0-9]{6}", message = "classroom code must be 6 letters or digits")
        String code) {
}