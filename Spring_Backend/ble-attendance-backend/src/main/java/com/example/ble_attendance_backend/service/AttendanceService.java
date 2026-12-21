// 文件作用：考勤核心业务层（Spring Service Bean）——发起/结束场次、按班签到（普通/数字口令/动态二维码）、教师手工更正、实时看板、动态二维码签发、学生历史与各类访问鉴权。
// 关联入口：AttendanceController 调用；依赖 AttendanceSessionRepository、AttendanceRecordRepository、ClassroomRepository、ClassroomMembershipRepository、UserRepository、LeaveRequestRepository、QrTokenRepository 与业务时钟 Clock。
// 注意：此 Service 是 Spring 业务 Bean，与 Android 四大组件中的 XlsxExportService 不同。
package com.example.ble_attendance_backend.service;

import com.example.ble_attendance_backend.dto.AttendanceHistoryResponse;
import com.example.ble_attendance_backend.dto.AttendanceRecordResponse;
import com.example.ble_attendance_backend.dto.AttendanceSessionRequest;
import com.example.ble_attendance_backend.dto.AttendanceSessionResponse;
import com.example.ble_attendance_backend.dto.CheckInResponse;
import com.example.ble_attendance_backend.dto.LiveSessionResponse;
import com.example.ble_attendance_backend.dto.LiveStudentEntry;
import com.example.ble_attendance_backend.dto.MarkAttendanceRequest;
import com.example.ble_attendance_backend.dto.QrResponse;
import com.example.ble_attendance_backend.dto.TeacherSessionResponse;
import com.example.ble_attendance_backend.dto.UpdateAttendanceRequest;
import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.CheckInMode;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.LeaveStatus;
import com.example.ble_attendance_backend.entity.QrToken;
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
import com.example.ble_attendance_backend.repository.LeaveRequestRepository;
import com.example.ble_attendance_backend.repository.QrTokenRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

// @Service：注册为 Spring Bean；各业务方法通过 @Transactional 控制事务与隔离级别，涉及并发签到/更正时对记录加行级锁。
@Service
public class AttendanceService {
// 常量：SESSION_NOT_ACTIVE 为场次未激活提示；DUMMY_VERIFICATION 为旧接口固定核验串；DEFAULT_QR_TTL_SECONDS=15 秒为动态二维码有效期。
    private static final String SESSION_NOT_ACTIVE = "Attendance session is not currently active";
    private static final String DUMMY_VERIFICATION = "DUMMY_FACE_VERIFIED";
    private static final int DEFAULT_QR_TTL_SECONDS = 15;
    private final SecureRandom random = new SecureRandom();
    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceRecordRepository recordRepository;
    private final ClassroomRepository classroomRepository;
    private final ClassroomMembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final Clock clock;
    private final LeaveRequestRepository leaveRequestRepository;
    private final QrTokenRepository qrTokenRepository;

    /** 兼容旧测试/旧构造：不含请假、二维码扩展仓库。 */
// 兼容旧测试构造：leaveRequestRepository/qrTokenRepository 传 null，创建场次不初始化请假、二维码接口不可用。
    public AttendanceService(AttendanceSessionRepository sessionRepository, AttendanceRecordRepository recordRepository,
                             ClassroomRepository classroomRepository, ClassroomMembershipRepository membershipRepository,
                             UserRepository userRepository, Clock clock) {
        this(sessionRepository, recordRepository, classroomRepository, membershipRepository, userRepository, clock,
                null, null);
    }

// @Autowired 生产构造：注入全部仓库与 Clock（Clock 由 AttendanceClockConfig 提供，统一时区）。
    @Autowired
    public AttendanceService(AttendanceSessionRepository sessionRepository, AttendanceRecordRepository recordRepository,
                             ClassroomRepository classroomRepository, ClassroomMembershipRepository membershipRepository,
                             UserRepository userRepository, Clock clock,
                             LeaveRequestRepository leaveRequestRepository, QrTokenRepository qrTokenRepository) {
        this.sessionRepository = sessionRepository;
        this.recordRepository = recordRepository;
        this.classroomRepository = classroomRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.clock = clock;
        this.leaveRequestRepository = leaveRequestRepository;
        this.qrTokenRepository = qrTokenRepository;
    }

// 【答辩定位：发起签到】createSession：校验开始早于结束、班级存在且班主任为教师、发起人存在且角色为 TEACHER、必须是该班任课教师；
// 模式默认 NORMAL，提前/迟到分钟数默认 0 且限制 0~240；allowMakeup 默认 true；
// CODE 模式口令未填时随机生成 6 位数字，并校验必须为 4 位或 6 位纯数字；
// 保存场次后为该班所有成员创建考勤记录（已存在则跳过），若该生有已批准且与场次时间重叠的请假则初始化为 LEAVE；返回通用场次响应。
    @Transactional
    public AttendanceSessionResponse createSession(AttendanceSessionRequest request) {
        if (!request.startTime().isBefore(request.endTime())) {
            throw new BadRequestException("startTime must be before endTime");
        }
        Classroom classroom = requireClassroom(request.classId());
        if (classroom.getTeacher().getRole() != Role.TEACHER) {
            throw new BadRequestException("Classroom owner must be a teacher");
        }
        User teacher = userRepository.findById(request.teacherId())
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found: " + request.teacherId()));
        if (teacher.getRole() != Role.TEACHER) {
            throw new BadRequestException("User must have role TEACHER");
        }
        if (!classroom.getTeacher().getId().equals(request.teacherId())) {
            throw new BadRequestException("Only the classroom teacher can start attendance for this classroom");
        }
        CheckInMode mode = request.checkInMode() == null ? CheckInMode.NORMAL : request.checkInMode();
        int early = request.allowEarlyMinutes() == null ? 0 : request.allowEarlyMinutes();
        int lateThreshold = request.lateThresholdMinutes() == null ? 0 : request.lateThresholdMinutes();
// 时间窗边界校验：允许提前签到与迟到阈值分钟数均须在 0~240 之间。
        if (early < 0 || early > 240 || lateThreshold < 0 || lateThreshold > 240) {
            throw new BadRequestException("Time thresholds must be between 0 and 240 minutes");
        }
        boolean allowMakeup = request.allowMakeup() == null || request.allowMakeup();
        String code = null;
// CODE 模式口令生成与格式校验：手填则 trim 后校验，未填自动生成 6 位数字。
        if (mode == CheckInMode.CODE) {
            code = request.checkInCode() == null || request.checkInCode().isBlank()
                    ? generateNumericCode(6)
                    : request.checkInCode().trim();
            if (!code.matches("[0-9]{4}|[0-9]{6}")) {
                throw new BadRequestException("Check-in code must be 4 or 6 digits");
            }
        }
        AttendanceSession session = new AttendanceSession(classroom, request.date(), request.startTime(), request.endTime());
        session.configure(mode, code, early, lateThreshold, allowMakeup);
        session = sessionRepository.save(session);
        Instant now = clock.instant();
        LocalDateTime sessionStart = LocalDateTime.of(session.getDate(), session.getStartTime());
        LocalDateTime sessionEnd = LocalDateTime.of(session.getDate(), session.getEndTime());
        Long finalSessionId = session.getId();
        final AttendanceSession savedSession = session;
// 为班级每个成员初始化考勤记录（初始 ABSENT）；若存在已批准请假覆盖本场次，直接初始化为 LEAVE。
        membershipRepository.findByClassroomId(classroom.getId()).stream()
                .filter(membership -> !recordRepository.existsBySessionIdAndStudentId(finalSessionId, membership.getStudent().getId()))
                .forEach(membership -> {
                    AttendanceRecord record = new AttendanceRecord(savedSession, membership.getStudent());
                    if (leaveRequestRepository != null && leaveRequestRepository.findOverlappingApproved(
                            classroom.getId(), membership.getStudent().getId(), LeaveStatus.APPROVED,
                            sessionStart, sessionEnd).size() > 0) {
                        record.initializeLeave(teacher.getId(), now);
                    }
                    recordRepository.save(record);
                });
        return toResponse(session);
    }

// getClassroomSessions：按日期与开始时间倒序返回该班全部场次，状态使用 effectiveStatus 动态计算。
    @Transactional(readOnly = true)
    public List<AttendanceSessionResponse> getClassroomSessions(Long classId) {
        requireClassroom(classId);
        return sessionRepository.findByClassroomIdOrderByDateDescStartTimeDesc(classId).stream().map(this::toResponse).toList();
    }

// getRecords：教师查看某场次全部考勤记录，按学生 id 排序；未结束场次未签到记录展示为 PENDING。
    @Transactional(readOnly = true)
    public List<AttendanceRecordResponse> getRecords(Long sessionId) {
        AttendanceSession session = requireSession(sessionId);
        boolean ended = isEnded(session, LocalDateTime.now(clock));
        return recordRepository.findBySessionIdOrderByStudentId(sessionId).stream()
                .map(record -> AttendanceRecordResponse.from(record, ended)).toList();
    }

// 兼容旧调用：不带操作人 id 的手工更正（不做任课教师鉴权）。
    @Transactional
    public AttendanceRecordResponse updateRecord(Long sessionId, Long studentId, UpdateAttendanceRequest request) {
        return updateRecord(sessionId, studentId, request, null);
    }

    /** 教师手工更正：支持全部状态（出勤/迟到/请假/缺勤），保留真实首次签到时间；鉴权与更正在同一事务内完成。 */
    @Transactional
    public AttendanceRecordResponse updateRecord(Long sessionId, Long studentId, UpdateAttendanceRequest request, Long actorId) {
        AttendanceSession session;
        if (actorId != null) {
            session = requireSessionOwner(sessionId, actorId);
        } else {
            session = requireSession(sessionId);
        }
        AttendanceRecord record = recordRepository.findBySessionIdAndStudentId(sessionId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance record not found"));
// 目标状态校验：不能为空且不能改为 PENDING（PENDING 只是展示态）。
        if (request.status() == null || request.status() == AttendanceStatus.PENDING) {
            throw new BadRequestException("status is required and cannot be PENDING");
        }
        record.applyManualUpdate(request.status(), actorId, clock.instant());
        AttendanceRecord saved = recordRepository.save(record);
        AttendanceRecord result = saved != null ? saved : record;
        boolean ended = isEnded(session, LocalDateTime.now(clock));
        return AttendanceRecordResponse.from(result, ended);
    }

// 兼容旧调用：把 code/qrToken 传 null 委托给四参数 checkIn；仍会执行 verifyCheckInCredential，因此 NORMAL 场次可签到，CODE/QR 场次因缺少口令或令牌被 400 拒绝。
    /** 兼容旧调用：普通签到，由服务端判定场次。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CheckInResponse checkIn(Long classId, Long studentId) {
        return checkIn(classId, studentId, null, null);
    }

    /**
     * 学生按班级签到：服务端在一次事务内挑选该班“已发起且当前处于签到窗口内”的场次并写出勤。
     * 数字口令/动态二维码场次必须在同一事务内通过严格核验，旧的一键接口无法绕过。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CheckInResponse checkIn(Long classId, Long studentId, String code, String qrToken) {
        requireClassroom(classId);
        User student = userRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found: " + studentId));
        if (student.getRole() != Role.STUDENT) {
            throw new BadRequestException("User must have role STUDENT");
        }
        if (!membershipRepository.existsByClassroomIdAndStudentId(classId, studentId)) {
            throw new ResourceNotFoundException("Student is not a member of this classroom");
        }

// 【答辩定位：学生签到】在事务内加锁读取该班今天 ACTIVE 的候选场次（按 id 倒序），过滤出当前处于签到窗口内的最新一场；无则 409。
// 注意：只查询今天且状态 ACTIVE 的场次，跨天或已结束场次不会被选中。
        AttendanceSession session = sessionRepository
                .findCandidatesForUpdate(classId, SessionStatus.ACTIVE, LocalDate.now(clock)).stream()
                .filter(this::isSessionCurrentlyActive)
                .findFirst()
                .orElseThrow(() -> new ConflictException("No attendance session is currently open for this classroom"));
        if (!isSessionCurrentlyActive(session)) {
            throw new ConflictException(SESSION_NOT_ACTIVE);
        }
        verifyCheckInCredential(session, code, qrToken);

// 对考勤记录加行级写锁（不存在则新建对象）；人工更正或已请假记录禁止被签到覆盖（409）。
        AttendanceRecord record = recordRepository.findBySessionIdAndStudentIdForUpdate(session.getId(), studentId)
                .orElseGet(() -> new AttendanceRecord(session, student));
        if (record.isManuallyAdjusted()) {
            throw new ConflictException("Attendance has been adjusted by the teacher and cannot be overwritten");
        }
        if (record.getStatus() == AttendanceStatus.LEAVE) {
            throw new ConflictException("Approved leave cannot be overwritten by check-in");
        }
        Instant now = clock.instant();
// 根据当前时间与迟到阈值计算目标状态（PRESENT/LATE）；applyStudentCheckIn 对已出勤/迟到保持幂等。
        AttendanceStatus target = determineCheckInStatus(session, now);
        boolean changed = record.applyStudentCheckIn(target, now);
        if (changed) {
            AttendanceRecord saved = recordRepository.save(record);
            if (saved != null) {
                record = saved;
            }
        }
        return CheckInResponse.from(record);
    }

// 【答辩定位：发起签到】stopSession：对场次加行级写锁；校验操作人存在、角色 TEACHER 且为该班任课教师；
// 调用 session.stop() 置为 INACTIVE（重复结束保持幂等），返回最新场次响应。
    /** 教师结束签到，只有本班任课教师可以操作；已结束的场次保持幂等。 */
    @Transactional
    public AttendanceSessionResponse stopSession(Long sessionId, Long teacherId) {
        AttendanceSession session = sessionRepository.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance session not found: " + sessionId));
        User teacher = userRepository.findById(teacherId)
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found: " + teacherId));
        if (teacher.getRole() != Role.TEACHER) {
            throw new BadRequestException("User must have role TEACHER");
        }
        if (!session.getClassroom().getTeacher().getId().equals(teacherId)) {
            throw new BadRequestException("Only the classroom teacher can end this attendance session");
        }
        session.stop();
        return toResponse(sessionRepository.save(session));
    }

// 旧版核验签到接口：仅接受固定核验串 DUMMY_FACE_VERIFIED；要求场次 ACTIVE 且在时间窗内、模式为 NORMAL、学生为班级成员、记录未被人工更正或请假；
// 按当前时间判定 PRESENT/LATE 并写库（前端主流程已改用 checkIn）。
    @Transactional
    public AttendanceRecordResponse markPresent(Long sessionId, Long studentId, MarkAttendanceRequest request) {
        if (!DUMMY_VERIFICATION.equals(request.verification())) {
            throw new BadRequestException("Unsupported attendance verification");
        }
        AttendanceSession session = requireSession(sessionId);
        if (session.getStatus() != SessionStatus.ACTIVE) {
            throw new BadRequestException(SESSION_NOT_ACTIVE);
        }
        User student = userRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found: " + studentId));
        if (student.getRole() != Role.STUDENT) {
            throw new BadRequestException("User must have role STUDENT");
        }
        if (!membershipRepository.existsByClassroomIdAndStudentId(session.getClassroom().getId(), studentId)) {
            throw new ResourceNotFoundException("Student is not a member of this classroom");
        }
        if (!isSessionCurrentlyActive(session)) {
            throw new BadRequestException(SESSION_NOT_ACTIVE);
        }
// 安全校验：口令/二维码模式场次禁止通过旧的一键接口绕过。
        CheckInMode mode = session.getCheckInMode();
        if (mode != null && mode != CheckInMode.NORMAL) {
            throw new BadRequestException("Use the configured check-in method for this session");
        }
        AttendanceRecord record = recordRepository.findBySessionIdAndStudentId(sessionId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance record not found"));
        if (record.isManuallyAdjusted()) {
            throw new ConflictException("Attendance has been adjusted by the teacher and cannot be overwritten");
        }
        if (record.getStatus() == AttendanceStatus.LEAVE) {
            throw new ConflictException("Approved leave cannot be overwritten by check-in");
        }
        Instant now = clock.instant();
        AttendanceStatus target = determineCheckInStatus(session, now);
        boolean changed = record.applyStudentCheckIn(target, now);
        if (changed) {
            AttendanceRecord saved = recordRepository.save(record);
            if (saved != null) {
                record = saved;
            }
        }
        return AttendanceRecordResponse.from(record, isEnded(session, LocalDateTime.now(clock)));
    }

// getStudentHistory：校验学生存在且仍是该班成员后，按场次日期/开始时间倒序返回其全部考勤历史；
// 每条记录附带场次是否已结束与是否允许补签，供学生端筛选可申诉场次。
    @Transactional(readOnly = true)
    public List<AttendanceHistoryResponse> getStudentHistory(Long classId, Long studentId) {
        if (!userRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Student not found: " + studentId);
        }
        if (!membershipRepository.existsByClassroomIdAndStudentId(classId, studentId)) {
            throw new ResourceNotFoundException("Student is not a member of this classroom");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        return recordRepository.findBySessionClassroomIdAndStudentIdOrderBySessionDateDescSessionStartTimeDesc(classId, studentId)
                .stream()
                .map(record -> {
                    AttendanceSession session = record.getSession();
                    boolean ended = isEnded(session, now);
                    return AttendanceHistoryResponse.from(record, ended, session.isAllowMakeup());
                }).toList();
    }

// 【答辩定位：发起签到】getTeacherSession：仅任课教师可查看场次详情（含数字口令 checkInCode）。
    /** 任课教师查看本班场次（含数字口令），学生不能访问。 */
    @Transactional(readOnly = true)
    public TeacherSessionResponse getTeacherSession(Long sessionId, Long teacherId) {
        AttendanceSession session = requireSessionOwner(sessionId, teacherId);
        return TeacherSessionResponse.from(session, effectiveStatus(session));
    }

// 【答辩定位：实时看板】getLiveSession：教师实时看板/结束后报告数据，前端约每 3 秒轮询。
// 规则：只按该场次真实记录统计（含已退班但当时在场的学生），未结束场次未签到未更正记 PENDING；
// 进行中场次对开课后新加入、尚无记录的在班成员补充 PENDING 条目（不落库）；
// 最新签到按首次签到时间倒序取前 10；返回剩余秒数、各状态人数、已签到（仅 PRESENT/LATE）/未签到（含 LEAVE、ABSENT、PENDING）名单。
    /** 教师实时看板 / 结束后报告：约 3 秒轮询。 */
    @Transactional(readOnly = true)
    public LiveSessionResponse getLiveSession(Long sessionId, Long teacherId) {
        AttendanceSession session = requireSessionOwner(sessionId, teacherId);
        Instant now = clock.instant();
        SessionStatus effective = effectiveStatus(session);
        boolean ended = effective == SessionStatus.INACTIVE;
        List<AttendanceRecord> records = recordRepository.findBySessionIdOrderByStudentId(sessionId);
        List<LiveStudentEntry> entries = new ArrayList<>();
        java.util.Set<Long> seenStudents = new java.util.HashSet<>();
        int present = 0, late = 0, leave = 0, absent = 0, pending = 0;
        List<LiveStudentEntry> latest = new ArrayList<>();
        // 按该场次真实记录展示（包含已退班但当时在场的学生）；缺记录不虚构缺勤
        if (records != null) {
            for (AttendanceRecord record : records) {
                User student = record.getStudent();
                seenStudents.add(student.getId());
                AttendanceStatus raw = record.getStatus();
// 单条记录展示态判定：未结束 + 原始 ABSENT + 未人工更正 => PENDING；checkedIn 仅 PRESENT/LATE。
                boolean isPending = !ended && raw == AttendanceStatus.ABSENT && !record.isManuallyAdjusted();
                AttendanceStatus display = isPending ? AttendanceStatus.PENDING : raw;
                boolean checkedIn = raw == AttendanceStatus.PRESENT || raw == AttendanceStatus.LATE;
                if (raw == AttendanceStatus.PRESENT) present++;
                else if (raw == AttendanceStatus.LATE) late++;
                else if (raw == AttendanceStatus.LEAVE) leave++;
                else if (raw == AttendanceStatus.ABSENT) {
                    if (isPending) pending++;
                    else absent++;
                }
                Instant firstAt = record.effectiveFirstCheckInAt();
                LiveStudentEntry entry = new LiveStudentEntry(student.getId(), student.getName(),
                        student.getStudentNo(), student.getEmail(), display.name(), firstAt, checkedIn, isPending);
                entries.add(entry);
                if (checkedIn) {
                    latest.add(entry);
                }
            }
        }
// 进行中场次补充开课后新入班成员为 PENDING（仅响应展示，不写入数据库）。
        // 进行中的场次：开课后新加入且尚无记录的在班成员显示为待签到（不落库、不虚构缺勤）
        if (!ended) {
            List<ClassroomMembership> members = membershipRepository.findByClassroomIdOrderByJoinedAtAsc(
                    session.getClassroom().getId());
            if (members != null) {
                for (ClassroomMembership membership : members) {
                    User student = membership.getStudent();
                    if (seenStudents.contains(student.getId())) {
                        continue;
                    }
                    pending++;
                    entries.add(new LiveStudentEntry(student.getId(), student.getName(), student.getStudentNo(),
                            student.getEmail(), AttendanceStatus.PENDING.name(), null, false, true));
                }
            }
        }
// 最新签到排序（无首次签到时间按 EPOCH 处理）并截取前 10 条；同时拆分已签到与未签到名单。
        latest.sort(Comparator.comparing((LiveStudentEntry e) -> e.firstCheckInAt() == null ? Instant.EPOCH : e.firstCheckInAt()).reversed());
        List<LiveStudentEntry> latestTop = latest.size() > 10 ? latest.subList(0, 10) : latest;
        List<LiveStudentEntry> checked = entries.stream().filter(LiveStudentEntry::checkedIn).toList();
        List<LiveStudentEntry> notChecked = entries.stream().filter(e -> !e.checkedIn()).toList();

// 计算场次结束时刻与剩余秒数；仅 CODE 模式回传口令，其他模式口令为 null；模式为 null 时回退 NORMAL。
        LocalDateTime endLocal = LocalDateTime.of(session.getDate(), session.getEndTime());
        Instant endsAt = endLocal.atZone(clock.getZone()).toInstant();
        long remaining = ended ? 0 : Math.max(0, Duration.between(now, endsAt).getSeconds());
        CheckInMode liveMode = session.getCheckInMode() == null ? CheckInMode.NORMAL : session.getCheckInMode();
        String code = liveMode == CheckInMode.CODE ? session.getCheckInCode() : null;
        return new LiveSessionResponse(sessionId, session.getClassroom().getId(), session.getClassroom().getName(),
                session.getDate().toString(), session.getStartTime().toString(), session.getEndTime().toString(),
                effective.name(), liveMode.name(), code, session.getAllowEarlyMinutes(),
                session.getLateThresholdMinutes(), session.isAllowMakeup(), now, endsAt, remaining,
                entries.size(), present, late, leave, absent, pending, checked, notChecked, latestTop);
    }

// 【答辩定位：实时看板】issueQr：仅任课教师且场次当前 ACTIVE 时可签发动态二维码；
// 先删除该场次全部旧令牌（旧二维码立即失效），再用 SecureRandom 生成 48 位十六进制 token，有效期 15 秒；
// payload 格式为 "BLEATT:<sessionId>:<token>"，refreshAfterSeconds 通知客户端刷新周期。
    /** 教师获取动态二维码：每次刷新生成新令牌并立即使旧令牌失效，默认 15 秒有效。 */
    @Transactional
    public QrResponse issueQr(Long sessionId, Long teacherId) {
        AttendanceSession session = requireSessionOwner(sessionId, teacherId);
        if (effectiveStatus(session) != SessionStatus.ACTIVE) {
            throw new BadRequestException(SESSION_NOT_ACTIVE);
        }
        Instant now = clock.instant();
        if (qrTokenRepository != null) {
            List<QrToken> oldTokens = qrTokenRepository.findBySessionId(sessionId);
            if (oldTokens != null && !oldTokens.isEmpty()) {
                qrTokenRepository.deleteAll(oldTokens);
            }
            byte[] bytes = new byte[24];
            random.nextBytes(bytes);
            String token = HexFormat.of().formatHex(bytes);
            QrToken qrToken = new QrToken(session, token, now.plusSeconds(DEFAULT_QR_TTL_SECONDS), now);
            qrTokenRepository.save(qrToken);
            return new QrResponse(sessionId, token, "BLEATT:" + sessionId + ":" + token,
                    qrToken.getExpiresAt().toString(), DEFAULT_QR_TTL_SECONDS);
        }
        throw new BadRequestException("QR check-in is not available");
    }

// requireSessionAccess：任课教师或该班成员可访问该场次（学生查看场次列表用）。
    /** 场次访问权限：任课教师或该班成员。 */
    @Transactional(readOnly = true)
    public void requireSessionAccess(Long sessionId, Long userId) {
        AttendanceSession session = requireSession(sessionId);
        requireClassAccess(session.getClassroom().getId(), userId);
    }

// requireSelfOrClassTeacher：学生只能查看本人历史；教师需通过班级访问校验（仅任课教师可看）。
    /** 学生只能查看本人历史，教师只能查看自己班级学生的历史。 */
    @Transactional(readOnly = true)
    public void requireSelfOrClassTeacher(Long classId, Long targetStudentId, Long actorId) {
        User actor = userRepository.findById(actorId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + actorId));
        if (actor.getRole() == Role.STUDENT) {
            if (!actorId.equals(targetStudentId)) {
                throw new ForbiddenException("Students can only view their own attendance");
            }
            return;
        }
        requireClassAccess(classId, actorId);
    }

// requireClassAccess：教师必须是该班任课教师，学生必须是该班成员，否则 403。
    /** 任课教师校验班级访问权限。 */
    @Transactional(readOnly = true)
    public void requireClassAccess(Long classId, Long userId) {
        Classroom classroom = requireClassroom(classId);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
        if (user.getRole() == Role.TEACHER) {
            if (!classroom.getTeacher().getId().equals(userId)) {
                throw new ForbiddenException("You do not have access to this classroom");
            }
            return;
        }
        if (!membershipRepository.existsByClassroomIdAndStudentId(classId, userId)) {
            throw new ForbiddenException("You are not a member of this classroom");
        }
    }

// requireSessionOwner：仅该场次所属班级的任课教师可访问，否则 403；独立调用时也处于只读事务内以安全访问懒加载关联。
    /** 任课教师场次鉴权；独立调用时也在只读事务内访问懒加载关联（open-in-view=false 安全）。 */
    @Transactional(readOnly = true)
    public AttendanceSession requireSessionOwner(Long sessionId, Long teacherId) {
        AttendanceSession session = requireSession(sessionId);
        User teacher = userRepository.findById(teacherId)
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found: " + teacherId));
        if (teacher.getRole() != Role.TEACHER) {
            throw new ForbiddenException("Only teachers can perform this action");
        }
        if (!session.getClassroom().getTeacher().getId().equals(teacherId)) {
            throw new ForbiddenException("Only the classroom teacher can access this session");
        }
        return session;
    }

// verifyCheckInCredential：按签到模式核验凭证——NORMAL 不校验；CODE 要求非空口令与场次口令完全一致（trim 后比较）；
// QR 要求 qrToken 存在、能在库中查到、绑定本场次且未过期，否则统一 400 提示无效或过期。
    private void verifyCheckInCredential(AttendanceSession session, String code, String qrToken) {
        CheckInMode rawMode = session.getCheckInMode();
        CheckInMode mode = rawMode == null ? CheckInMode.NORMAL : rawMode;
        if (mode == CheckInMode.CODE) {
            String expected = session.getCheckInCode();
            String provided = code == null ? "" : code.trim();
            if (expected == null || expected.isEmpty() || !expected.equals(provided)) {
                throw new BadRequestException("Invalid check-in code");
            }
            return;
        }
        if (mode == CheckInMode.QR) {
            if (qrTokenRepository == null) {
                throw new BadRequestException("QR check-in is not available");
            }
            String provided = qrToken == null ? "" : qrToken.trim();
            if (provided.isEmpty()) {
                throw new BadRequestException("QR check-in code is required");
            }
            Optional<QrToken> stored = qrTokenRepository.findByToken(provided);
            if (stored.isEmpty()) {
                throw new BadRequestException("QR code is invalid or expired");
            }
            QrToken token = stored.get();
            if (token.getSession() == null || !session.getId().equals(token.getSession().getId())
                    || !token.isValidAt(clock.instant())) {
                throw new BadRequestException("QR code is invalid or expired");
            }
        }
    }

// determineCheckInStatus：迟到阈值 > 0 且当前时间晚于“开始时间 + 阈值”判定 LATE，否则 PRESENT。
    private AttendanceStatus determineCheckInStatus(AttendanceSession session, Instant now) {
        LocalDateTime start = LocalDateTime.of(session.getDate(), session.getStartTime());
        LocalDateTime current = LocalDateTime.now(clock);
        int lateThreshold = session.getLateThresholdMinutes();
        if (lateThreshold > 0 && current.isAfter(start.plusMinutes(lateThreshold))) {
            return AttendanceStatus.LATE;
        }
        return AttendanceStatus.PRESENT;
    }

// generateNumericCode：使用 SecureRandom 生成指定长度的数字字符串（口令）。
    private String generateNumericCode(int length) {
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append(random.nextInt(10));
        }
        return builder.toString();
    }

// 私有辅助：按 id 取班级/场次实体，不存在抛 404。
    private Classroom requireClassroom(Long classId) {
        return classroomRepository.findById(classId).orElseThrow(() -> new ResourceNotFoundException("Classroom not found: " + classId));
    }

    private AttendanceSession requireSession(Long sessionId) {
        return sessionRepository.findById(sessionId).orElseThrow(() -> new ResourceNotFoundException("Attendance session not found: " + sessionId));
    }

// toResponse：把场次实体与动态计算的展示状态组装为 AttendanceSessionResponse。
    public AttendanceSessionResponse toResponse(AttendanceSession session) {
        return AttendanceSessionResponse.from(session, effectiveStatus(session));
    }

    /**
     * 有效状态：教师已结束的场次一律 INACTIVE；允许提前签到则在开始前 allowEarlyMinutes 进入 ACTIVE；
     * 在 [开始-提前, 结束) 内返回 ACTIVE；到达结束时间即视为已结束。
     */
    public SessionStatus effectiveStatus(AttendanceSession session) {
        if (session.getStatus() != SessionStatus.ACTIVE) {
            return SessionStatus.INACTIVE;
        }
        LocalDateTime current = LocalDateTime.now(clock);
        LocalDateTime sessionStart = LocalDateTime.of(session.getDate(), session.getStartTime())
                .minusMinutes(session.getAllowEarlyMinutes());
        LocalDateTime sessionEnd = LocalDateTime.of(session.getDate(), session.getEndTime());
        if (current.isBefore(sessionStart)) {
            return SessionStatus.SCHEDULED;
        }
        return current.isBefore(sessionEnd) ? SessionStatus.ACTIVE : SessionStatus.INACTIVE;
    }

    /** 场次是否已结束（教师结束或到达结束时刻），不依赖提前签到窗口。 */
    public static boolean isEnded(AttendanceSession session, LocalDateTime now) {
        if (session.getStatus() != SessionStatus.ACTIVE) {
            return true;
        }
        LocalDateTime sessionEnd = LocalDateTime.of(session.getDate(), session.getEndTime());
        return !now.isBefore(sessionEnd);
    }

// isSessionCurrentlyActive：当前是否处于可签到窗口（effectiveStatus == ACTIVE）。
    private boolean isSessionCurrentlyActive(AttendanceSession session) {
        return effectiveStatus(session) == SessionStatus.ACTIVE;
    }
}
