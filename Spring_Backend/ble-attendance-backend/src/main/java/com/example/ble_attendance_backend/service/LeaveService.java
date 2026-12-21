// 文件作用：请假业务层：学生提交/查询/撤销请假，教师查询/审批请假；审批同意时把请假时间段覆盖的已有场次考勤自动置为 LEAVE。
// 关联入口：LeaveController、ClassroomController 的班级请假列表；AttendanceService 新建场次时也会参考已批准请假初始化记录。
// 【答辩定位：请假】请假业务层。
package com.example.ble_attendance_backend.service;

import com.example.ble_attendance_backend.dto.CreateLeaveRequest;
import com.example.ble_attendance_backend.dto.LeaveResponse;
import com.example.ble_attendance_backend.dto.ReviewRequest;
import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.LeaveRequest;
import com.example.ble_attendance_backend.entity.LeaveStatus;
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
import com.example.ble_attendance_backend.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// @Service：注入请假/班级/成员/场次/考勤/用户仓库与业务时钟 Clock。
@Service
public class LeaveService {
    private final LeaveRequestRepository leaveRequestRepository;
    private final ClassroomRepository classroomRepository;
    private final ClassroomMembershipRepository membershipRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceRecordRepository recordRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public LeaveService(LeaveRequestRepository leaveRequestRepository, ClassroomRepository classroomRepository,
                        ClassroomMembershipRepository membershipRepository,
                        AttendanceSessionRepository sessionRepository,
                        AttendanceRecordRepository recordRepository, UserRepository userRepository, Clock clock) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.classroomRepository = classroomRepository;
        this.membershipRepository = membershipRepository;
        this.sessionRepository = sessionRepository;
        this.recordRepository = recordRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

// 【答辩定位：请假】submit：校验学生角色与班级成员身份、开始时间早于结束时间后创建 PENDING 请假单（type/reason 做 trim）。
    @Transactional
    public LeaveResponse submit(Long studentId, CreateLeaveRequest request) {
        User student = requireStudent(studentId);
        Classroom classroom = classroomRepository.findById(request.classId())
                .orElseThrow(() -> new ResourceNotFoundException("Classroom not found: " + request.classId()));
        if (!membershipRepository.existsByClassroomIdAndStudentId(classroom.getId(), studentId)) {
            throw new ForbiddenException("You are not a member of this classroom");
        }
        if (!request.startAt().isBefore(request.endAt())) {
            throw new BadRequestException("startAt must be before endAt");
        }
        LeaveRequest leave = new LeaveRequest(classroom, student, request.type().trim(), request.startAt(),
                request.endAt(), request.reason().trim());
        return LeaveResponse.from(leaveRequestRepository.save(leave), null);
    }

// listMine：学生查询自己的请假单（按创建时间倒序），可按 classId 过滤。
    @Transactional(readOnly = true)
    public List<LeaveResponse> listMine(Long studentId, Long classId) {
        requireStudent(studentId);
        List<LeaveRequest> list = classId == null
                ? leaveRequestRepository.findByStudentIdOrderByCreatedAtDesc(studentId)
                : leaveRequestRepository.findByStudentIdAndClassroomIdOrderByCreatedAtDesc(studentId, classId);
        return list.stream().map(leave -> LeaveResponse.from(leave, null)).toList();
    }

// cancel：学生对请假单加行级写锁后校验归属与 PENDING 状态，直接删除记录；非 PENDING 抛 409，避免与审批并发冲突。
    @Transactional
    public void cancel(Long studentId, Long leaveId) {
        requireStudent(studentId);
        // 与审批统一按请假申请行加锁：审批与撤销互斥，已撤销后再审批/再撤销返回 404 或 409
        LeaveRequest leave = leaveRequestRepository.findByIdForUpdate(leaveId)
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found: " + leaveId));
        if (!leave.getStudent().getId().equals(studentId)) {
            throw new ForbiddenException("You can only cancel your own leave request");
        }
        if (leave.getStatus() != LeaveStatus.PENDING) {
            throw new ConflictException("Only pending leave requests can be cancelled");
        }
        leaveRequestRepository.delete(leave);
    }

// listForTeacher：教师查询请假单；classId 非空时校验班级归属，status 可选（解析失败 400），支持按班级或教师全部班级查询。
    @Transactional(readOnly = true)
    public List<LeaveResponse> listForTeacher(Long teacherId, Long classId, String status) {
        User teacher = requireTeacher(teacherId);
        LeaveStatus filter = parseStatus(status);
        List<LeaveRequest> list;
        if (classId != null) {
            Classroom classroom = requireOwnedClassroom(classId, teacher);
            list = filter == null
                    ? leaveRequestRepository.findByClassroomIdOrderByCreatedAtDesc(classId)
                    : leaveRequestRepository.findByClassroomIdAndStatusOrderByCreatedAtDesc(classId, filter);
        } else {
            list = filter == null
                    ? leaveRequestRepository.findByClassroomTeacherIdOrderByCreatedAtDesc(teacher.getId())
                    : leaveRequestRepository.findByClassroomTeacherIdAndStatusOrderByCreatedAtDesc(teacher.getId(), filter);
        }
        return list.stream().map(leave -> LeaveResponse.from(leave, null)).toList();
    }

// 【答辩定位：请假】review：审批请假——对请假单加行级写锁重读最新状态（非 PENDING 抛 409），校验任课教师身份；
// approve=true 调用 leave.approve 并 applyApprovedLeave 覆盖考勤；否则 leave.reject 仅记录驳回。
    /**
     * 审批请假：对请假申请加行级写锁后重新读取最新状态，再原子写入审批结果并覆盖考勤。
     * 并发多次审批只有首个成功，其余读到非 PENDING 状态返回 409；审批与撤销互斥。
     */
    @Transactional
    public LeaveResponse review(Long leaveId, Long teacherId, ReviewRequest request) {
        User teacher = requireTeacher(teacherId);
        LeaveRequest leave = leaveRequestRepository.findByIdForUpdate(leaveId)
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found: " + leaveId));
        Classroom classroom = leave.getClassroom();
        if (!classroom.getTeacher().getId().equals(teacherId)) {
            throw new ForbiddenException("Only the classroom teacher can review leave requests");
        }
        if (leave.getStatus() != LeaveStatus.PENDING) {
            throw new ConflictException("Leave request has already been processed");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (Boolean.TRUE.equals(request.approve())) {
            leave.approve(teacherId, request.comment(), now);
            leaveRequestRepository.save(leave);
            applyApprovedLeave(leave, teacher.getId());
        } else {
            leave.reject(teacherId, request.comment(), now);
            leaveRequestRepository.save(leave);
        }
        return LeaveResponse.from(leave, null);
    }

// applyApprovedLeave：遍历请假日期区间内该班全部场次，若请假与场次时间有交集，则对考勤记录加锁后调用 applyLeaveCoverage 置为 LEAVE；
// 记录不存在且学生仍是成员时补建一条记录再覆盖。
    /** 批准后自动覆盖请假时间段内已有场次考勤；后续新建场次在 AttendanceService.createSession 中自动置为 LEAVE。 */
    private void applyApprovedLeave(LeaveRequest leave, Long reviewerId) {
        Long classId = leave.getClassroom().getId();
        Long studentId = leave.getStudent().getId();
        List<AttendanceSession> sessions = sessionRepository.findByClassroomIdAndDateBetweenOrderByDateAscStartTimeAsc(
                classId, leave.getStartAt().toLocalDate(), leave.getEndAt().toLocalDate());
        Instant now = clock.instant();
        for (AttendanceSession session : sessions) {
            if (!leave.coversSession(session.getDate(), session.getStartTime(), session.getEndTime())) {
                continue;
            }
            // 与补签审批/签到统一使用记录行锁，避免并发审批覆盖已写入的最新状态
            AttendanceRecord record = recordRepository
                    .findBySessionIdAndStudentIdForUpdate(session.getId(), studentId).orElse(null);
            if (record == null) {
                if (!membershipRepository.existsByClassroomIdAndStudentId(classId, studentId)) {
                    continue;
                }
                User student = userRepository.findById(studentId).orElse(null);
                if (student == null) {
                    continue;
                }
                record = new AttendanceRecord(session, student);
            }
            record.applyLeaveCoverage(reviewerId, now);
            recordRepository.save(record);
        }
    }

// 以下为私有辅助：parseStatus 解析状态过滤参数（忽略大小写，非法抛 400）；requireLeave/requireStudent/requireTeacher/requireOwnedClassroom 做存在性与角色/归属校验。
    private LeaveStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return LeaveStatus.valueOf(status.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("Unsupported leave status");
        }
    }

    private LeaveRequest requireLeave(Long leaveId) {
        return leaveRequestRepository.findById(leaveId)
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found: " + leaveId));
    }

    private User requireStudent(Long studentId) {
        User user = userRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found: " + studentId));
        if (user.getRole() != Role.STUDENT) {
            throw new ForbiddenException("Only students can submit leave requests");
        }
        return user;
    }

    private User requireTeacher(Long teacherId) {
        User user = userRepository.findById(teacherId)
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found: " + teacherId));
        if (user.getRole() != Role.TEACHER) {
            throw new ForbiddenException("Only teachers can review leave requests");
        }
        return user;
    }

    private Classroom requireOwnedClassroom(Long classId, User teacher) {
        Classroom classroom = classroomRepository.findById(classId)
                .orElseThrow(() -> new ResourceNotFoundException("Classroom not found: " + classId));
        if (!classroom.getTeacher().getId().equals(teacher.getId())) {
            throw new ForbiddenException("Only the classroom teacher can view leave requests");
        }
        return classroom;
    }
}
