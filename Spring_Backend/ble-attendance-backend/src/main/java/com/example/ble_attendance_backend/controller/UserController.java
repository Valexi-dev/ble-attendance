package com.example.ble_attendance_backend.controller;

import com.example.ble_attendance_backend.auth.AuthSession;
import com.example.ble_attendance_backend.dto.ChangePasswordRequest;
import com.example.ble_attendance_backend.dto.ProfileResponse;
import com.example.ble_attendance_backend.dto.UpdateProfileRequest;
import com.example.ble_attendance_backend.service.UserService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 个人中心：资料、头像、真实姓名、学号/工号、专业/行政班级、班级数与修改密码（会话身份）。 */
@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    public ProfileResponse getProfile(HttpSession session) {
        return userService.getProfile(AuthSession.requireUserId(session));
    }

    @PutMapping("/me")
    public ProfileResponse updateProfile(@Valid @RequestBody UpdateProfileRequest request, HttpSession session) {
        return userService.updateProfile(AuthSession.requireUserId(session), request);
    }

    @PutMapping("/me/password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                               HttpSession session) {
        userService.changePassword(AuthSession.requireUserId(session), request);
        return ResponseEntity.noContent().build();
    }
}
