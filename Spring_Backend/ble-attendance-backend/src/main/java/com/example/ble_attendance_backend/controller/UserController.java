// 文件作用：个人中心接口控制器，前缀 /api/users：查询/修改当前登录用户资料、修改密码。
// 关联入口：Android 端 Repository.getProfile / updateProfile / changePassword；身份一律取自 HttpSession（AuthSession.requireUserId），不接受路径/请求体伪造用户 id。
// 【答辩定位：个人资料】当前登录用户的资料查询/修改与改密接口。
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

// 接口说明：全部使用会话身份；修改密码成功返回 204 No Content（前端用 Response<Unit> 判断状态码）。
/** 个人中心：资料、头像、真实姓名、学号/工号、专业/行政班级、班级数与修改密码（会话身份）。 */
@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

// 【答辩定位：个人资料】GET /api/users/me：返回当前用户资料与班级数（教师为创建数，学生为加入数）。
    @GetMapping("/me")
    public ProfileResponse getProfile(HttpSession session) {
        return userService.getProfile(AuthSession.requireUserId(session));
    }

// PUT /api/users/me：更新昵称/头像/学号/专业/行政班，null 字段保持原值，返回更新后的 ProfileResponse。
    @PutMapping("/me")
    public ProfileResponse updateProfile(@Valid @RequestBody UpdateProfileRequest request, HttpSession session) {
        return userService.updateProfile(AuthSession.requireUserId(session), request);
    }

// PUT /api/users/me/password：校验旧密码后更新为新密码；旧密码错误抛 BadRequestException（400）。
    @PutMapping("/me/password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                               HttpSession session) {
        userService.changePassword(AuthSession.requireUserId(session), request);
        return ResponseEntity.noContent().build();
    }
}
