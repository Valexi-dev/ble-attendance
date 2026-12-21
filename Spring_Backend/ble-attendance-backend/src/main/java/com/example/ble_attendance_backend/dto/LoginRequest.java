// 文件作用：登录请求 DTO（邮箱 + 密码，邮箱格式校验）。
// 关联入口：AuthController POST api/auth/login；UserService.login 校验邮箱与密码（LoginRequest 只有 email/password），AuthController 校验通过后写入 HttpSession；入口角色比对由手机端 LoginScreen 完成。
// 【答辩定位：登录】
package com.example.ble_attendance_backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

// 字段校验：email 非空且格式合法，password 非空；紧凑构造器先去邮箱两端空格。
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
