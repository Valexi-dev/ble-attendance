package com.example.ble_attendance_backend.service;

import com.example.ble_attendance_backend.dto.ClassroomResponse;
import com.example.ble_attendance_backend.dto.CreateClassroomRequest;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.BadRequestException;
import com.example.ble_attendance_backend.exception.ConflictException;
import com.example.ble_attendance_backend.exception.ForbiddenException;
import com.example.ble_attendance_backend.exception.ResourceNotFoundException;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClassroomService {
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final SecureRandom random = new SecureRandom();
    private final ClassroomRepository classroomRepository;
    private final ClassroomMembershipRepository membershipRepository;
    private final AttendanceRecordRepository recordRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final UserService userService;

    public ClassroomService(ClassroomRepository classroomRepository,
                            ClassroomMembershipRepository membershipRepository,
                            AttendanceRecordRepository recordRepository,
                            AttendanceSessionRepository sessionRepository,
                            UserService userService) {
        this.classroomRepository = classroomRepository;
        this.membershipRepository = membershipRepository;
        this.recordRepository = recordRepository;
        this.sessionRepository = sessionRepository;
        this.userService = userService;
    }

    @Transactional
    public ClassroomResponse createClassroom(Long teacherId, CreateClassroomRequest request) {
        User teacher = userService.requireUser(teacherId);
        requireRole(teacher, Role.TEACHER);
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                Classroom classroom = classroomRepository.saveAndFlush(
                        new Classroom(request.name().trim(), generateCode(), teacher));
                return ClassroomResponse.from(classroom, membershipRepository);
            } catch (DataIntegrityViolationException exception) {
                if (attempt == 4) {
                    throw new ConflictException("Could not generate a unique classroom code");
                }
            }
        }
        throw new ConflictException("Could not generate a classroom code");
    }

    @Transactional(readOnly = true)
    public List<ClassroomResponse> getTeacherClassrooms(Long teacherId) {
        User teacher = userService.requireUser(teacherId);
        requireRole(teacher, Role.TEACHER);
        return classroomRepository.findByTeacherIdOrderByCreatedAtDesc(teacherId).stream()
                .map(classroom -> ClassroomResponse.from(classroom, membershipRepository))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ClassroomResponse getClassroom(Long classroomId) {
        return ClassroomResponse.from(requireClassroom(classroomId), membershipRepository);
    }

    @Transactional(readOnly = true)
    public ClassroomResponse findByCode(String code) {
        String normalizedCode = normalizeCode(code);
        return classroomRepository.findByCodeIgnoreCase(normalizedCode)
                .map(classroom -> ClassroomResponse.from(classroom, membershipRepository))
                .orElseThrow(() -> new ResourceNotFoundException("No classroom found for code: " + normalizedCode));
    }

    @Transactional
    public ClassroomResponse joinClassroom(Long studentId, String code) {
        User student = userService.requireUser(studentId);
        requireRole(student, Role.STUDENT);
        Classroom classroom = classroomRepository.findByCodeIgnoreCase(normalizeCode(code))
                .orElseThrow(() -> new ResourceNotFoundException("No classroom found for that code"));
        if (membershipRepository.existsByClassroomIdAndStudentId(classroom.getId(), studentId)) {
            throw new ConflictException("Student is already a member of this classroom");
        }
        membershipRepository.save(new ClassroomMembership(classroom, student));
        return ClassroomResponse.from(classroom, membershipRepository);
    }

    @Transactional(readOnly = true)
    public List<ClassroomResponse> getStudentClassrooms(Long studentId) {
        User student = userService.requireUser(studentId);
        requireRole(student, Role.STUDENT);
        return membershipRepository.findByStudentIdOrderByJoinedAtDesc(studentId).stream()
                .map(ClassroomMembership::getClassroom)
                .map(classroom -> ClassroomResponse.from(classroom, membershipRepository))
                .collect(Collectors.toList());
    }

    /**
     * 学生退出自己加入的班级：只删除本人在该班的成员关系，保留历史考勤记录。
     *
     * <p>退出后签到与个人历史查询会因“不是成员”被拒绝；使用仍然有效的班级码重新加入后，
     * 历史记录按 classId + studentId 仍可查询，其他人和其他班级不受影响。</p>
     */
    @Transactional
    public void leaveClassroom(Long classroomId, Long studentId) {
        requireClassroom(classroomId);
        User student = userService.requireUser(studentId);
        if (student.getRole() != Role.STUDENT) {
            throw new ForbiddenException("Only students can leave a classroom");
        }
        // 用带 classroomId + studentId 条件的删除代替“先查后删”，避免并发重复退班删到 0 行抛异常；
        // 删除条数为 0 说明已不是成员（或已被另一请求移除），统一映射 404。
        int deleted = membershipRepository.deleteByClassroomIdAndStudentId(classroomId, studentId);
        if (deleted == 0) {
            throw new ResourceNotFoundException("You are not a member of this classroom");
        }
    }

    /**
     * 教师删除自己名下的班级：事务内先清理考勤记录，再删场次、成员关系，最后删班级。
     *
     * <p>AttendanceRecord 依赖 session_id 外键，必须最先删除；不删除任何用户账号，
     * 也不影响该教师的其它班级。班级码随班级行一起删除后自然失效。</p>
     */
    @Transactional
    public void deleteClassroom(Long classroomId, Long teacherId) {
        Classroom classroom = classroomRepository.findByIdForUpdate(classroomId)
                .orElseThrow(() -> new ResourceNotFoundException("Classroom not found: " + classroomId));
        User teacher = userService.requireUser(teacherId);
        if (teacher.getRole() != Role.TEACHER) {
            throw new ForbiddenException("Only teachers can delete a classroom");
        }
        if (!classroom.getTeacher().getId().equals(teacherId)) {
            throw new ForbiddenException("Only the classroom owner can delete this classroom");
        }
        recordRepository.deleteByClassroomId(classroomId);
        sessionRepository.deleteByClassroomId(classroomId);
        membershipRepository.deleteByClassroomId(classroomId);
        classroomRepository.deleteClassroomById(classroomId);
    }

    private Classroom requireClassroom(Long classroomId) {
        return classroomRepository.findById(classroomId)
                .orElseThrow(() -> new ResourceNotFoundException("Classroom not found: " + classroomId));
    }

    private void requireRole(User user, Role role) {
        if (user.getRole() != role) {
            throw new BadRequestException("User must have role " + role);
        }
    }

    private String normalizeCode(String code) {
        String normalized = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z0-9]{6}")) {
            throw new BadRequestException("Classroom code must be 6 letters or digits");
        }
        return normalized;
    }

    private String generateCode() {
        StringBuilder code = new StringBuilder(6);
        for (int index = 0; index < 6; index++) {
            code.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }
}