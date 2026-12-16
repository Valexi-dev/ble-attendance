package com.example.ble_attendance_backend.controller;

import com.example.ble_attendance_backend.auth.AuthSession;
import com.example.ble_attendance_backend.dto.ClassroomResponse;
import com.example.ble_attendance_backend.dto.CreateClassroomRequest;
import com.example.ble_attendance_backend.dto.JoinClassroomRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import com.example.ble_attendance_backend.service.ClassroomService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/classrooms")
public class ClassroomController {
    private final ClassroomService classroomService;

    public ClassroomController(ClassroomService classroomService) {
        this.classroomService = classroomService;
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

    /**
     * 学生退出自己加入的班级。身份取自登录会话，不使用请求参数中的用户 ID。
     * 只删除成员关系，历史考勤保留。
     */
    @DeleteMapping("/{classroomId}/membership")
    public ResponseEntity<Void> leaveClassroom(@PathVariable Long classroomId, HttpSession session) {
        classroomService.leaveClassroom(classroomId, AuthSession.requireUserId(session));
        return ResponseEntity.noContent().build();
    }

    /**
     * 教师删除自己名下的班级。身份取自登录会话，并校验班级归属；
     * 该班成员关系、签到场次与考勤记录在同一事务内清理。
     */
    @DeleteMapping("/{classroomId}")
    public ResponseEntity<Void> deleteClassroom(@PathVariable Long classroomId, HttpSession session) {
        classroomService.deleteClassroom(classroomId, AuthSession.requireUserId(session));
        return ResponseEntity.noContent().build();
    }
}