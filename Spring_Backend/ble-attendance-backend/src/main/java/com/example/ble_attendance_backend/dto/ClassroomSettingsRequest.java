// 文件作用：班级设置请求 DTO（当前仅 joinOpen：是否允许学生凭邀请码自由加入）。
// 关联入口：ClassroomController PATCH api/classrooms/{classId}/settings；ClassroomManagementService 更新。
// 【答辩定位：建班】（班级设置）
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotNull;

// joinOpen 必填，避免 null 误覆盖数据库布尔值。
public record ClassroomSettingsRequest(
        @NotNull(message = "joinOpen is required") Boolean joinOpen) {
}
