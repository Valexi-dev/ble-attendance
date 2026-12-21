// 文件作用：教师端班级管理业务层：成员搜索/移除/考勤历史查看、班级改名/重置邀请码/开关加入、随机点名；所有操作先 requireOwner 校验任课教师身份。
// 关联入口：ClassroomController 的成员/设置/随机点名接口。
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

// 兼容旧测试构造器：使用系统默认时区时钟（历史考勤展示的 ended 判定会受服务器时区影响）。
    /** 兼容旧测试/调用的构造器，使用系统时钟。 */
    public ClassroomManagementService(ClassroomRepository classroomRepository,
                                      ClassroomMembershipRepository membershipRepository,
                                      AttendanceRecordRepository recordRepository,
                                      UserRepository userRepository,
                                      ClassroomService classroomService) {
        this(classroomRepository, membershipRepository, recordRepository, userRepository, classroomService,
                Clock.systemDefaultZone());
    }

// 【答辩定位：班级成员】getMembers：校验任课教师后按加入时间升序取成员；search 非空时按姓名/学号/邮箱（忽略大小写）包含匹配过滤。
    @Transactional(readOnly = true)
    public List<MemberResponse> getMembers(Long classId, Long teacherId, String search) {
        requireOwner(classId, teacherId);
        String keyword = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return membershipRepository.findByClassroomIdOrderByJoinedAtAsc(classId).stream()
                .filter(membership -> keyword.isEmpty() || matches(membership.getStudent(), keyword))
                .map(MemberResponse::from)
                .toList();
    }

// 【答辩定位：班级成员】removeMember：校验任课教师与学生角色后按条件删除成员关系（0 行抛 404）；只删关系，保留历史考勤/请假/申诉。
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

// 【答辩定位：班级成员】getMemberAttendance：校验任课教师后查询该生在本班的全部考勤记录；已移除但有历史记录的仍可查，既非成员又无记录才 404；
// 使用注入的 Clock 计算每个场次是否已结束，再用 AttendanceHistoryResponse.from 输出展示状态。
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

// 【答辩定位：建班】renameClassroom：校验名称非空且 <=150 字后保存新名称。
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

// 【答辩定位：建班】resetCode：最多尝试 5 次生成未被占用的新邀请码并保存，唯一约束冲突时重试，耗尽抛 409。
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

// updateJoinOpen：修改班级是否允许学生凭邀请码加入。
    @Transactional
    public ClassroomResponse updateJoinOpen(Long classId, Long teacherId, boolean joinOpen) {
        Classroom classroom = requireOwner(classId, teacherId);
        classroom.setJoinOpen(joinOpen);
        classroomRepository.save(classroom);
        return ClassroomResponse.from(classroom, membershipRepository);
    }

// 【答辩定位：随机点名】randomRollCall：校验任课教师后取全部成员，空班级抛 404；用 SecureRandom 随机选一名成员返回。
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

// requireOwner：校验班级存在、操作者是 TEACHER 且为该班任课教师，否则 404/403；返回班级实体。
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

// 搜索辅助：matches 判断姓名/学号/邮箱任一包含关键词；contains 做忽略大小写的包含判断（null 视为不匹配）。
    private boolean matches(User user, String keyword) {
        return contains(user.getName(), keyword) || contains(user.getStudentNo(), keyword)
                || contains(user.getEmail(), keyword);
    }

    private boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(keyword);
    }
}
