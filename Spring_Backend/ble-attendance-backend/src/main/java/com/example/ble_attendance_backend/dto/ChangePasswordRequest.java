// 文件作用：修改密码请求 DTO：旧密码必填，新密码必填且长度 8~120。
// 关联入口：UserController PUT api/users/me/password；UserService 校验旧密码并更新。
// 【答辩定位：个人资料】（修改密码）
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 字段校验注解由 Spring Validation 在进入业务前执行，失败由 RestExceptionHandler 转为 400。
public record ChangePasswordRequest(
        @NotBlank(message = "oldPassword is required") String oldPassword,
        @NotBlank(message = "newPassword is required")
        @Size(min = 8, max = 120, message = "newPassword must be between 8 and 120 characters")
        String newPassword) {
}
