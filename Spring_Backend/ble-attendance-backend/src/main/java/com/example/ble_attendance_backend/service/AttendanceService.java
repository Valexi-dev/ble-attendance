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

@Service
public class AttendanceService {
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
    public AttendanceService(AttendanceSessionRepository sessionRepository, AttendanceRecordRepository recordRepository,
                             ClassroomRepository classroomRepository, ClassroomMembershipRepository membershipRepository,
                             UserRepository userRepository, Clock clock) {
        this(sessionRepository, recordRepository, classroomRepository, membershipRepository, userRepository, clock,
                null, null);
    }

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
        if (early < 0 || early > 240 || lateThreshold < 0 || lateThreshold > 240) {
            throw new BadRequestException("Time thresholds must be between 0 and 240 minutes");
        }
        boolean allowMakeup = request.allowMakeup() == null || request.allowMakeup();
        String code = null;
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

    @Transactional(readOnly = true)
    public List<AttendanceSessionResponse> getClassroomSessions(Long classId) {
        requireClassroom(classId);
        return sessionRepository.findByClassroomIdOrderByDateDescStartTimeDesc(classId).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<AttendanceRecordResponse> getRecords(Long sessionId) {
        AttendanceSession session = requireSession(sessionId);
        boolean ended = isEnded(session, LocalDateTime.now(clock));
        return recordRepository.findBySessionIdOrderByStudentId(sessionId).stream()
                .map(record -> AttendanceRecordResponse.from(record, ended)).toList();
    }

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
        if (request.status() == null || request.status() == AttendanceStatus.PENDING) {
            throw new BadRequestException("status is required and cannot be PENDING");
        }
        record.applyManualUpdate(request.status(), actorId, clock.instant());
        AttendanceRecord saved = recordRepository.save(record);
        AttendanceRecord result = saved != null ? saved : record;
        boolean ended = isEnded(session, LocalDateTime.now(clock));
        return AttendanceRecordResponse.from(result, ended);
    }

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

        AttendanceSession session = sessionRepository
                .findCandidatesForUpdate(classId, SessionStatus.ACTIVE, LocalDate.now(clock)).stream()
                .filter(this::isSessionCurrentlyActive)
                .findFirst()
                .orElseThrow(() -> new ConflictException("No attendance session is currently open for this classroom"));
        if (!isSessionCurrentlyActive(session)) {
            throw new ConflictException(SESSION_NOT_ACTIVE);
        }
        verifyCheckInCredential(session, code, qrToken);

        AttendanceRecord record = recordRepository.findBySessionIdAndStudentIdForUpdate(session.getId(), studentId)
                .orElseGet(() -> new AttendanceRecord(session, student));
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
        return CheckInResponse.from(record);
    }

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

    /** 任课教师查看本班场次（含数字口令），学生不能访问。 */
    @Transactional(readOnly = true)
    public TeacherSessionResponse getTeacherSession(Long sessionId, Long teacherId) {
        AttendanceSession session = requireSessionOwner(sessionId, teacherId);
        return TeacherSessionResponse.from(session, effectiveStatus(session));
    }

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
        latest.sort(Comparator.comparing((LiveStudentEntry e) -> e.firstCheckInAt() == null ? Instant.EPOCH : e.firstCheckInAt()).reversed());
        List<LiveStudentEntry> latestTop = latest.size() > 10 ? latest.subList(0, 10) : latest;
        List<LiveStudentEntry> checked = entries.stream().filter(LiveStudentEntry::checkedIn).toList();
        List<LiveStudentEntry> notChecked = entries.stream().filter(e -> !e.checkedIn()).toList();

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

    /** 场次访问权限：任课教师或该班成员。 */
    @Transactional(readOnly = true)
    public void requireSessionAccess(Long sessionId, Long userId) {
        AttendanceSession session = requireSession(sessionId);
        requireClassAccess(session.getClassroom().getId(), userId);
    }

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

    private AttendanceStatus determineCheckInStatus(AttendanceSession session, Instant now) {
        LocalDateTime start = LocalDateTime.of(session.getDate(), session.getStartTime());
        LocalDateTime current = LocalDateTime.now(clock);
        int lateThreshold = session.getLateThresholdMinutes();
        if (lateThreshold > 0 && current.isAfter(start.plusMinutes(lateThreshold))) {
            return AttendanceStatus.LATE;
        }
        return AttendanceStatus.PRESENT;
    }

    private String generateNumericCode(int length) {
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append(random.nextInt(10));
        }
        return builder.toString();
    }

    private Classroom requireClassroom(Long classId) {
        return classroomRepository.findById(classId).orElseThrow(() -> new ResourceNotFoundException("Classroom not found: " + classId));
    }

    private AttendanceSession requireSession(Long sessionId) {
        return sessionRepository.findById(sessionId).orElseThrow(() -> new ResourceNotFoundException("Attendance session not found: " + sessionId));
    }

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

    private boolean isSessionCurrentlyActive(AttendanceSession session) {
        return effectiveStatus(session) == SessionStatus.ACTIVE;
    }
}
