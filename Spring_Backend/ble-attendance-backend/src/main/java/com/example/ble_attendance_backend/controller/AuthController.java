// 文件作用：认证接口控制器，前缀 /api/auth：登录（写入 HttpSession 身份）与注册。
// 关联入口：Android 端 Repository.login / register -> Network.kt ApiService；业务逻辑委托 UserService（Spring Service Bean，区别于 Android 的 XlsxExportService 组件）。
package com.example.ble_attendance_backend.controller;

import com.example.ble_attendance_backend.auth.AuthSession;
import com.example.ble_attendance_backend.dto.ApiError;
import com.example.ble_attendance_backend.dto.LoginRequest;
import com.example.ble_attendance_backend.dto.LoginResponse;
import com.example.ble_attendance_backend.dto.RegisterRequest;
import com.example.ble_attendance_backend.dto.UserResponse;
import com.example.ble_attendance_backend.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 控制器说明：@RestController 返回 JSON；登录成功把 userId 写入 session 属性 AUTH_USER_ID，后续接口用 AuthSession.requireUserId 识别当前用户。
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserService userService;

    public AuthController(UserService userService) {
        this.userService = userService;
    }

    /**
     * 登录成功时把账号 ID 绑定到 HttpSession，供退班/删除班级等接口校验身份；
     * 响应体保持原有结构，客户端无需解析额外字段。
     */
// 【答辩定位：登录】POST /api/auth/login：接收 email/password 交给 UserService.login 校验凭据并返回数据库中的真实角色；先 invalidate 旧会话再写入新 userId，返回 LoginResponse（含角色、昵称、头像、学号等）；手机端 LoginScreen 再比对入口角色。
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request,
                                               HttpServletRequest servletRequest) {
        LoginResponse response = userService.login(request);
        // 换账号登录时丢弃旧会话，避免上一个账号的身份被继续复用
        HttpSession existingSession = servletRequest.getSession(false);
        if (existingSession != null) {
            existingSession.invalidate();
        }
        servletRequest.getSession(true).setAttribute(AuthSession.USER_ID, response.userId());
        return ResponseEntity.ok(response);
    }

// 【答辩定位：注册】POST /api/auth/register：校验请求体并调用 UserService.register 创建账号，返回 201 + UserResponse（不自动登录、不返回密码）。
    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(201).body(userService.register(request));
    }

    /** 只作用于认证接口：请求体不可解析（含非法角色取值）按 400 返回，不再落到全局 500。 */
// 仅本控制器生效的异常处理：请求体 JSON 不可解析或角色取值非法（RegisterRequest.StrictRoleDeserializer 抛错）时返回 400 ApiError，而不是落入全局 500。
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableBody(HttpMessageNotReadableException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiError.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "Request body is malformed or contains unsupported values"));
    }
}
