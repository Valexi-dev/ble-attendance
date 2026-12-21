// 文件作用：学生签到时间窗确定性回归测试——验证 markPresent 在北京时间下的开始/结束边界（含端点与跨日）、不受 JVM 默认时区影响、已结束场次/核验串/非成员/非学生等拒绝分支。
// 测试方式：Mockito 仓库 + 固定 Clock（Asia/Shanghai），不启动 Spring、不连数据库；每个用例用 serviceAt 构造真实 AttendanceService 与真实考勤记录。
package com.example.ble_attendance_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.ble_attendance_backend.dto.AttendanceRecordResponse;
import com.example.ble_attendance_backend.dto.MarkAttendanceRequest;
import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.SessionStatus;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.BadRequestException;
import com.example.ble_attendance_backend.exception.ResourceNotFoundException;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 学生签到时间窗的确定性回归测试。
 *
 * 不启动 Spring 上下文、不连接数据库：Repository 用 Mockito 模拟，
 * 直接走 AttendanceService.markPresent 的真实逻辑，并用固定 Clock 控制“当前时间”。
 * 注意：这里的北京时间由业务代码的实际默认时区保证，默认值本身由 AttendanceClockConfigTest 覆盖。
 */
class AttendanceServiceTimeWindowTest {

    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final Long CLASS_ID = 10L;
    private static final Long STUDENT_ID = 100L;
    private static final Long SESSION_ID = 10L;
    private static final LocalDate SESSION_DATE = LocalDate.of(2026, 12, 13);

    private Classroom classroom;
    private User student;

    private AttendanceSessionRepository sessionRepository;
    private AttendanceRecordRepository recordRepository;
    private ClassroomRepository classroomRepository;
    private ClassroomMembershipRepository membershipRepository;
    private UserRepository userRepository;

    /** 每次 serviceAt 构造的真实出勤记录，用于断言被 markPresent 实际改写后的状态。 */
    private AttendanceRecord record;

    /** serviceAt 构造的场次，个别用例会在调用前改写其状态。 */
    private AttendanceSession session;

    private TimeZone originalDefaultTimeZone;

// setUp：mock 班级与学生实体，配置仓库默认返回值；保存原始 JVM 默认时区以便 tearDown 恢复。
    @BeforeEach
    void setUp() {
        classroom = mock(Classroom.class);
        when(classroom.getId()).thenReturn(CLASS_ID);

        student = mock(User.class);
        when(student.getId()).thenReturn(STUDENT_ID);
        when(student.getEmail()).thenReturn("student1@gmail.com");
        when(student.getRole()).thenReturn(Role.STUDENT);

        sessionRepository = mock(AttendanceSessionRepository.class);
        recordRepository = mock(AttendanceRecordRepository.class);
        classroomRepository = mock(ClassroomRepository.class);
        membershipRepository = mock(ClassroomMembershipRepository.class);
        userRepository = mock(UserRepository.class);

        when(userRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(true);
        when(recordRepository.save(any(AttendanceRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));

        originalDefaultTimeZone = TimeZone.getDefault();
    }

    @AfterEach
    void tearDown() {
        TimeZone.setDefault(originalDefaultTimeZone);
    }

// 场景：北京时间 22:27 处于 22:00-23:00 窗口内 -> 签到成功 PRESENT，响应学生 id 正确且实体状态被改写。
    @Test
    void marksPresentInsideBeijingWindow() {
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        AttendanceRecordResponse response = mark(service);

        assertEquals(AttendanceStatus.PRESENT, response.status());
        assertEquals(STUDENT_ID, response.studentId());
        assertEquals(AttendanceStatus.PRESENT, record.getStatus());
    }

// 场景：恰好开始时刻 22:00（UTC 14:00）-> 允许签到（开始端点为闭区间）。
    @Test
    void allowsMarkAtExactStartInstant() {
        AttendanceService service = serviceAt("2026-12-13T14:00:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        assertEquals(AttendanceStatus.PRESENT, mark(service).status());
    }

// 场景：恰好结束时刻 23:00（UTC 15:00）-> 拒绝（结束端点为开区间），记录保持 ABSENT。
    @Test
    void rejectsAtExactEndInstant() {
        AttendanceService service = serviceAt("2026-12-13T15:00:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        assertNotActive(service);
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

// 场景：结束 1 秒后 23:00:01 -> 拒绝。
    @Test
    void rejectsOneSecondAfterEnd() {
        AttendanceService service = serviceAt("2026-12-13T15:00:01Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        assertNotActive(service);
    }

// 场景：开始前 1 秒 21:59:59 -> 拒绝，记录保持 ABSENT。
    @Test
    void rejectsBeforeStart() {
        AttendanceService service = serviceAt("2026-12-13T13:59:59Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        assertNotActive(service);
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

// 场景：验证按北京时间而非印度时区判定——UTC 14:27 印度时间 19:57 会让 19:30-20:30 误通过，北京时间下已结束应拒绝。
    @Test
    void rejectsSessionThatWouldOnlyFitIndiaTimeZone() {
        // 北京时间 22:27（UTC 14:27）对应印度时间 19:57。
        // 旧实现按 Asia/Kolkata 判定，会让 19:30-20:30 的场次错误通过；北京时间下它早已结束。
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(19, 30), LocalTime.of(20, 30));

        assertNotActive(service);
    }

// 场景：跨日期误判——UTC 16:30 是北京时间 12-14 00:30，12-13 的场次应已结束，拒绝签到。
    @Test
    void rejectsPreviousDaySessionAfterBeijingMidnight() {
        // UTC 16:30 = 北京时间 2026-12-14 00:30，但印度时间仍是 12-13 22:00。
        // 旧实现按印度时间会把 12-13 21:30-22:30 的场次判为进行中，这是跨日期误判。
        AttendanceService service = serviceAt("2026-12-13T16:30:00Z", SESSION_DATE,
                LocalTime.of(21, 30), LocalTime.of(22, 30));

        assertNotActive(service);
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

// 场景：同一时刻 12-14 00:30 应允许签到 12-14 00:00-01:00 的场次（跨日正确）。
    @Test
    void allowsNextDaySessionAfterBeijingMidnight() {
        // 同一时刻（北京时间 12-14 00:30）应允许签到 12-14 00:00-01:00 的场次。
        AttendanceService service = serviceAt("2026-12-13T16:30:00Z", SESSION_DATE.plusDays(1),
                LocalTime.of(0, 0), LocalTime.of(1, 0));

        assertEquals(AttendanceStatus.PRESENT, mark(service).status());
    }

// 场景：把 JVM 默认时区改为 UTC，业务时钟仍为 Asia/Shanghai -> 北京时间窗口内签到成功（验证不依赖 JVM 默认时区）。
    @Test
    void ignoresJvmDefaultTimeZone() {
        // 模拟服务器/JVM 默认时区为 UTC，时间窗仍应按北京时间判定。
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        assertEquals(AttendanceStatus.PRESENT, mark(service).status());
    }

// 场景：时间窗内但场次已被教师结束（status=INACTIVE）-> 拒绝，记录保持 ABSENT。
    @Test
    void rejectsStoppedSessionWhileInsideWindow() {
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));
        // 场次仍处于时间窗内，但教师已结束签到
        when(session.getStatus()).thenReturn(SessionStatus.INACTIVE);

        assertNotActive(service);
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

// 场景：核验串不是 DUMMY_FACE_VERIFIED -> 400 "Unsupported attendance verification"，记录不变。
    @Test
    void rejectsUnsupportedVerificationWhileActive() {
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> service.markPresent(SESSION_ID, STUDENT_ID, new MarkAttendanceRequest("FACE_SKIPPED")));

        assertEquals("Unsupported attendance verification", exception.getMessage());
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

// 场景：非班级成员 -> 404 "Student is not a member of this classroom"，记录不变。
    @Test
    void rejectsNonMemberWhileActive() {
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(false);
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () -> mark(service));

        assertEquals("Student is not a member of this classroom", exception.getMessage());
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

// 场景：操作者角色为教师而非学生 -> 400 "User must have role STUDENT"。
    @Test
    void rejectsNonStudentWhileActive() {
        when(student.getRole()).thenReturn(Role.TEACHER);
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        BadRequestException exception = assertThrows(BadRequestException.class, () -> mark(service));

        assertEquals("User must have role STUDENT", exception.getMessage());
    }

// 测试辅助：mark 用固定核验串调用旧签到接口；assertNotActive 断言 400 且消息为场次未激活；
// serviceAt 用固定 UTC 时刻 + Asia/Shanghai 时钟构造服务，并重置 session/record mock 与仓库 stub。
    private AttendanceRecordResponse mark(AttendanceService service) {
        return service.markPresent(SESSION_ID, STUDENT_ID, new MarkAttendanceRequest("DUMMY_FACE_VERIFIED"));
    }

    private void assertNotActive(AttendanceService service) {
        BadRequestException exception = assertThrows(BadRequestException.class, () -> mark(service));
        assertEquals("Attendance session is not currently active", exception.getMessage());
    }

    /**
     * 用固定时刻（UTC 秒级）构造真实 AttendanceService，Clock 固定在 Asia/Shanghai。
     */
    private AttendanceService serviceAt(String utcInstant, LocalDate date, LocalTime start, LocalTime end) {
        session = mock(AttendanceSession.class);
        when(session.getStatus()).thenReturn(SessionStatus.ACTIVE);
        when(session.getClassroom()).thenReturn(classroom);
        when(session.getDate()).thenReturn(date);
        when(session.getStartTime()).thenReturn(start);
        when(session.getEndTime()).thenReturn(end);
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));

        record = new AttendanceRecord(session, student);
        when(recordRepository.findBySessionIdAndStudentId(SESSION_ID, STUDENT_ID)).thenReturn(Optional.of(record));

        Clock clock = Clock.fixed(Instant.parse(utcInstant), BEIJING);
        return new AttendanceService(sessionRepository, recordRepository, classroomRepository,
                membershipRepository, userRepository, clock);
    }
}
