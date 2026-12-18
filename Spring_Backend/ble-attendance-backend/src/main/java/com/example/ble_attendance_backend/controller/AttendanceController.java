package com.example.ble_attendance_backend.controller;

import com.example.ble_attendance_backend.auth.AuthSession;
import com.example.ble_attendance_backend.dto.AttendanceHistoryResponse;
import com.example.ble_attendance_backend.dto.AttendanceRecordResponse;
import com.example.ble_attendance_backend.dto.AttendanceSessionRequest;
import com.example.ble_attendance_backend.dto.AttendanceSessionResponse;
import com.example.ble_attendance_backend.dto.CheckInRequest;
import com.example.ble_attendance_backend.dto.CheckInResponse;
import com.example.ble_attendance_backend.dto.LiveSessionResponse;
import com.example.ble_attendance_backend.dto.MarkAttendanceRequest;
import com.example.ble_attendance_backend.dto.QrResponse;
import com.example.ble_attendance_backend.dto.StopSessionRequest;
import com.example.ble_attendance_backend.dto.TeacherSessionResponse;
import com.example.ble_attendance_backend.dto.UpdateAttendanceRequest;
import com.example.ble_attendance_backend.exception.ForbiddenException;
import com.example.ble_attendance_backend.service.AttendanceService;
import com.example.ble_attendance_backend.service.ExcelExportService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class AttendanceController {
    private final AttendanceService attendanceService;
    private final ExcelExportService excelExportService;

    public AttendanceController(AttendanceService attendanceService, ExcelExportService excelExportService) {
        this.attendanceService = attendanceService;
        this.excelExportService = excelExportService;
    }

    @PostMapping("/attendance/sessions")
    public ResponseEntity<AttendanceSessionResponse> createSession(@Valid @RequestBody AttendanceSessionRequest request,
                                                                   HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        if (request.teacherId() != null && !request.teacherId().equals(userId)) {
            throw new ForbiddenException("Only the logged-in teacher can start attendance");
        }
        AttendanceSessionRequest effective = new AttendanceSessionRequest(request.classId(), request.date(),
                request.startTime(), request.endTime(), userId, request.checkInMode(), request.checkInCode(),
                request.allowEarlyMinutes(), request.lateThresholdMinutes(), request.allowMakeup());
        return ResponseEntity.status(201).body(attendanceService.createSession(effective));
    }

    @GetMapping("/classes/{classId}/attendance/sessions")
    public List<AttendanceSessionResponse> getClassroomSessions(@PathVariable Long classId, HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        attendanceService.requireClassAccess(classId, userId);
        return attendanceService.getClassroomSessions(classId);
    }

    /** 学生按班级签到：场次由服务端在事务内决定，身份取自登录会话。 */
    @PostMapping("/classes/{classId}/attendance/check-in")
    public CheckInResponse checkIn(@PathVariable Long classId, @Valid @RequestBody CheckInRequest request,
                                   HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        if (request.studentId() != null && !request.studentId().equals(userId)) {
            throw new ForbiddenException("Students can only check in for themselves");
        }
        return attendanceService.checkIn(classId, userId, request.code(), request.qrToken());
    }

    /** 教师结束签到：仅本班任课教师可操作。 */
    @PostMapping("/attendance/sessions/{sessionId}/stop")
    public AttendanceSessionResponse stopSession(@PathVariable Long sessionId,
                                                 @Valid @RequestBody StopSessionRequest request,
                                                 HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        if (request.teacherId() != null && !request.teacherId().equals(userId)) {
            throw new ForbiddenException("Only the logged-in teacher can end attendance");
        }
        return attendanceService.stopSession(sessionId, userId);
    }

    /** 全班考勤明细仅任课教师可看；学生本人只能走 /classes/{classId}/attendance/student/{studentId}。 */
    @GetMapping("/attendance/sessions/{sessionId}/records")
    public List<AttendanceRecordResponse> getRecords(@PathVariable Long sessionId, HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        attendanceService.requireSessionOwner(sessionId, userId);
        return attendanceService.getRecords(sessionId);
    }

    /** 教师手工更正：鉴权与更正在 service 同一事务内完成，open-in-view=false 下安全。 */
    @PutMapping("/attendance/sessions/{sessionId}/students/{studentId}")
    public AttendanceRecordResponse updateRecord(@PathVariable Long sessionId, @PathVariable Long studentId,
                                                  @Valid @RequestBody UpdateAttendanceRequest request,
                                                  HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        return attendanceService.updateRecord(sessionId, studentId, request, userId);
    }

    @PostMapping("/attendance/sessions/{sessionId}/students/{studentId}/mark")
    public AttendanceRecordResponse markPresent(@PathVariable Long sessionId, @PathVariable Long studentId,
                                                 @Valid @RequestBody MarkAttendanceRequest request,
                                                 HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        if (!userId.equals(studentId)) {
            throw new ForbiddenException("Students can only mark attendance for themselves");
        }
        return attendanceService.markPresent(sessionId, studentId, request);
    }

    @GetMapping("/classes/{classId}/attendance/student/{studentId}")
    public List<AttendanceHistoryResponse> getStudentHistory(@PathVariable Long classId,
                                                             @PathVariable Long studentId,
                                                             HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        attendanceService.requireSelfOrClassTeacher(classId, studentId, userId);
        return attendanceService.getStudentHistory(classId, studentId);
    }

    @GetMapping("/attendance/sessions/{sessionId}/teacher")
    public TeacherSessionResponse getTeacherSession(@PathVariable Long sessionId, HttpSession session) {
        return attendanceService.getTeacherSession(sessionId, AuthSession.requireUserId(session));
    }

    @GetMapping("/attendance/sessions/{sessionId}/live")
    public LiveSessionResponse live(@PathVariable Long sessionId, HttpSession session) {
        return attendanceService.getLiveSession(sessionId, AuthSession.requireUserId(session));
    }

    @GetMapping("/attendance/sessions/{sessionId}/qr")
    public QrResponse qr(@PathVariable Long sessionId, HttpSession session) {
        return attendanceService.issueQr(sessionId, AuthSession.requireUserId(session));
    }

    @GetMapping("/attendance/sessions/{sessionId}/export")
    public ResponseEntity<byte[]> exportSession(@PathVariable Long sessionId, HttpSession session) {
        ExcelExportService.ExcelFile file = excelExportService.exportSession(
                sessionId, AuthSession.requireUserId(session));
        return ClassroomController.xlsxResponse(file);
    }
}
