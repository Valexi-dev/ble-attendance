// 文件作用：补签申诉接口控制器，前缀 /api/appeals：学生提交/查询我的申诉，教师查询待审批列表并审批。
// 关联入口：Android 端 Repository.submitAppeal / getMyAppeals / getTeacherAppeals / reviewAppeal；业务逻辑与权限校验在 AppealService。
// 【答辩定位：补签】补签申诉接口控制器。
package com.example.ble_attendance_backend.controller;

import com.example.ble_attendance_backend.auth.AuthSession;
import com.example.ble_attendance_backend.dto.AppealResponse;
import com.example.ble_attendance_backend.dto.CreateAppealRequest;
import com.example.ble_attendance_backend.dto.ReviewRequest;
import com.example.ble_attendance_backend.service.AppealService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 控制器说明：身份取自 HttpSession；提交申诉返回 201。
@RestController
@RequestMapping("/api/appeals")
public class AppealController {
    private final AppealService appealService;

    public AppealController(AppealService appealService) {
        this.appealService = appealService;
    }

// 【答辩定位：补签】学生提交补签申诉：POST /api/appeals，body 为 sessionId + reason。
    @PostMapping
    public ResponseEntity<AppealResponse> submit(@Valid @RequestBody CreateAppealRequest request,
                                                 HttpSession session) {
        return ResponseEntity.status(201).body(appealService.submit(AuthSession.requireUserId(session), request));
    }

// 学生查看我的申诉：GET /api/appeals/mine（前端再按 classId 过滤当前班级）。
    @GetMapping("/mine")
    public List<AppealResponse> mine(HttpSession session) {
        return appealService.listMine(AuthSession.requireUserId(session));
    }

// 教师查看申诉列表：GET /api/appeals/teacher，可按 classId 与 status 过滤（仅本人任教班级）。
    @GetMapping("/teacher")
    public List<AppealResponse> teacherList(@RequestParam(required = false) Long classId,
                                            @RequestParam(required = false) String status,
                                            HttpSession session) {
        return appealService.listForTeacher(AuthSession.requireUserId(session), classId, status);
    }

// 【答辩定位：补签】教师审批申诉：POST /api/appeals/{appealId}/review；同意时按 targetStatus 更正考勤记录并写入 correctedStatus。
    @PostMapping("/{appealId}/review")
    public AppealResponse review(@PathVariable Long appealId, @Valid @RequestBody ReviewRequest request,
                                 HttpSession session) {
        return appealService.review(appealId, AuthSession.requireUserId(session), request);
    }
}
