package com.example.ble_attendance_backend.service;

import com.example.ble_attendance_backend.dto.AttendanceHistoryResponse;
import com.example.ble_attendance_backend.dto.ClassroomResponse;
import com.example.ble_attendance_backend.dto.MemberResponse;
import com.example.ble_attendance_backend.dto.RandomRollCallResponse;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.BadRequestException;
import com.example.ble_attendance_backend.exception.ConflictException;
import com.example.ble_attendance_backend.exception.ForbiddenException;
import com.example.ble_attendance_backend.exception.ResourceNotFoundException;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 班级成员管理、班级设置与随机点名（教师端，身份取自登录会话）。 */
@Service
public class ClassroomManagementService {
    private final SecureRandom random = new SecureRandom();
    private final ClassroomRepository classroomRepository;
    private final ClassroomMembershipRepository membershipRepository;
    private final AttendanceRecordRepository recordRepository;
    private final UserRepository userRepository;
    private final ClassroomService classroomService;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public ClassroomManagementService(ClassroomRepository classroomRepository,
                                      ClassroomMembershipRepository membershipRepository,
                                      AttendanceRecordRepository recordRepository,
                                      UserRepository userRepository,
                                      ClassroomService classroomService,
                                      Clock clock) {
        this.classroomRepository = classroomRepository;
        this.membershipRepository = membershipRepository;
        this.recordRepository = recordRepository;
        this.userRepository = userRepository;
        this.classroomService = classroomService;
        this.clock = clock;
    }

    /** 兼容旧测试/调用的构造器，使用系统时钟。 */
    public ClassroomManagementService(ClassroomRepository classroomRepository,
                                      ClassroomMembershipRepository membershipRepository,
                                      AttendanceRecordRepository recordRepository,
                                      UserRepository userRepository,
                                      ClassroomService classroomService) {
        this(classroomRepository, membershipRepository, recordRepository, userRepository, classroomService,
                Clock.systemDefaultZone());
    }

    @Transactional(readOnly = true)
    public List<MemberResponse> getMembers(Long classId, Long teacherId, String search) {
        requireOwner(classId, teacherId);
        String keyword = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return membershipRepository.findByClassroomIdOrderByJoinedAtAsc(classId).stream()
                .filter(membership -> keyword.isEmpty() || matches(membership.getStudent(), keyword))
                .map(MemberResponse::from)
                .toList();
    }

    @Transactional
    public void removeMember(Long classId, Long studentId, Long teacherId) {
        requireOwner(classId, teacherId);
        User student = userRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found: " + studentId));
        if (student.getRole() != Role.STUDENT) {
            throw new BadRequestException("User must have role STUDENT");
        }
        int deleted = membershipRepository.deleteByClassroomIdAndStudentId(classId, studentId);
        if (deleted == 0) {
            throw new ResourceNotFoundException("Student is not a member of this classroom");
        }
        // 只移除成员关系，历史考勤、请假、申诉记录全部保留
    }

    @Transactional(readOnly = true)
    public List<AttendanceHistoryResponse> getMemberAttendance(Long classId, Long studentId, Long teacherId) {
        requireOwner(classId, teacherId);
        List<com.example.ble_attendance_backend.entity.AttendanceRecord> records = recordRepository
                .findBySessionClassroomIdAndStudentIdOrderBySessionDateDescSessionStartTimeDesc(classId, studentId);
        // 已移除成员仍保留历史考勤：任课教师可查看其历史详情；既非成员又无任何记录才返回 404
        if (!membershipRepository.existsByClassroomIdAndStudentId(classId, studentId)
                && (records == null || records.isEmpty())) {
            throw new ResourceNotFoundException("Student is not a member of this classroom");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (records == null) {
            return List.of();
        }
        return records.stream().map(record -> {
            AttendanceSession session = record.getSession();
            boolean ended = AttendanceService.isEnded(session, now);
            return AttendanceHistoryResponse.from(record, ended, session.isAllowMakeup());
        }).toList();
    }

    @Transactional
    public ClassroomResponse renameClassroom(Long classId, Long teacherId, String newName) {
        Classroom classroom = requireOwner(classId, teacherId);
        String trimmed = newName == null ? "" : newName.trim();
        if (trimmed.isEmpty() || trimmed.length() > 150) {
            throw new BadRequestException("classroom name must be between 1 and 150 characters");
        }
        classroom.rename(trimmed);
        classroomRepository.save(classroom);
        return ClassroomResponse.from(classroom, membershipRepository);
    }

    @Transactional
    public ClassroomResponse resetCode(Long classId, Long teacherId) {
        Classroom classroom = requireOwner(classId, teacherId);
        for (int attempt = 0; attempt < 5; attempt++) {
            String code = classroomService.generateCode();
            if (classroomRepository.findByCodeIgnoreCase(code).isPresent()) {
                continue;
            }
            try {
                classroom.updateCode(code);
                classroomRepository.saveAndFlush(classroom);
                return ClassroomResponse.from(classroom, membershipRepository);
            } catch (DataIntegrityViolationException exception) {
                if (attempt == 4) {
                    throw new ConflictException("Could not generate a unique classroom code");
                }
            }
        }
        throw new ConflictException("Could not generate a unique classroom code");
    }

    @Transactional
    public ClassroomResponse updateJoinOpen(Long classId, Long teacherId, boolean joinOpen) {
        Classroom classroom = requireOwner(classId, teacherId);
        classroom.setJoinOpen(joinOpen);
        classroomRepository.save(classroom);
        return ClassroomResponse.from(classroom, membershipRepository);
    }

    @Transactional(readOnly = true)
    public RandomRollCallResponse randomRollCall(Long classId, Long teacherId) {
        requireOwner(classId, teacherId);
        List<ClassroomMembership> members = membershipRepository.findByClassroomIdOrderByJoinedAtAsc(classId);
        if (members == null || members.isEmpty()) {
            throw new ResourceNotFoundException("No members in this classroom");
        }
        ClassroomMembership picked = members.get(random.nextInt(members.size()));
        return RandomRollCallResponse.from(picked.getStudent());
    }

    public Classroom requireOwner(Long classId, Long teacherId) {
        Classroom classroom = classroomService.requireClassroom(classId);
        User teacher = userRepository.findById(teacherId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + teacherId));
        if (teacher.getRole() != Role.TEACHER) {
            throw new ForbiddenException("Only teachers can manage a classroom");
        }
        if (!classroom.getTeacher().getId().equals(teacherId)) {
            throw new ForbiddenException("Only the classroom teacher can perform this action");
        }
        return classroom;
    }

    private boolean matches(User user, String keyword) {
        return contains(user.getName(), keyword) || contains(user.getStudentNo(), keyword)
                || contains(user.getEmail(), keyword);
    }

    private boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(keyword);
    }
}
