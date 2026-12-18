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

@RestController
@RequestMapping("/api/appeals")
public class AppealController {
    private final AppealService appealService;

    public AppealController(AppealService appealService) {
        this.appealService = appealService;
    }

    @PostMapping
    public ResponseEntity<AppealResponse> submit(@Valid @RequestBody CreateAppealRequest request,
                                                 HttpSession session) {
        return ResponseEntity.status(201).body(appealService.submit(AuthSession.requireUserId(session), request));
    }

    @GetMapping("/mine")
    public List<AppealResponse> mine(HttpSession session) {
        return appealService.listMine(AuthSession.requireUserId(session));
    }

    @GetMapping("/teacher")
    public List<AppealResponse> teacherList(@RequestParam(required = false) Long classId,
                                            @RequestParam(required = false) String status,
                                            HttpSession session) {
        return appealService.listForTeacher(AuthSession.requireUserId(session), classId, status);
    }

    @PostMapping("/{appealId}/review")
    public AppealResponse review(@PathVariable Long appealId, @Valid @RequestBody ReviewRequest request,
                                 HttpSession session) {
        return appealService.review(appealId, AuthSession.requireUserId(session), request);
    }
}
