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
import com.example.ble_attendance_backend.repository.LeaveRequestRepository;
import com.example.ble_attendance_backend.repository.MakeupAppealRepository;
import com.example.ble_attendance_backend.repository.QrTokenRepository;
import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final LeaveRequestRepository leaveRequestRepository;
    private final MakeupAppealRepository makeupAppealRepository;
    private final QrTokenRepository qrTokenRepository;

    /** 兼容旧测试/旧构造：不清理新增扩展表。 */
    public ClassroomService(ClassroomRepository classroomRepository,
                            ClassroomMembershipRepository membershipRepository,
                            AttendanceRecordRepository recordRepository,
                            AttendanceSessionRepository sessionRepository,
                            UserService userService) {
        this(classroomRepository, membershipRepository, recordRepository, sessionRepository, userService,
                null, null, null);
    }

    @Autowired
    public ClassroomService(ClassroomRepository classroomRepository,
                            ClassroomMembershipRepository membershipRepository,
                            AttendanceRecordRepository recordRepository,
                            AttendanceSessionRepository sessionRepository,
                            UserService userService,
                            LeaveRequestRepository leaveRequestRepository,
                            MakeupAppealRepository makeupAppealRepository,
                            QrTokenRepository qrTokenRepository) {
        this.classroomRepository = classroomRepository;
        this.membershipRepository = membershipRepository;
        this.recordRepository = recordRepository;
        this.sessionRepository = sessionRepository;
        this.userService = userService;
        this.leaveRequestRepository = leaveRequestRepository;
        this.makeupAppealRepository = makeupAppealRepository;
        this.qrTokenRepository = qrTokenRepository;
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
        // 使用包装类型判断：老数据 join_open 为 NULL 时按允许加入处理
        if (Boolean.FALSE.equals(classroom.getJoinOpen())) {
            throw new ForbiddenException("This classroom is not open for joining");
        }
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
     */
    @Transactional
    public void leaveClassroom(Long classroomId, Long studentId) {
        requireClassroom(classroomId);
        User student = userService.requireUser(studentId);
        if (student.getRole() != Role.STUDENT) {
            throw new ForbiddenException("Only students can leave a classroom");
        }
        int deleted = membershipRepository.deleteByClassroomIdAndStudentId(classroomId, studentId);
        if (deleted == 0) {
            throw new ResourceNotFoundException("You are not a member of this classroom");
        }
    }

    /**
     * 教师删除自己名下的班级：事务内按外键顺序清理（申诉→二维码令牌→请假→考勤记录→场次→成员→班级）。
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
        if (makeupAppealRepository != null) {
            makeupAppealRepository.deleteByClassroomId(classroomId);
        }
        if (qrTokenRepository != null) {
            qrTokenRepository.deleteByClassroomId(classroomId);
        }
        if (leaveRequestRepository != null) {
            leaveRequestRepository.deleteByClassroomId(classroomId);
        }
        recordRepository.deleteByClassroomId(classroomId);
        sessionRepository.deleteByClassroomId(classroomId);
        membershipRepository.deleteByClassroomId(classroomId);
        classroomRepository.deleteClassroomById(classroomId);
    }

    public Classroom requireClassroom(Long classroomId) {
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

    public String generateCode() {
        StringBuilder code = new StringBuilder(6);
        for (int index = 0; index < 6; index++) {
            code.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }
}
