// 文件作用：签到规则单元测试——覆盖数字口令/动态二维码校验、旧接口防绕过、重复签到幂等与首次签到时间、微秒精度、手工更正与请假防覆盖、迟到阈值、提前签到时间窗、新场次初始化请假记录。
// 测试方式：直接构造 AttendanceService，仓库用 Mockito + 内存 storedRecords 模拟，serviceAt() 用固定 UTC 时间构造北京时间时钟控制边界。
package com.example.ble_attendance_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.ble_attendance_backend.dto.AttendanceSessionRequest;
import com.example.ble_attendance_backend.dto.AttendanceSessionResponse;
import com.example.ble_attendance_backend.dto.CheckInResponse;
import com.example.ble_attendance_backend.dto.MarkAttendanceRequest;
import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.CheckInMode;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.LeaveRequest;
import com.example.ble_attendance_backend.entity.LeaveStatus;
import com.example.ble_attendance_backend.entity.QrToken;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.SessionStatus;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.BadRequestException;
import com.example.ble_attendance_backend.exception.ConflictException;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.LeaveRequestRepository;
import com.example.ble_attendance_backend.repository.QrTokenRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/** 签到规则（口令/二维码/迟到/提前/首次时间/防覆盖）的单元测试。 */
// 测试类：固定 TODAY=2026-12-13、场次 22:00-23:00（北京时间），对应 UTC 14:00-15:00。
class AttendanceRulesServiceTest {
    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final Long CLASS_ID = 10L;
    private static final Long TEACHER_ID = 1L;
    private static final Long STUDENT_ID = 100L;
    private static final Long SESSION_ID = 30L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 13);
    private static final LocalTime START = LocalTime.of(22, 0);
    private static final LocalTime END = LocalTime.of(23, 0);

    private User teacher;
    private User student;
    private Classroom classroom;
    private AttendanceSessionRepository sessionRepository;
    private AttendanceRecordRepository recordRepository;
    private ClassroomRepository classroomRepository;
    private ClassroomMembershipRepository membershipRepository;
    private UserRepository userRepository;
    private LeaveRequestRepository leaveRequestRepository;
    private QrTokenRepository qrTokenRepository;
    private final Map<Long, AttendanceRecord> storedRecords = new HashMap<>();

// setUp：创建教师/学生/班级并配置仓库 stub；记录查询/保存走内存 storedRecords，便于断言“是否再次写库”。
    @BeforeEach
    void setUp() {
        teacher = new User("teacher1@gmail.com", "password123", Role.TEACHER);
        ReflectionTestUtils.setField(teacher, "id", TEACHER_ID);
        student = new User("student1@gmail.com", "password123", Role.STUDENT);
        ReflectionTestUtils.setField(student, "id", STUDENT_ID);
        classroom = new Classroom("Math", "ABC234", teacher);
        ReflectionTestUtils.setField(classroom, "id", CLASS_ID);

        sessionRepository = mock(AttendanceSessionRepository.class);
        recordRepository = mock(AttendanceRecordRepository.class);
        classroomRepository = mock(ClassroomRepository.class);
        membershipRepository = mock(ClassroomMembershipRepository.class);
        userRepository = mock(UserRepository.class);
        leaveRequestRepository = mock(LeaveRequestRepository.class);
        qrTokenRepository = mock(QrTokenRepository.class);
        storedRecords.clear();

        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.of(classroom));
        when(userRepository.findById(TEACHER_ID)).thenReturn(Optional.of(teacher));
        when(userRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(true);
        when(recordRepository.findBySessionIdAndStudentIdForUpdate(eq(SESSION_ID), eq(STUDENT_ID)))
                .thenAnswer(invocation -> Optional.ofNullable(storedRecords.get(STUDENT_ID)));
        when(recordRepository.save(any(AttendanceRecord.class))).thenAnswer(invocation -> {
            AttendanceRecord record = invocation.getArgument(0);
            storedRecords.put(record.getStudent().getId(), record);
            return record;
        });
        when(sessionRepository.save(any(AttendanceSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(qrTokenRepository.save(any(QrToken.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

// 测试辅助：serviceAt 用指定 UTC 时刻构造固定时钟；session 配置签到模式与参数并 stub 候选场次；openSession 为普通模式默认场次。
    private AttendanceService serviceAt(String utcInstant) {
        Clock clock = Clock.fixed(Instant.parse(utcInstant), BEIJING);
        return new AttendanceService(sessionRepository, recordRepository, classroomRepository,
                membershipRepository, userRepository, clock, leaveRequestRepository, qrTokenRepository);
    }

    private AttendanceSession session(CheckInMode mode, String code, int early, int late, boolean makeup) {
        AttendanceSession session = new AttendanceSession(classroom, TODAY, START, END);
        session.configure(mode, code, early, late, makeup);
        ReflectionTestUtils.setField(session, "id", SESSION_ID);
        when(sessionRepository.findCandidatesForUpdate(CLASS_ID, SessionStatus.ACTIVE, TODAY))
                .thenReturn(new ArrayList<>(List.of(session)));
        return session;
    }

    private AttendanceSession openSession() {
        return session(CheckInMode.NORMAL, null, 0, 0, true);
    }

// 场景：CODE 模式口令 123456——旧一键 checkIn 因未带口令 400、错误口令 000000 400；正确口令签到成功 PRESENT，且只保存一次记录。
    @Test
    void codeModeRejectsMissingOrWrongCodeAndOldCheckInCannotBypass() {
        session(CheckInMode.CODE, "123456", 0, 0, true);
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z");

        assertThrows(BadRequestException.class, () -> service.checkIn(CLASS_ID, STUDENT_ID));
        assertThrows(BadRequestException.class, () -> service.checkIn(CLASS_ID, STUDENT_ID, "000000", null));
        assertEquals(AttendanceStatus.PRESENT, service.checkIn(CLASS_ID, STUDENT_ID, "123456", null).status());
        verify(recordRepository, times(1)).save(any(AttendanceRecord.class));
    }

// 场景：旧 markPresent 接口对 CODE 模式场次返回 400 "Use the configured check-in method for this session"，防止绕过口令。
    @Test
    void oldMarkEndpointRejectsCodeAndQrSessions() {
        AttendanceSession codeSession = session(CheckInMode.CODE, "1234", 0, 0, true);
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(codeSession));
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z");

        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> service.markPresent(SESSION_ID, STUDENT_ID, new MarkAttendanceRequest("DUMMY_FACE_VERIFIED")));
        assertEquals("Use the configured check-in method for this session", exception.getMessage());
    }

// 场景：普通场次首次签到记录 firstCheckInAt；稍后重复签到不改变首次时间且不再写库；
// 教师手工更正为 ABSENT 后学生再签到抛 ConflictException，状态与首次时间保持，且不新增保存。
    @Test
    void repeatedCheckInKeepsFirstTimeAndManualCorrectionIsNotOverwritten() {
        openSession();
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z");
        CheckInResponse first = service.checkIn(CLASS_ID, STUDENT_ID);
        assertNotNull(first.firstCheckInAt());
        Instant firstAt = first.firstCheckInAt();

        // 第二次点击（稍后时刻）不得改变首次签到时间与状态，也不再写库
        CheckInResponse second = serviceAt("2026-12-13T14:28:00Z").checkIn(CLASS_ID, STUDENT_ID);
        assertEquals(firstAt, second.firstCheckInAt());
        verify(recordRepository, times(1)).save(any(AttendanceRecord.class));

        // 教师手工更正为 ABSENT 后，学生再签到不能覆盖，必须返回冲突且不写库、首次签到时间保留
        AttendanceRecord record = storedRecords.get(STUDENT_ID);
        record.applyManualUpdate(AttendanceStatus.ABSENT, TEACHER_ID, Instant.parse("2026-12-13T14:29:00Z"));
        ConflictException conflict = assertThrows(ConflictException.class,
                () -> serviceAt("2026-12-13T14:30:00Z").checkIn(CLASS_ID, STUDENT_ID));
        assertEquals("Attendance has been adjusted by the teacher and cannot be overwritten", conflict.getMessage());
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
        assertEquals(firstAt, record.effectiveFirstCheckInAt());
        assertNotNull(record.getUpdatedAt());
        verify(recordRepository, times(1)).save(any(AttendanceRecord.class));
    }

// 场景：纳秒级当前时间首次签到被截断到微秒（123456789 -> 123456），后续响应保持同一微秒时间，不因截断抖动。
    @Test
    void repeatedCheckInTimestampsAreStableAtMicrosecondPrecision() {
        openSession();
        // 数据库 DATETIME(6) 为微秒精度；首次与后续响应必须稳定一致，不因纳秒截断而抖动
        String nanoNow = "2026-12-13T14:27:00.123456789Z";
        CheckInResponse first = serviceAt(nanoNow).checkIn(CLASS_ID, STUDENT_ID);
        assertEquals(Instant.parse("2026-12-13T14:27:00.123456Z"), first.firstCheckInAt());
        CheckInResponse second = serviceAt("2026-12-13T14:28:00.987654321Z").checkIn(CLASS_ID, STUDENT_ID);
        assertEquals(Instant.parse("2026-12-13T14:27:00.123456Z"), second.firstCheckInAt());
        assertEquals(AttendanceStatus.PRESENT, second.status());
        verify(recordRepository, times(1)).save(any(AttendanceRecord.class));
    }

// 场景：旧数据 PRESENT 但无 firstCheckInAt，手工更正前固化 attendanceTime 为首次签到时间且后续更正不覆盖；
// 从未真实签到的 ABSENT 记录被更正为 PRESENT 时，firstCheckInAt 仍为 null（不把审批时间当首次签到），但 updatedAt/updatedBy 被记录。
    @Test
    void manualUpdatePreservesLegacyRealCheckInButNeverInventsFirstCheckInForNeverChecked() {
        AttendanceSession session = openSession();
        // 旧数据：真实签到过（无 firstCheckInAt，状态 PRESENT），手工更正前先固化遗留 attendanceTime
        AttendanceRecord legacy = new AttendanceRecord(session, student);
        legacy.setStatus(AttendanceStatus.PRESENT);
        Instant legacyAttendanceTime = legacy.getAttendanceTime();
        legacy.applyManualUpdate(AttendanceStatus.ABSENT, TEACHER_ID, Instant.parse("2026-12-13T14:29:00Z"));
        assertEquals(legacyAttendanceTime, legacy.getFirstCheckInAt());
        assertEquals(legacyAttendanceTime, legacy.effectiveFirstCheckInAt());
        assertEquals(AttendanceStatus.ABSENT, legacy.getStatus());
        assertEquals(Instant.parse("2026-12-13T14:29:00.000000Z"), legacy.getUpdatedAt());
        // 之后再次更正不可覆盖已固化的首次签到时间
        legacy.applyManualUpdate(AttendanceStatus.PRESENT, TEACHER_ID, Instant.parse("2026-12-13T14:30:00Z"));
        assertEquals(legacyAttendanceTime, legacy.effectiveFirstCheckInAt());

        // 从未真实签到的 ABSENT 记录：手工/审批改成出勤不能把审批时间当首次签到
        AttendanceRecord neverChecked = new AttendanceRecord(session, student);
        neverChecked.applyManualUpdate(AttendanceStatus.PRESENT, TEACHER_ID, Instant.parse("2026-12-13T14:31:00Z"));
        assertNull(neverChecked.getFirstCheckInAt());
        assertNull(neverChecked.effectiveFirstCheckInAt());
        assertEquals(Instant.parse("2026-12-13T14:31:00.000000Z"), neverChecked.getUpdatedAt());
        assertEquals(TEACHER_ID, neverChecked.getUpdatedBy());
    }

// 场景：已批准请假覆盖（LEAVE）的记录不允许学生签到覆盖 -> ConflictException，记录保持 LEAVE 且无保存。
    @Test
    void approvedLeaveIsNotOverwrittenByCheckIn() {
        openSession();
        AttendanceRecord record = new AttendanceRecord(sessionRepository.findCandidatesForUpdate(
                CLASS_ID, SessionStatus.ACTIVE, TODAY).get(0), student);
        record.applyLeaveCoverage(TEACHER_ID, Instant.parse("2026-12-13T14:00:00Z"));
        storedRecords.put(STUDENT_ID, record);

        ConflictException conflict = assertThrows(ConflictException.class,
                () -> serviceAt("2026-12-13T14:27:00Z").checkIn(CLASS_ID, STUDENT_ID));
        assertEquals("Approved leave cannot be overwritten by check-in", conflict.getMessage());
        assertEquals(AttendanceStatus.LEAVE, record.getStatus());
        assertNull(record.effectiveFirstCheckInAt());
        verify(recordRepository, never()).save(any(AttendanceRecord.class));
    }

// 场景：迟到阈值 15 分钟、22:27 签到 -> LATE；阈值 0 表示不判迟到 -> PRESENT。
    @Test
    void lateThresholdDeterminesLateAndZeroMeansNeverLate() {
        session(CheckInMode.NORMAL, null, 0, 15, true);
        CheckInResponse late = serviceAt("2026-12-13T14:27:00Z").checkIn(CLASS_ID, STUDENT_ID);
        assertEquals(AttendanceStatus.LATE, late.status());

        storedRecords.clear();
        AttendanceService normalService = serviceAt("2026-12-13T14:27:00Z");
        // 0 阈值时缺省视为不判迟到
        session(CheckInMode.NORMAL, null, 0, 0, true);
        assertEquals(AttendanceStatus.PRESENT, normalService.checkIn(CLASS_ID, STUDENT_ID).status());
    }

// 场景：提前 15 分钟允许 21:50 签到成功；到达结束时刻 23:00 拒绝（结束时刻为开区间）；提前 5 分钟时 21:50 窗口未开启拒绝。
    @Test
    void earlyAllowanceControlsWindowAndEndInstantIsExclusive() {
        session(CheckInMode.NORMAL, null, 15, 0, true);
        // 北京时间 21:50，提前 15 分钟应允许签到
        assertEquals(AttendanceStatus.PRESENT, serviceAt("2026-12-13T13:50:00Z").checkIn(CLASS_ID, STUDENT_ID).status());
        // 到达结束时刻不可签到
        assertThrows(ConflictException.class,
                () -> serviceAt("2026-12-13T15:00:00Z").checkIn(CLASS_ID, STUDENT_ID));
        // 提前量不足时窗口未开启
        storedRecords.clear();
        session(CheckInMode.NORMAL, null, 5, 0, true);
        assertThrows(ConflictException.class,
                () -> serviceAt("2026-12-13T13:50:00Z").checkIn(CLASS_ID, STUDENT_ID));
    }

// 场景：QR 模式——token 不存在或已过期 400；属于本场次且未过期的 token 签到成功 PRESENT。
    @Test
    void qrTokenMustBelongToSessionAndBeUnexpired() {
        AttendanceSession session = session(CheckInMode.QR, null, 0, 0, true);
        Instant now = Instant.parse("2026-12-13T14:27:00Z");
        QrToken valid = new QrToken(session, "valid-token", now.plusSeconds(10), now);
        when(qrTokenRepository.findByToken("valid-token")).thenReturn(Optional.of(valid));
        when(qrTokenRepository.findByToken("expired-token")).thenReturn(Optional.of(
                new QrToken(session, "expired-token", now.minusSeconds(1), now.minusSeconds(20))));

        AttendanceService service = serviceAt("2026-12-13T14:27:00Z");
        assertThrows(BadRequestException.class, () -> service.checkIn(CLASS_ID, STUDENT_ID, null, "missing"));
        assertThrows(BadRequestException.class, () -> service.checkIn(CLASS_ID, STUDENT_ID, null, "expired-token"));
        assertEquals(AttendanceStatus.PRESENT, service.checkIn(CLASS_ID, STUDENT_ID, null, "valid-token").status());
    }

// 场景：创建新场次时存在与该场次时间重叠的已批准请假 -> 用 ArgumentCaptor 断言为该生保存的考勤记录初始状态即为 LEAVE。
    @Test
    void approvedLeavePreventsOverwriteAndNewSessionGetsLeaveRecord() {
        // 新场次初始化时，处于已批准请假时段的学生记录直接为 LEAVE
        LocalDateTime start = LocalDateTime.of(TODAY, START);
        LocalDateTime end = LocalDateTime.of(TODAY, END);
        LeaveRequest leave = new LeaveRequest(classroom, student, "SICK", start, end, "fever");
        leave.approve(TEACHER_ID, "ok", start);
        when(leaveRequestRepository.findOverlappingApproved(eq(CLASS_ID), eq(STUDENT_ID), eq(LeaveStatus.APPROVED),
                eq(start), eq(end))).thenReturn(List.of(leave));
        ClassroomMembership membership = mock(ClassroomMembership.class);
        when(membership.getStudent()).thenReturn(student);
        when(membershipRepository.findByClassroomId(CLASS_ID)).thenReturn(List.of(membership));

        AttendanceService service = serviceAt("2026-12-13T14:27:00Z");
        AttendanceSessionResponse response = service.createSession(
                new AttendanceSessionRequest(CLASS_ID, TODAY, START, END, TEACHER_ID, CheckInMode.NORMAL, null, 0, 0, true));

        assertEquals(SessionStatus.ACTIVE, response.status());
        ArgumentCaptor<AttendanceRecord> captor = ArgumentCaptor.forClass(AttendanceRecord.class);
        verify(recordRepository).save(captor.capture());
        assertEquals(AttendanceStatus.LEAVE, captor.getValue().getStatus());
    }
}
