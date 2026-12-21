// 文件作用：考勤相关接口控制器，前缀 /api：发起/结束/查询签到场次、学生按班签到、教师查看考勤明细与手工更正、实时看板、动态二维码、场次 Excel 导出、学生历史。
// 关联入口：Android 端 Repository 的考勤/看板/二维码/导出方法；所有接口先 AuthSession.requireUserId 取会话身份，再校验请求体中的 userId 与登录身份一致，防越权。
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

// 控制器说明：AttendanceService 负责业务与鉴权，ExcelExportService 负责单场次 Excel 导出。
@RestController
@RequestMapping("/api")
public class AttendanceController {
    private final AttendanceService attendanceService;
    private final ExcelExportService excelExportService;

    public AttendanceController(AttendanceService attendanceService, ExcelExportService excelExportService) {
        this.attendanceService = attendanceService;
        this.excelExportService = excelExportService;
    }

// 【答辩定位：发起签到】POST /api/attendance/sessions：仅登录教师可发起；若请求带 teacherId 必须等于会话 userId，否则 403；用会话 userId 构造有效请求后创建场次（201）。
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

// GET /api/classes/{classId}/attendance/sessions：先 requireClassAccess 校验当前用户是该班教师或成员，再返回场次列表。
    @GetMapping("/classes/{classId}/attendance/sessions")
    public List<AttendanceSessionResponse> getClassroomSessions(@PathVariable Long classId, HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        attendanceService.requireClassAccess(classId, userId);
        return attendanceService.getClassroomSessions(classId);
    }

// 【答辩定位：学生签到】POST /api/classes/{classId}/attendance/check-in：只允许为自己签到（studentId 与会话不一致返回 403）；场次由 AttendanceService 在事务内选定，按模式校验口令/二维码并写入考勤。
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

// 【答辩定位：发起签到】【答辩定位：实时看板】POST /api/attendance/sessions/{sessionId}/stop：仅本班任课教师可结束签到，返回更新后的场次（实时看板随即显示已结束）。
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

// 【答辩定位：实时看板】【答辩定位：统计】GET /api/attendance/sessions/{sessionId}/records：仅任课教师可看全班考勤明细（学生走 /classes/{classId}/attendance/student/{studentId}）。
    /** 全班考勤明细仅任课教师可看；学生本人只能走 /classes/{classId}/attendance/student/{studentId}。 */
    @GetMapping("/attendance/sessions/{sessionId}/records")
    public List<AttendanceRecordResponse> getRecords(@PathVariable Long sessionId, HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        attendanceService.requireSessionOwner(sessionId, userId);
        return attendanceService.getRecords(sessionId);
    }

// 教师手工更正：PUT /api/attendance/sessions/{sessionId}/students/{studentId}，鉴权与更正在 service 同一事务内完成。
    /** 教师手工更正：鉴权与更正在 service 同一事务内完成，open-in-view=false 下安全。 */
    @PutMapping("/attendance/sessions/{sessionId}/students/{studentId}")
    public AttendanceRecordResponse updateRecord(@PathVariable Long sessionId, @PathVariable Long studentId,
                                                  @Valid @RequestBody UpdateAttendanceRequest request,
                                                  HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        return attendanceService.updateRecord(sessionId, studentId, request, userId);
    }

// 兼容旧签到接口：POST .../students/{studentId}/mark，仅学生本人可为自己的记录核验签到（当前前端主流程使用 check-in）。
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

// 学生考勤历史：GET /api/classes/{classId}/attendance/student/{studentId}；requireSelfOrClassTeacher 允许学生本人或该班任课教师查看。
    @GetMapping("/classes/{classId}/attendance/student/{studentId}")
    public List<AttendanceHistoryResponse> getStudentHistory(@PathVariable Long classId,
                                                             @PathVariable Long studentId,
                                                             HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        attendanceService.requireSelfOrClassTeacher(classId, studentId, userId);
        return attendanceService.getStudentHistory(classId, studentId);
    }

// 【答辩定位：实时看板】教师端场次详情（含数字口令）、实时看板数据、动态二维码信息：均由 AttendanceService 校验任课教师身份。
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

// 【答辩定位：Excel保存】【答辩定位：Excel分享】GET /api/attendance/sessions/{sessionId}/export：导出单场次考勤 Excel（服务端只返回 xlsx 字节，保存到手机或分享由手机端按钮决定），复用 ClassroomController.xlsxResponse 设置响应头。
    @GetMapping("/attendance/sessions/{sessionId}/export")
    public ResponseEntity<byte[]> exportSession(@PathVariable Long sessionId, HttpSession session) {
        ExcelExportService.ExcelFile file = excelExportService.exportSession(
                sessionId, AuthSession.requireUserId(session));
        return ClassroomController.xlsxResponse(file);
    }
}
