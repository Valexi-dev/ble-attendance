package com.example.ble_attendance_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.ble_attendance_backend.dto.AttendanceSessionRequest;
import com.example.ble_attendance_backend.dto.AttendanceSessionResponse;
import com.example.ble_attendance_backend.dto.CheckInResponse;
import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.SessionStatus;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.BadRequestException;
import com.example.ble_attendance_backend.exception.ConflictException;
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
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 学生按班级签到、教师发起/结束签到的回归测试。
 *
 * <p>不启动 Spring 上下文、不连数据库：Repository 用 Mockito 模拟，Clock 固定为北京时间，
 * 直接走 AttendanceService 的真实业务逻辑。</p>
 */
class AttendanceServiceCheckInTest {

    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    /** 北京时间 2026-12-13 22:27。 */
    private static final String NOW_INSIDE_WINDOW = "2026-12-13T14:27:00Z";
    private static final Long CLASS_ID = 10L;
    private static final Long OTHER_CLASS_ID = 20L;
    private static final Long STUDENT_ID = 100L;
    private static final Long TEACHER_ID = 1L;
    private static final Long OTHER_TEACHER_ID = 2L;
    private static final Long SESSION_ID = 30L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 13);
    private static final LocalTime SESSION_START = LocalTime.of(22, 0);
    private static final LocalTime SESSION_END = LocalTime.of(23, 0);

    private Classroom classroom;
    private User student;
    private User teacher;

    private AttendanceSessionRepository sessionRepository;
    private AttendanceRecordRepository recordRepository;
    private ClassroomRepository classroomRepository;
    private ClassroomMembershipRepository membershipRepository;
    private UserRepository userRepository;

    @BeforeEach
    void setUp() {
        classroom = mock(Classroom.class);
        when(classroom.getId()).thenReturn(CLASS_ID);
        teacher = mockTeacher(TEACHER_ID);
        when(classroom.getTeacher()).thenReturn(teacher);
        when(classroom.getName()).thenReturn("Class 10");

        student = mock(User.class);
        when(student.getId()).thenReturn(STUDENT_ID);
        when(student.getEmail()).thenReturn("student1@gmail.com");
        when(student.getRole()).thenReturn(Role.STUDENT);

        sessionRepository = mock(AttendanceSessionRepository.class);
        recordRepository = mock(AttendanceRecordRepository.class);
        classroomRepository = mock(ClassroomRepository.class);
        membershipRepository = mock(ClassroomMembershipRepository.class);
        userRepository = mock(UserRepository.class);

        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.of(classroom));
        when(userRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(userRepository.findById(TEACHER_ID)).thenReturn(Optional.of(teacher));
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(true);
        when(recordRepository.findBySessionIdAndStudentIdForUpdate(any(), eq(STUDENT_ID))).thenReturn(Optional.empty());
        when(recordRepository.save(any(AttendanceRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(sessionRepository.save(any(AttendanceSession.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createsRecordForMemberWhoJoinedAfterSessionWasStarted() {
        AttendanceSession session = openSession(SESSION_START, SESSION_END);

        CheckInResponse response = serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID);

        assertEquals(AttendanceStatus.PRESENT, response.status());
        assertEquals(STUDENT_ID, response.studentId());
        assertEquals(CLASS_ID, response.classId());
        assertEquals(TODAY, response.date());
        assertEquals(SESSION_START, response.startTime());
        assertEquals(SESSION_END, response.endTime());
        verify(sessionRepository).findCandidatesForUpdate(CLASS_ID, SessionStatus.ACTIVE, TODAY);

        ArgumentCaptor<AttendanceRecord> captor = ArgumentCaptor.forClass(AttendanceRecord.class);
        verify(recordRepository).save(captor.capture());
        assertEquals(AttendanceStatus.PRESENT, captor.getValue().getStatus());
        assertEquals(session, captor.getValue().getSession());
    }

    @Test
    void repeatedCheckInIsIdempotentAndDoesNotWriteTwice() {
        AttendanceSession session = openSession(SESSION_START, SESSION_END);
        AttendanceRecord existing = new AttendanceRecord(session, student);
        existing.setStatus(AttendanceStatus.PRESENT);
        when(recordRepository.findBySessionIdAndStudentIdForUpdate(any(), eq(STUDENT_ID)))
                .thenReturn(Optional.of(existing));

        AttendanceService service = serviceAt(NOW_INSIDE_WINDOW);
        assertEquals(AttendanceStatus.PRESENT, service.checkIn(CLASS_ID, STUDENT_ID).status());
        assertEquals(AttendanceStatus.PRESENT, service.checkIn(CLASS_ID, STUDENT_ID).status());

        verify(recordRepository, never()).save(any(AttendanceRecord.class));
    }

    @Test
    void rejectsWhenClassHasNoOpenSession() {
        ConflictException exception = assertThrows(ConflictException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));

        assertEquals("No attendance session is currently open for this classroom", exception.getMessage());
    }

    @Test
    void ignoresSessionsBelongingToOtherClasses() {
        assertThrows(ConflictException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));

        verify(sessionRepository).findCandidatesForUpdate(CLASS_ID, SessionStatus.ACTIVE, TODAY);
        verify(sessionRepository, never()).findCandidatesForUpdate(OTHER_CLASS_ID, SessionStatus.ACTIVE, TODAY);
    }

    @Test
    void rejectsBeforeSessionStarts() {
        openSession(SESSION_START, SESSION_END);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> serviceAt("2026-12-13T13:59:59Z").checkIn(CLASS_ID, STUDENT_ID));

        assertEquals("No attendance session is currently open for this classroom", exception.getMessage());
    }

    @Test
    void rejectsAtExactEndInstant() {
        openSession(SESSION_START, SESSION_END);

        assertThrows(ConflictException.class,
                () -> serviceAt("2026-12-13T15:00:00Z").checkIn(CLASS_ID, STUDENT_ID));
    }

    @Test
    void rejectsAfterTeacherEndedSession() {
        AttendanceSession session = openSession(SESSION_START, SESSION_END);
        session.stop();

        assertThrows(ConflictException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));
    }

    @Test
    void rejectsNonMemberOfTheClass() {
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(false);
        openSession(SESSION_START, SESSION_END);

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));

        assertEquals("Student is not a member of this classroom", exception.getMessage());
    }

    @Test
    void rejectsUserWithoutStudentRole() {
        when(student.getRole()).thenReturn(Role.TEACHER);
        openSession(SESSION_START, SESSION_END);

        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));

        assertEquals("User must have role STUDENT", exception.getMessage());
    }

    @Test
    void rejectsUnknownClassroom() {
        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));
    }

    @Test
    void checksInToLatestOfOverlappingSessions() {
        AttendanceSession older = mockedSession(20L, LocalTime.of(9, 0), LocalTime.of(23, 30));
        AttendanceSession latest = mockedSession(21L, LocalTime.of(10, 0), LocalTime.of(23, 30));
        when(sessionRepository.findCandidatesForUpdate(CLASS_ID, SessionStatus.ACTIVE, TODAY))
                .thenReturn(List.of(latest, older));

        CheckInResponse response = serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID);

        assertEquals(21L, response.sessionId());
        verify(recordRepository).findBySessionIdAndStudentIdForUpdate(21L, STUDENT_ID);
        verify(recordRepository, never()).findBySessionIdAndStudentIdForUpdate(20L, STUDENT_ID);
    }

    @Test
    void sessionListShowsScheduledActiveAndEndedStatus() {
        AttendanceSession scheduled = new AttendanceSession(classroom, TODAY, LocalTime.of(23, 0), LocalTime.of(23, 30));
        AttendanceSession active = new AttendanceSession(classroom, TODAY, LocalTime.of(21, 0), LocalTime.of(23, 0));
        AttendanceSession ended = new AttendanceSession(classroom, TODAY, LocalTime.of(8, 0), LocalTime.of(9, 0));
        AttendanceSession stopped = new AttendanceSession(classroom, TODAY, LocalTime.of(22, 0), LocalTime.of(23, 0));
        stopped.stop();
        when(sessionRepository.findByClassroomIdOrderByDateDescStartTimeDesc(CLASS_ID))
                .thenReturn(List.of(scheduled, active, ended, stopped));

        List<AttendanceSessionResponse> responses = serviceAt(NOW_INSIDE_WINDOW).getClassroomSessions(CLASS_ID);

        assertEquals(SessionStatus.SCHEDULED, responses.get(0).status());
        assertEquals(SessionStatus.ACTIVE, responses.get(1).status());
        assertEquals(SessionStatus.INACTIVE, responses.get(2).status());
        assertEquals(SessionStatus.INACTIVE, responses.get(3).status());
    }

    @Test
    void ownerTeacherCanStartSession() {
        AttendanceSessionResponse response = serviceAt(NOW_INSIDE_WINDOW)
                .createSession(new AttendanceSessionRequest(CLASS_ID, TODAY, SESSION_START, SESSION_END, TEACHER_ID));

        assertEquals(SessionStatus.ACTIVE, response.status());
        assertEquals(CLASS_ID, response.classId());
        verify(sessionRepository).save(any(AttendanceSession.class));
    }

    @Test
    void studentCannotStartSession() {
        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW)
                        .createSession(new AttendanceSessionRequest(CLASS_ID, TODAY, SESSION_START, SESSION_END, STUDENT_ID)));

        assertEquals("User must have role TEACHER", exception.getMessage());
        verify(sessionRepository, never()).save(any(AttendanceSession.class));
    }

    @Test
    void otherTeacherCannotStartSession() {
        User otherTeacher = mockTeacher(OTHER_TEACHER_ID);
        when(userRepository.findById(OTHER_TEACHER_ID)).thenReturn(Optional.of(otherTeacher));

        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW)
                        .createSession(new AttendanceSessionRequest(CLASS_ID, TODAY, SESSION_START, SESSION_END, OTHER_TEACHER_ID)));

        assertEquals("Only the classroom teacher can start attendance for this classroom", exception.getMessage());
        verify(sessionRepository, never()).save(any(AttendanceSession.class));
    }

    @Test
    void ownerTeacherCanEndSession() {
        AttendanceSession session = new AttendanceSession(classroom, TODAY, SESSION_START, SESSION_END);
        when(sessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));

        AttendanceSessionResponse response = serviceAt(NOW_INSIDE_WINDOW).stopSession(SESSION_ID, TEACHER_ID);

        assertEquals(SessionStatus.INACTIVE, response.status());
        assertEquals(SessionStatus.INACTIVE, session.getStatus());
    }

    @Test
    void endingSessionIsIdempotent() {
        AttendanceSession session = new AttendanceSession(classroom, TODAY, SESSION_START, SESSION_END);
        session.stop();
        when(sessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));

        AttendanceSessionResponse response = serviceAt(NOW_INSIDE_WINDOW).stopSession(SESSION_ID, TEACHER_ID);

        assertEquals(SessionStatus.INACTIVE, response.status());
    }

    @Test
    void otherTeacherCannotEndSession() {
        AttendanceSession session = new AttendanceSession(classroom, TODAY, SESSION_START, SESSION_END);
        when(sessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        User otherTeacher = mockTeacher(OTHER_TEACHER_ID);
        when(userRepository.findById(OTHER_TEACHER_ID)).thenReturn(Optional.of(otherTeacher));

        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).stopSession(SESSION_ID, OTHER_TEACHER_ID));

        assertEquals("Only the classroom teacher can end this attendance session", exception.getMessage());
        assertEquals(SessionStatus.ACTIVE, session.getStatus());
    }

    @Test
    void studentCannotEndSession() {
        AttendanceSession session = new AttendanceSession(classroom, TODAY, SESSION_START, SESSION_END);
        when(sessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));

        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).stopSession(SESSION_ID, STUDENT_ID));

        assertEquals("User must have role TEACHER", exception.getMessage());
        assertEquals(SessionStatus.ACTIVE, session.getStatus());
    }

    @Test
    void endedSessionCannotBeCheckedInAfterwards() {
        AttendanceSession session = openSession(SESSION_START, SESSION_END);
        when(sessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        AttendanceService service = serviceAt(NOW_INSIDE_WINDOW);
        service.stopSession(SESSION_ID, TEACHER_ID);
        // 结束签到后数据库中已不存在 ACTIVE 场次
        when(sessionRepository.findCandidatesForUpdate(CLASS_ID, SessionStatus.ACTIVE, TODAY))
                .thenReturn(List.of());

        assertThrows(ConflictException.class, () -> service.checkIn(CLASS_ID, STUDENT_ID));
        verify(recordRepository, never()).save(any(AttendanceRecord.class));
    }

    private User mockTeacher(Long id) {
        User result = mock(User.class);
        when(result.getId()).thenReturn(id);
        when(result.getRole()).thenReturn(Role.TEACHER);
        return result;
    }

    private AttendanceSession openSession(LocalTime start, LocalTime end) {
        AttendanceSession session = new AttendanceSession(classroom, TODAY, start, end);
        when(sessionRepository.findCandidatesForUpdate(CLASS_ID, SessionStatus.ACTIVE, TODAY))
                .thenReturn(List.of(session));
        return session;
    }

    private AttendanceSession mockedSession(Long id, LocalTime start, LocalTime end) {
        AttendanceSession session = mock(AttendanceSession.class);
        when(session.getId()).thenReturn(id);
        when(session.getClassroom()).thenReturn(classroom);
        when(session.getDate()).thenReturn(TODAY);
        when(session.getStartTime()).thenReturn(start);
        when(session.getEndTime()).thenReturn(end);
        when(session.getStatus()).thenReturn(SessionStatus.ACTIVE);
        return session;
    }

    private AttendanceService serviceAt(String utcInstant) {
        Clock clock = Clock.fixed(Instant.parse(utcInstant), BEIJING);
        return new AttendanceService(sessionRepository, recordRepository, classroomRepository,
                membershipRepository, userRepository, clock);
    }
}
