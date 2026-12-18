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

@RestController
@RequestMapping("/api/leaves")
public class LeaveController {
    private final LeaveService leaveService;

    public LeaveController(LeaveService leaveService) {
        this.leaveService = leaveService;
    }

    @PostMapping
    public ResponseEntity<LeaveResponse> submit(@Valid @RequestBody CreateLeaveRequest request, HttpSession session) {
        return ResponseEntity.status(201).body(leaveService.submit(AuthSession.requireUserId(session), request));
    }

    @GetMapping("/mine")
    public List<LeaveResponse> mine(@RequestParam(required = false) Long classId, HttpSession session) {
        return leaveService.listMine(AuthSession.requireUserId(session), classId);
    }

    @DeleteMapping("/{leaveId}")
    public ResponseEntity<Void> cancel(@PathVariable Long leaveId, HttpSession session) {
        leaveService.cancel(AuthSession.requireUserId(session), leaveId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/teacher")
    public List<LeaveResponse> teacherList(@RequestParam(required = false) Long classId,
                                           @RequestParam(required = false) String status,
                                           HttpSession session) {
        return leaveService.listForTeacher(AuthSession.requireUserId(session), classId, status);
    }

    @PostMapping("/{leaveId}/review")
    public LeaveResponse review(@PathVariable Long leaveId, @Valid @RequestBody ReviewRequest request,
                                HttpSession session) {
        return leaveService.review(leaveId, AuthSession.requireUserId(session), request);
    }
}
