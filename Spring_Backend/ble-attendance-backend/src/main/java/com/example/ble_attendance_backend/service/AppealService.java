package com.example.ble_attendance_backend.service;

import com.example.ble_attendance_backend.dto.AppealResponse;
import com.example.ble_attendance_backend.dto.CreateAppealRequest;
import com.example.ble_attendance_backend.dto.ReviewRequest;
import com.example.ble_attendance_backend.entity.AppealStatus;
import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.MakeupAppeal;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.SessionStatus;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.BadRequestException;
import com.example.ble_attendance_backend.exception.ConflictException;
import com.example.ble_attendance_backend.exception.ForbiddenException;
import com.example.ble_attendance_backend.exception.ResourceNotFoundException;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.MakeupAppealRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppealService {
    private final MakeupAppealRepository appealRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceRecordRepository recordRepository;
    private final ClassroomMembershipRepository membershipRepository;
    private final ClassroomRepository classroomRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public AppealService(MakeupAppealRepository appealRepository, AttendanceSessionRepository sessionRepository,
                         AttendanceRecordRepository recordRepository, ClassroomMembershipRepository membershipRepository,
                         ClassroomRepository classroomRepository, UserRepository userRepository, Clock clock) {
        this.appealRepository = appealRepository;
        this.sessionRepository = sessionRepository;
        this.recordRepository = recordRepository;
        this.membershipRepository = membershipRepository;
        this.classroomRepository = classroomRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    /**
     * 提交补签申诉：在 READ_COMMITTED 事务内先按“同一学生+同一场次的考勤记录”加行级写锁串行化，
     * 再查询是否已有待审申诉并插入；并发重复提交最多一个成功，其余返回 409。
     * READ_COMMITTED 避免 MySQL 默认 REPEATABLE READ 在等待行锁后仍用旧快照漏掉首个事务刚插入的待审记录。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppealResponse submit(Long studentId, CreateAppealRequest request) {
        User student = requireStudent(studentId);
        AttendanceSession session = sessionRepository.findById(request.sessionId())
                .orElseThrow(() -> new ResourceNotFoundException("Attendance session not found: " + request.sessionId()));
        Long classId = session.getClassroom().getId();
        if (!membershipRepository.existsByClassroomIdAndStudentId(classId, studentId)) {
            throw new ForbiddenException("You are not a member of this classroom");
        }
        if (!isSessionEnded(session)) {
            throw new BadRequestException("Only ended sessions can be appealed");
        }
        if (!session.isAllowMakeup()) {
            throw new BadRequestException("Make-up appeal is disabled for this session");
        }
        AttendanceRecord record = recordRepository.findBySessionIdAndStudentIdForUpdate(session.getId(), studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance record not found"));
        if (record.getStatus() != AttendanceStatus.ABSENT && record.getStatus() != AttendanceStatus.LATE) {
            throw new BadRequestException("Only absent or late records can be appealed");
        }
        if (appealRepository.existsBySessionIdAndStudentIdAndStatus(session.getId(), studentId, AppealStatus.PENDING)) {
            throw new ConflictException("An appeal is already pending for this session");
        }
        MakeupAppeal appeal = new MakeupAppeal(session, student, request.reason().trim(), record.getStatus());
        return AppealResponse.from(appealRepository.save(appeal));
    }

    @Transactional(readOnly = true)
    public List<AppealResponse> listMine(Long studentId) {
        requireStudent(studentId);
        return appealRepository.findByStudentIdOrderByCreatedAtDesc(studentId).stream()
                .map(AppealResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<AppealResponse> listForTeacher(Long teacherId, Long classId, String status) {
        User teacher = requireTeacher(teacherId);
        AppealStatus filter = parseStatus(status);
        List<MakeupAppeal> list;
        if (classId != null) {
            var classroom = classroomRepository.findById(classId)
                    .orElseThrow(() -> new ResourceNotFoundException("Classroom not found: " + classId));
            if (!classroom.getTeacher().getId().equals(teacherId)) {
                throw new ForbiddenException("Only the classroom teacher can view appeals");
            }
            if (filter == null) {
                list = appealRepository.findBySessionClassroomIdOrderByCreatedAtDesc(classId);
            } else {
                list = appealRepository.findBySessionClassroomIdAndStatusOrderByCreatedAtDesc(classId, filter);
            }
        } else if (filter == null) {
            list = appealRepository.findBySessionClassroomTeacherIdOrderByCreatedAtDesc(teacherId);
        } else {
            list = appealRepository.findBySessionClassroomTeacherIdAndStatusOrderByCreatedAtDesc(teacherId, filter);
        }
        return list.stream().map(AppealResponse::from).toList();
    }

    /**
     * 审批补签申诉：加行级写锁并重新读取最新状态后再写。
     * 同意时按与提交一致的顺序先锁考勤记录、再锁申诉行；其他审批/提交按同一锁顺序等待，
     * 只有首个审批成功，其余返回 409；已删除/不存在返回 404；不会覆盖已批准请假（LEAVE）。
     */
    @Transactional
    public AppealResponse review(Long appealId, Long teacherId, ReviewRequest request) {
        User teacher = requireTeacher(teacherId);
        List<Object[]> metaList = appealRepository.findAppealMetaById(appealId);
        if (metaList == null || metaList.isEmpty() || metaList.get(0) == null) {
            throw new ResourceNotFoundException("Appeal not found: " + appealId);
        }
        Object[] meta = metaList.get(0);
        Long sessionId = ((Number) meta[0]).longValue();
        Long studentId = ((Number) meta[1]).longValue();
        Long ownerTeacherId = ((Number) meta[2]).longValue();
        if (!ownerTeacherId.equals(teacherId)) {
            throw new ForbiddenException("Only the classroom teacher can review appeals");
        }
        boolean approve = Boolean.TRUE.equals(request.approve());
        AttendanceRecord record = null;
        if (approve) {
            // 先锁记录再锁申诉（与 submit/review 统一顺序），避免并发死锁并确保读到请假/更正后的最新记录
            record = recordRepository.findBySessionIdAndStudentIdForUpdate(sessionId, studentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Attendance record not found"));
        }
        MakeupAppeal appeal = appealRepository.findByIdForUpdate(appealId)
                .orElseThrow(() -> new ResourceNotFoundException("Appeal not found: " + appealId));
        if (appeal.getStatus() != AppealStatus.PENDING) {
            throw new ConflictException("Appeal has already been processed");
        }
        // 与考勤记录更正时间保持同一微秒精度，保证审批历史与记录一致
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        if (approve) {
            AttendanceStatus target = request.targetStatus() == null ? AttendanceStatus.PRESENT : request.targetStatus();
            if (target != AttendanceStatus.PRESENT && target != AttendanceStatus.LATE) {
                throw new BadRequestException("Appeal can only be corrected to PRESENT or LATE");
            }
            if (record.getStatus() == AttendanceStatus.LEAVE) {
                throw new ConflictException("Approved leave records cannot be overwritten by an appeal");
            }
            record.applyManualUpdate(target, teacher.getId(), now);
            recordRepository.save(record);
            appeal.approve(teacherId, request.comment(), target, target, now);
        } else {
            appeal.reject(teacherId, request.comment(), now);
        }
        return AppealResponse.from(appealRepository.save(appeal));
    }

    private boolean isSessionEnded(AttendanceSession session) {
        if (session.getStatus() != SessionStatus.ACTIVE) {
            return true;
        }
        LocalDateTime end = LocalDateTime.of(session.getDate(), session.getEndTime());
        return !LocalDateTime.now(clock).isBefore(end);
    }

    private AppealStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return AppealStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("Unsupported appeal status");
        }
    }

    private User requireStudent(Long studentId) {
        User user = userRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found: " + studentId));
        if (user.getRole() != Role.STUDENT) {
            throw new ForbiddenException("Only students can submit appeals");
        }
        return user;
    }

    private User requireTeacher(Long teacherId) {
        User user = userRepository.findById(teacherId)
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found: " + teacherId));
        if (user.getRole() != Role.TEACHER) {
            throw new ForbiddenException("Only teachers can review appeals");
        }
        return user;
    }
}
