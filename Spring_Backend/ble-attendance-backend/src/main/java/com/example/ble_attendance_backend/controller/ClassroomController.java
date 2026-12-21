// 文件作用：班级相关接口控制器，前缀 /api/classrooms：班级查询/建班/学生班级列表/入班/退班/删班，以及成员管理、班级设置、随机点名、统计、导出、请假列表。
// 关联入口：Android 端 Repository 与 Network.kt 的班级/成员/统计/导出/请假接口；破坏性操作（退班/删班/管理/统计/导出）均以 HttpSession 身份鉴权。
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

// 控制器说明：构造函数注入 ClassroomService（基础班级操作）、ClassroomManagementService（教师管理）、AnalyticsService（统计）、ExcelExportService（导出）、LeaveService（教师请假列表）。
@RestController
@RequestMapping("/api/classrooms")
public class ClassroomController {
    private final ClassroomService classroomService;
    private final ClassroomManagementService managementService;
    private final AnalyticsService analyticsService;
    private final ExcelExportService excelExportService;
    private final LeaveService leaveService;

// 兼容旧测试的构造：仅注入 ClassroomService，其余依赖为 null（旧测试只调用基础班级接口）。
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

// 基础班级接口：按 id 查询、按邀请码查询（入班前预览）、创建班级（201）、按教师/学生查询班级列表、学生入班。
    @GetMapping("/{classroomId}")
    public ClassroomResponse getClassroom(@PathVariable Long classroomId) {
        return classroomService.getClassroom(classroomId);
    }

    @GetMapping("/code/{code}")
    public ClassroomResponse findByCode(@PathVariable String code) {
        return classroomService.findByCode(code);
    }

// 【答辩定位：建班】POST /api/classrooms：教师创建班级（service 校验 teacherId 角色并生成唯一邀请码）。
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

// 【答辩定位：入班】POST /api/classrooms/join：学生凭 6 位邀请码加入班级（校验角色、joinOpen 与重复入班）。
    @PostMapping("/join")
    public ClassroomResponse join(@Valid @RequestBody JoinClassroomRequest request) {
        return classroomService.joinClassroom(request.studentId(), request.code());
    }

// 学生退班 / 教师删除班级：DELETE 对应关系或班级本身，身份取自会话，成功返回 204。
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

// 【答辩定位：班级成员】GET /{classId}/members：按关键词搜索成员列表（仅任课教师）。
    @GetMapping("/{classId}/members")
    public List<MemberResponse> getMembers(@PathVariable Long classId,
                                           @RequestParam(required = false) String search,
                                           HttpSession session) {
        return managementService.getMembers(classId, AuthSession.requireUserId(session), search);
    }

// 【答辩定位：班级成员】DELETE /{classId}/members/{studentId}：将指定学生移出班级。
    @DeleteMapping("/{classId}/members/{studentId}")
    public ResponseEntity<Void> removeMember(@PathVariable Long classId, @PathVariable Long studentId,
                                             HttpSession session) {
        managementService.removeMember(classId, studentId, AuthSession.requireUserId(session));
        return ResponseEntity.noContent().build();
    }

// 【答辩定位：班级成员】GET /{classId}/members/{studentId}/attendance：查看该成员在本班的考勤历史。
    @GetMapping("/{classId}/members/{studentId}/attendance")
    public List<AttendanceHistoryResponse> getMemberAttendance(@PathVariable Long classId,
                                                               @PathVariable Long studentId,
                                                               HttpSession session) {
        return managementService.getMemberAttendance(classId, studentId, AuthSession.requireUserId(session));
    }

// 【答辩定位：建班】PATCH /{classId} 改名、POST /{classId}/reset-code 重置邀请码、PATCH /{classId}/settings 修改 joinOpen。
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

// 【答辩定位：随机点名】POST /{classId}/random-student：从班级成员中随机抽取一名学生。
    @PostMapping("/{classId}/random-student")
    public RandomRollCallResponse randomStudent(@PathVariable Long classId, HttpSession session) {
        return managementService.randomRollCall(classId, AuthSession.requireUserId(session));
    }

    // ===== 统计图表 =====

// 【答辩定位：统计】GET /{classId}/stats：教师查看班级考勤统计。
    @GetMapping("/{classId}/stats")
    public TeacherStatsResponse teacherStats(@PathVariable Long classId,
                                             @RequestParam(required = false) String from,
                                             @RequestParam(required = false) String to,
                                             HttpSession session) {
        return analyticsService.teacherStats(classId, AuthSession.requireUserId(session), from, to);
    }

// 【答辩定位：统计】GET /{classId}/attendance/me/stats：学生查看本人在该班的统计与月历（身份取会话，classId 与 studentId 均为当前用户）。
    @GetMapping("/{classId}/attendance/me/stats")
    public StudentStatsResponse studentStats(@PathVariable Long classId,
                                             @RequestParam(required = false) String month,
                                             HttpSession session) {
        Long userId = AuthSession.requireUserId(session);
        return analyticsService.studentStats(classId, userId, userId, month);
    }

// 【答辩定位：Excel保存】【答辩定位：Excel分享】GET /{classId}/attendance/export：导出班级考勤汇总 xlsx 字节流（Content-Disposition attachment，UTF-8 文件名）；服务端只提供同一份字节，保存到手机或分享由手机端按钮决定。
    @GetMapping("/{classId}/attendance/export")
    public ResponseEntity<byte[]> exportClassSummary(@PathVariable Long classId,
                                                     @RequestParam(required = false) String from,
                                                     @RequestParam(required = false) String to,
                                                     HttpSession session) {
        ExcelExportService.ExcelFile file = excelExportService.exportClassSummary(
                classId, AuthSession.requireUserId(session), from, to);
        return xlsxResponse(file);
    }

// 【答辩定位：请假】GET /{classId}/leaves：教师查看某班级请假单（可按 status 过滤）。
    @GetMapping("/{classId}/leaves")
    public List<LeaveResponse> classLeaves(@PathVariable Long classId,
                                           @RequestParam(required = false) String status,
                                           HttpSession session) {
        return leaveService.listForTeacher(AuthSession.requireUserId(session), classId, status);
    }

// xlsxResponse：构造 Excel 下载响应头（xlsx MIME、附件文件名、Content-Length）；AttendanceController 的场次导出复用此方法。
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
