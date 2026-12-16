package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "email is required")
        @Email(message = "email must be valid")
        String email,
        @NotBlank(message = "password is required")
        String password) {
    /** 与注册一致：邮箱两端空格在登录校验前去掉，密码保持原样。 */
    public LoginRequest {
        email = email == null ? null : email.trim();
    }
}
