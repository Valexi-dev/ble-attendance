package com.example.ble_attendance_backend.controller;

import com.example.ble_attendance_backend.auth.AuthSession;
import com.example.ble_attendance_backend.dto.AnalyticsDtos.StudentStatsResponse;
import com.example.ble_attendance_backend.dto.AnalyticsDtos.TeacherStatsResponse;
import com.example.ble_attendance_backend.dto.AttendanceHistoryResponse;
import com.example.ble_attendance_backend.dto.ClassroomResponse;
import com.example.ble_attendance_backend.dto.ClassroomSettingsRequest;
import com.example.ble_attendance_backend.dto.CreateClassroomRequest;
import com.example.ble_attendance_backend.dto.JoinClassroomRequest;
import com.example.ble_attendance_backend.dto.LeaveResponse;
import com.example.ble_attendance_backend.dto.MemberResponse;
import com.example.ble_attendance_backend.dto.RandomRollCallResponse;
import com.example.ble_attendance_backend.dto.UpdateClassroomRequest;
import com.example.ble_attendance_backend.service.AnalyticsService;
import com.example.ble_attendance_backend.service.ClassroomManagementService;
import com.example.ble_attendance_backend.service.ClassroomService;
import com.example.ble_attendance_backend.service.ExcelExportService;
import com.example.ble_attendance_backend.service.LeaveService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/classrooms")
public class ClassroomController {
    private final ClassroomService classroomService;
    private final ClassroomManagementService managementService;
    private final AnalyticsService analyticsService;
    private final ExcelExportService excelExportService;
    private final LeaveService leaveService;

    /** 兼容旧测试的构造。 */
    public ClassroomController(ClassroomService classroomService) {
        this(classroomService, null, null, null, null);
    }

    @Autowired
    public ClassroomController(ClassroomService classroomService, ClassroomManagementService managementService,
                               AnalyticsService analyticsService, ExcelExportService excelExportService,
                               LeaveService leaveService) {
        this.classroomService = classroomService;
        this.managementService = managementService;
        this.analyticsService = analyticsService;
        this.excelExportService = excelExportService;
        this.leaveService = leaveService;
    }

    @GetMapping("/{classroomId}")
    public ClassroomResponse getClassroom(@PathVariable Long classroomId) {
        return classroomService.getClassroom(classroomId);
    }

    @GetMapping("/code/{code}")
    public ClassroomResponse findByCode(@PathVariable String code) {
        return classroomService.findByCode(code);
    }

    @PostMapping
    public ResponseEntity<ClassroomResponse> create(@Valid @RequestBody CreateClassroomRequest request) {
        return ResponseEntity.status(201).body(classroomService.createClassroom(request.teacherId(), request));
    }

    @GetMapping("/teacher/{teacherId}")
    public List<ClassroomResponse> getTeacherClassrooms(@PathVariable Long teacherId) {
        return classroomService.getTeacherClassrooms(teacherId);
    }

    @GetMapping("/student/{studentId}")
    public List<ClassroomResponse> getStudentClassrooms(@PathVariable Long studentId) {
        return classroomService.getStudentClassrooms(studentId);
    }

    @PostMapping("/join")
    public ClassroomResponse join(@Valid @RequestBody JoinClassroomRequest request) {
        return classroomService.joinClassroom(request.studentId(), request.code());
    }

    @DeleteMapping("/{classroomId}/membership")
    public ResponseEntity<Void> leaveClassroom(@PathVariable Long classroomId, HttpSession session) {
        classroomService.leaveClassroom(classroomId, AuthSession.requireUserId(session));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{classroomId}")
    public ResponseEntity<Void> deleteClassroom(@PathVariable Long classroomId, HttpSession session) {
        classroomService.deleteClassroom(classroomId, AuthSession.requireUserId(session));
        return ResponseEntity.noContent().build();
    }

    // ===== 成员管理与班级设置（教师，会话鉴权） =====

    @GetMapping("/{classId}/members")
    public List<MemberResponse> getMembers(@PathVariable Long classId,
                                           @RequestParam(required = false) String search,
                                           HttpSession session) {
        return managementService.getMembers(classId, AuthSession.requireUserId(session), search);
    }

    @DeleteMapping("/{classId}/members/{studentId}")
    public ResponseEntity<Void> removeMember(@PathVariable Long classId, @PathVariable Long studentId,
                                             HttpSession session) {
        managementService.removeMember(classId, studentId, AuthSession.requireUserId(session));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{classId}/members/{studentId}/attendance")
    public List<AttendanceHistoryResponse> getMemberAttendance(@PathVariable Long classId,
                                                               @PathVariable Long studentId,
                                                               HttpSession session) {
        return managementService.getMemberAttendance(classId, studentId, AuthSession.requireUserId(session));
    }

    @PatchMapping("/{classId}")
    public ClassroomResponse renameClassroom(@PathVariable Long classId,
                                             @Valid @RequestBody UpdateClassroomRequest request,
                                             HttpSession session) {
        return managementService.renameClassroom(classId, AuthSession.requireUserId(session), request.name());
    }

    @PostMapping("/{classId}/reset-code")
    public ClassroomResponse resetCode(@PathVariable Long classId, HttpSession session) {
        return managementService.resetCode(classId, AuthSession.requireUserId(session));
    }

    @PatchMapping("/{classId}/settings")
    public ClassroomResponse updateSettings(@PathVariable Long classId,
                                            @Valid @RequestBody ClassroomSettingsRequest request,
                                            HttpSession session) {
        return managementService.updateJoinOpen(classId, AuthSession.requireUserId(session), request.joinOpen());
    }

    @PostMapping("/{classId}/random-student")
    public RandomRollCallResponse randomStudent(@PathVariable Long classId, HttpSession session) {
        return managementService.randomRollCall(classId, AuthSession.requireUserId(session));
    }

    // ===== 统计图表 =====

    @GetMapping("/{classId}/stats")
    public TeacherStatsResponse teacherStats(@PathVariable Long classId,
                                             @RequestParam(required = false) String from,
                                             @RequestParam(required = false) String to,
                                             HttpSession session) {
        return analyticsService.teacherStats(classId, AuthSession.requireUserId(session), from, to);
    }

    @GetMapping("/{classId}/attendance/me/stats")
    public StudentStatsResponse studentStats(@PathVariable Long classId,
                                             @RequestParam(required = false) String month,
                                             HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        return analyticsService.studentStats(classId, userId, userId, month);
    }

    @GetMapping("/{classId}/attendance/export")
    public ResponseEntity<byte[]> exportClassSummary(@PathVariable Long classId,
                                                     @RequestParam(required = false) String from,
                                                     @RequestParam(required = false) String to,
                                                     HttpSession session) {
        ExcelExportService.ExcelFile file = excelExportService.exportClassSummary(
                classId, AuthSession.requireUserId(session), from, to);
        return xlsxResponse(file);
    }

    @GetMapping("/{classId}/leaves")
    public List<LeaveResponse> classLeaves(@PathVariable Long classId,
                                           @RequestParam(required = false) String status,
                                           HttpSession session) {
        return leaveService.listForTeacher(AuthSession.requireUserId(session), classId, status);
    }

    static ResponseEntity<byte[]> xlsxResponse(ExcelExportService.ExcelFile file) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(file.filename(), StandardCharsets.UTF_8).build());
        headers.setContentLength(file.content().length);
        return ResponseEntity.ok().headers(headers).body(file.content());
    }
}
