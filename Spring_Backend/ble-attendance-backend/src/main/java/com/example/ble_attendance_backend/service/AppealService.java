// 文件作用：补签申诉业务层：学生提交/查询申诉，教师查询/审批申诉；审批同意时把考勤记录手工更正为目标状态（PRESENT/LATE），并防止覆盖已批准请假。
// 关联入口：AppealController；AttendanceRecord.applyManualUpdate 写入更正信息；与 LeaveService 共享考勤记录行锁顺序。
// 【答辩定位：补签】补签申诉业务层。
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

// @Service：注入申诉/场次/考勤/成员/班级/用户仓库与业务时钟 Clock。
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
// 【答辩定位：补签】submit：READ_COMMITTED 事务内先校验学生角色、场次存在、班级成员、场次已结束（教师已结束或已过结束时刻）、场次允许补签；
// 再对考勤记录加行级写锁（串行化同一学生同一场次），仅 ABSENT/LATE 可申诉，已有 PENDING 申诉抛 409；保存申诉单并记录 originalStatus。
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

// listMine：学生查询自己的申诉列表（按创建时间倒序）。
    @Transactional(readOnly = true)
    public List<AppealResponse> listMine(Long studentId) {
        requireStudent(studentId);
        return appealRepository.findByStudentIdOrderByCreatedAtDesc(studentId).stream()
                .map(AppealResponse::from).toList();
    }

// listForTeacher：教师查询申诉列表；classId 非空时校验班级归属，status 可选（解析失败 400），支持按班级或教师全部班级查询。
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

// 【答辩定位：补签】review：审批申诉——先用轻量投影 findAppealMetaById 取 sessionId/studentId/任课教师 id 并校验归属（避免提前加载实体进缓存）；
// 同意时先锁考勤记录再锁申诉行（统一锁顺序防死锁）；非 PENDING 抛 409；目标状态只能是 PRESENT 或 LATE；记录为 LEAVE 时拒绝覆盖（409）；
// 通过则 applyManualUpdate 更正考勤并 appeal.approve 记录 correctedStatus；驳回则 appeal.reject。时间统一截断到微秒。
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

// 以下为私有辅助：isSessionEnded 判断场次是否已结束（非 ACTIVE 或已过结束时刻）；parseStatus 解析状态过滤参数；requireStudent/requireTeacher 校验用户存在与角色。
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
