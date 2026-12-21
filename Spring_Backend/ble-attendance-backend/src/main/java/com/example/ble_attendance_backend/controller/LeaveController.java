// 文件作用：请假接口控制器，前缀 /api/leaves：学生提交/查询我的/撤销请假，教师查询待审批列表并审批。
// 关联入口：Android 端 Repository.submitLeave / getMyLeaves / cancelLeave / getTeacherLeaves / reviewLeave；业务逻辑与权限校验在 LeaveService。
// 【答辩定位：请假】请假接口控制器。
package com.example.ble_attendance_backend.controller;

import com.example.ble_attendance_backend.auth.AuthSession;
import com.example.ble_attendance_backend.dto.CreateLeaveRequest;
import com.example.ble_attendance_backend.dto.LeaveResponse;
import com.example.ble_attendance_backend.dto.ReviewRequest;
import com.example.ble_attendance_backend.service.LeaveService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 控制器说明：身份取自 HttpSession；创建请假返回 201，撤销成功返回 204。
@RestController
@RequestMapping("/api/leaves")
public class LeaveController {
    private final LeaveService leaveService;

    public LeaveController(LeaveService leaveService) {
        this.leaveService = leaveService;
    }

// 【答辩定位：请假】学生提交请假：POST /api/leaves，body 为 CreateLeaveRequest。
    @PostMapping
    public ResponseEntity<LeaveResponse> submit(@Valid @RequestBody CreateLeaveRequest request, HttpSession session) {
        return ResponseEntity.status(201).body(leaveService.submit(AuthSession.requireUserId(session), request));
    }

// 学生查看我的请假：GET /api/leaves/mine，可按 classId 过滤。
    @GetMapping("/mine")
    public List<LeaveResponse> mine(@RequestParam(required = false) Long classId, HttpSession session) {
        return leaveService.listMine(AuthSession.requireUserId(session), classId);
    }

// 学生撤销待审批请假：DELETE /api/leaves/{leaveId}。
    @DeleteMapping("/{leaveId}")
    public ResponseEntity<Void> cancel(@PathVariable Long leaveId, HttpSession session) {
        leaveService.cancel(AuthSession.requireUserId(session), leaveId);
        return ResponseEntity.noContent().build();
    }

// 教师查看请假列表：GET /api/leaves/teacher，可按 classId 与 status 过滤（仅本人任教班级）。
    @GetMapping("/teacher")
    public List<LeaveResponse> teacherList(@RequestParam(required = false) Long classId,
                                           @RequestParam(required = false) String status,
                                           HttpSession session) {
        return leaveService.listForTeacher(AuthSession.requireUserId(session), classId, status);
    }

// 【答辩定位：请假】教师审批请假：POST /api/leaves/{leaveId}/review，body 中 approve 决定同意/驳回；同意时自动把覆盖场次的考勤记录置为 LEAVE。
    @PostMapping("/{leaveId}/review")
    public LeaveResponse review(@PathVariable Long leaveId, @Valid @RequestBody ReviewRequest request,
                                HttpSession session) {
        return leaveService.review(leaveId, AuthSession.requireUserId(session), request);
    }
}
