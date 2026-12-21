// 文件作用：按班签到与发起/结束场次的回归测试——覆盖开课后入班成员首次签到补建记录、重复签到幂等、无场次/时间窗外/已结束/非成员/角色错误拒绝、多场重叠取最新场、场次列表三态、教师发起/结束场次权限与幂等。
// 测试方式：Mockito 仓库 + 固定北京时间时钟（NOW_INSIDE_WINDOW=2026-12-13 22:27），直接调用真实 AttendanceService。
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

// setUp：mock 班级/教师/学生实体与仓库默认行为；考勤记录加锁查询默认返回空（模拟新成员尚无记录）。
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

// 场景：场次进行中，成员尚无考勤记录（开课后加入）-> checkIn 自动补建记录并保存 PRESENT，返回场次/班级/日期时间字段正确；断言查询了本班当天 ACTIVE 候选场次。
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

// 场景：已有 PRESENT 记录时重复签到两次 -> 均返回 PRESENT 且不调用 save（幂等）。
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

// 场景：班级当前无 ACTIVE 候选场次 -> ConflictException "No attendance session is currently open for this classroom"。
    @Test
    void rejectsWhenClassHasNoOpenSession() {
        ConflictException exception = assertThrows(ConflictException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));

        assertEquals("No attendance session is currently open for this classroom", exception.getMessage());
    }

// 场景：只查询当前班级的候选场次，不会去查询其他班级（验证隔离性）。
    @Test
    void ignoresSessionsBelongingToOtherClasses() {
        assertThrows(ConflictException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));

        verify(sessionRepository).findCandidatesForUpdate(CLASS_ID, SessionStatus.ACTIVE, TODAY);
        verify(sessionRepository, never()).findCandidatesForUpdate(OTHER_CLASS_ID, SessionStatus.ACTIVE, TODAY);
    }

// 场景：开始前 1 秒（北京时间 21:59:59）签到 -> 冲突拒绝。
    @Test
    void rejectsBeforeSessionStarts() {
        openSession(SESSION_START, SESSION_END);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> serviceAt("2026-12-13T13:59:59Z").checkIn(CLASS_ID, STUDENT_ID));

        assertEquals("No attendance session is currently open for this classroom", exception.getMessage());
    }

// 场景：恰好结束时刻 23:00 签到 -> 冲突拒绝（结束端点开区间）。
    @Test
    void rejectsAtExactEndInstant() {
        openSession(SESSION_START, SESSION_END);

        assertThrows(ConflictException.class,
                () -> serviceAt("2026-12-13T15:00:00Z").checkIn(CLASS_ID, STUDENT_ID));
    }

// 场景：时间窗内但教师已结束（stop）场次 -> 冲突拒绝。
    @Test
    void rejectsAfterTeacherEndedSession() {
        AttendanceSession session = openSession(SESSION_START, SESSION_END);
        session.stop();

        assertThrows(ConflictException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));
    }

// 场景：非班级成员签到 -> 404 "Student is not a member of this classroom"。
    @Test
    void rejectsNonMemberOfTheClass() {
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(false);
        openSession(SESSION_START, SESSION_END);

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));

        assertEquals("Student is not a member of this classroom", exception.getMessage());
    }

// 场景：用户角色为 TEACHER -> 400 "User must have role STUDENT"。
    @Test
    void rejectsUserWithoutStudentRole() {
        when(student.getRole()).thenReturn(Role.TEACHER);
        openSession(SESSION_START, SESSION_END);

        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));

        assertEquals("User must have role STUDENT", exception.getMessage());
    }

// 场景：班级不存在 -> 404。
    @Test
    void rejectsUnknownClassroom() {
        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).checkIn(CLASS_ID, STUDENT_ID));
    }

// 场景：两个重叠场次（仓库按最新在前返回）-> 选中 id=21 的最新场次，只对其记录加锁查询。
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

// 场景：场次列表状态计算——未来场次 SCHEDULED、当前窗口内 ACTIVE、已过结束时间 INACTIVE、教师已结束 INACTIVE。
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

// 场景：任课教师发起场次成功（状态 ACTIVE，保存场次）。
    @Test
    void ownerTeacherCanStartSession() {
        AttendanceSessionResponse response = serviceAt(NOW_INSIDE_WINDOW)
                .createSession(new AttendanceSessionRequest(CLASS_ID, TODAY, SESSION_START, SESSION_END, TEACHER_ID));

        assertEquals(SessionStatus.ACTIVE, response.status());
        assertEquals(CLASS_ID, response.classId());
        verify(sessionRepository).save(any(AttendanceSession.class));
    }

// 场景：学生尝试发起场次 -> 400 "User must have role TEACHER"，不保存。
    @Test
    void studentCannotStartSession() {
        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW)
                        .createSession(new AttendanceSessionRequest(CLASS_ID, TODAY, SESSION_START, SESSION_END, STUDENT_ID)));

        assertEquals("User must have role TEACHER", exception.getMessage());
        verify(sessionRepository, never()).save(any(AttendanceSession.class));
    }

// 场景：其他教师尝试为别人班级发起场次 -> 400 "Only the classroom teacher can start attendance for this classroom"。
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

// 场景：任课教师结束场次 -> 返回与实体状态均为 INACTIVE。
    @Test
    void ownerTeacherCanEndSession() {
        AttendanceSession session = new AttendanceSession(classroom, TODAY, SESSION_START, SESSION_END);
        when(sessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));

        AttendanceSessionResponse response = serviceAt(NOW_INSIDE_WINDOW).stopSession(SESSION_ID, TEACHER_ID);

        assertEquals(SessionStatus.INACTIVE, response.status());
        assertEquals(SessionStatus.INACTIVE, session.getStatus());
    }

// 场景：重复结束已结束场次保持幂等（仍返回 INACTIVE）。
    @Test
    void endingSessionIsIdempotent() {
        AttendanceSession session = new AttendanceSession(classroom, TODAY, SESSION_START, SESSION_END);
        session.stop();
        when(sessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));

        AttendanceSessionResponse response = serviceAt(NOW_INSIDE_WINDOW).stopSession(SESSION_ID, TEACHER_ID);

        assertEquals(SessionStatus.INACTIVE, response.status());
    }

// 场景：其他教师结束场次被拒（400），场次保持 ACTIVE。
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

// 场景：学生结束场次被拒（400 "User must have role TEACHER"），场次保持 ACTIVE。
    @Test
    void studentCannotEndSession() {
        AttendanceSession session = new AttendanceSession(classroom, TODAY, SESSION_START, SESSION_END);
        when(sessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));

        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> serviceAt(NOW_INSIDE_WINDOW).stopSession(SESSION_ID, STUDENT_ID));

        assertEquals("User must have role TEACHER", exception.getMessage());
        assertEquals(SessionStatus.ACTIVE, session.getStatus());
    }

// 场景：结束签到后该班不再有 ACTIVE 候选场次 -> 学生再签到冲突拒绝且不保存记录。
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

// 测试辅助：mockTeacher 构造 mock 教师；openSession 创建并 stub 候选场次；mockedSession 构造指定 id/时间的 mock 场次；serviceAt 用固定时钟构造服务。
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
