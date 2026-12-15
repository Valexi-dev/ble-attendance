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

    @Test
    void marksPresentInsideBeijingWindow() {
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        AttendanceRecordResponse response = mark(service);

        assertEquals(AttendanceStatus.PRESENT, response.status());
        assertEquals(STUDENT_ID, response.studentId());
        assertEquals(AttendanceStatus.PRESENT, record.getStatus());
    }

    @Test
    void allowsMarkAtExactStartInstant() {
        AttendanceService service = serviceAt("2026-12-13T14:00:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        assertEquals(AttendanceStatus.PRESENT, mark(service).status());
    }

    @Test
    void rejectsAtExactEndInstant() {
        AttendanceService service = serviceAt("2026-12-13T15:00:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        assertNotActive(service);
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

    @Test
    void rejectsOneSecondAfterEnd() {
        AttendanceService service = serviceAt("2026-12-13T15:00:01Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        assertNotActive(service);
    }

    @Test
    void rejectsBeforeStart() {
        AttendanceService service = serviceAt("2026-12-13T13:59:59Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        assertNotActive(service);
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

    @Test
    void rejectsSessionThatWouldOnlyFitIndiaTimeZone() {
        // 北京时间 22:27（UTC 14:27）对应印度时间 19:57。
        // 旧实现按 Asia/Kolkata 判定，会让 19:30-20:30 的场次错误通过；北京时间下它早已结束。
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(19, 30), LocalTime.of(20, 30));

        assertNotActive(service);
    }

    @Test
    void rejectsPreviousDaySessionAfterBeijingMidnight() {
        // UTC 16:30 = 北京时间 2026-12-14 00:30，但印度时间仍是 12-13 22:00。
        // 旧实现按印度时间会把 12-13 21:30-22:30 的场次判为进行中，这是跨日期误判。
        AttendanceService service = serviceAt("2026-12-13T16:30:00Z", SESSION_DATE,
                LocalTime.of(21, 30), LocalTime.of(22, 30));

        assertNotActive(service);
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

    @Test
    void allowsNextDaySessionAfterBeijingMidnight() {
        // 同一时刻（北京时间 12-14 00:30）应允许签到 12-14 00:00-01:00 的场次。
        AttendanceService service = serviceAt("2026-12-13T16:30:00Z", SESSION_DATE.plusDays(1),
                LocalTime.of(0, 0), LocalTime.of(1, 0));

        assertEquals(AttendanceStatus.PRESENT, mark(service).status());
    }

    @Test
    void ignoresJvmDefaultTimeZone() {
        // 模拟服务器/JVM 默认时区为 UTC，时间窗仍应按北京时间判定。
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        assertEquals(AttendanceStatus.PRESENT, mark(service).status());
    }

    @Test
    void rejectsStoppedSessionWhileInsideWindow() {
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));
        // 场次仍处于时间窗内，但教师已结束签到
        when(session.getStatus()).thenReturn(SessionStatus.INACTIVE);

        assertNotActive(service);
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

    @Test
    void rejectsUnsupportedVerificationWhileActive() {
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> service.markPresent(SESSION_ID, STUDENT_ID, new MarkAttendanceRequest("FACE_SKIPPED")));

        assertEquals("Unsupported attendance verification", exception.getMessage());
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

    @Test
    void rejectsNonMemberWhileActive() {
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(false);
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () -> mark(service));

        assertEquals("Student is not a member of this classroom", exception.getMessage());
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

    @Test
    void rejectsNonStudentWhileActive() {
        when(student.getRole()).thenReturn(Role.TEACHER);
        AttendanceService service = serviceAt("2026-12-13T14:27:00Z", SESSION_DATE,
                LocalTime.of(22, 0), LocalTime.of(23, 0));

        BadRequestException exception = assertThrows(BadRequestException.class, () -> mark(service));

        assertEquals("User must have role STUDENT", exception.getMessage());
    }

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
