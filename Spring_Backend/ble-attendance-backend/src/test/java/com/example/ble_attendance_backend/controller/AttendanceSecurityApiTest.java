package com.example.ble_attendance_backend.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ble_attendance_backend.auth.AuthSession;
import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.RestExceptionHandler;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.LeaveRequestRepository;
import com.example.ble_attendance_backend.repository.QrTokenRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import com.example.ble_attendance_backend.service.AttendanceService;
import com.example.ble_attendance_backend.service.ExcelExportService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 考勤接口会话鉴权回归：学生不得读取全班明细，手工更正只在任课教师事务内完成。 */
class AttendanceSecurityApiTest {
    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-13T14:27:00Z"), BEIJING);
    private static final Long CLASS_ID = 10L;
    private static final Long TEACHER_ID = 1L;
    private static final Long OTHER_TEACHER_ID = 2L;
    private static final Long STUDENT_ID = 100L;
    private static final Long SESSION_ID = 30L;

    private User teacher;
    private User otherTeacher;
    private User student;
    private Classroom classroom;
    private AttendanceSession session;
    private AttendanceRecord record;
    private AttendanceRecordRepository recordRepository;
    private AttendanceService attendanceService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        teacher = user(TEACHER_ID, "teacher1@gmail.com", Role.TEACHER, "Teacher");
        otherTeacher = user(OTHER_TEACHER_ID, "teacher2@gmail.com", Role.TEACHER, "Other");
        student = user(STUDENT_ID, "student1@gmail.com", Role.STUDENT, "Student");
        classroom = new Classroom("Math", "ABC234", teacher);
        ReflectionTestUtils.setField(classroom, "id", CLASS_ID);
        session = new AttendanceSession(classroom, LocalDate.of(2026, 12, 13),
                LocalTime.of(22, 0), LocalTime.of(23, 0));
        ReflectionTestUtils.setField(session, "id", SESSION_ID);
        record = new AttendanceRecord(session, student);

        AttendanceSessionRepository sessionRepository = mock(AttendanceSessionRepository.class);
        recordRepository = mock(AttendanceRecordRepository.class);
        ClassroomRepository classroomRepository = mock(ClassroomRepository.class);
        ClassroomMembershipRepository membershipRepository = mock(ClassroomMembershipRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        LeaveRequestRepository leaveRepository = mock(LeaveRequestRepository.class);
        QrTokenRepository qrRepository = mock(QrTokenRepository.class);
        ExcelExportService excelExportService = mock(ExcelExportService.class);

        when(userRepository.findById(TEACHER_ID)).thenReturn(Optional.of(teacher));
        when(userRepository.findById(OTHER_TEACHER_ID)).thenReturn(Optional.of(otherTeacher));
        when(userRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(recordRepository.findBySessionIdOrderByStudentId(SESSION_ID)).thenReturn(List.of(record));
        when(recordRepository.findBySessionIdAndStudentId(SESSION_ID, STUDENT_ID)).thenReturn(Optional.of(record));
        when(recordRepository.save(any(AttendanceRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.of(classroom));
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(true);

        attendanceService = new AttendanceService(sessionRepository, recordRepository, classroomRepository,
                membershipRepository, userRepository, CLOCK, leaveRepository, qrRepository);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AttendanceController(attendanceService, excelExportService))
                .setControllerAdvice(new RestExceptionHandler())
                .build();
    }

    private User user(Long id, String email, Role role, String name) {
        User user = new User(email, "password123", role);
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "name", name);
        return user;
    }

    private MockHttpSession sessionFor(Long userId) {
        MockHttpSession session = new MockHttpSession();
        if (userId != null) {
            session.setAttribute(AuthSession.USER_ID, userId);
        }
        return session;
    }

    @Test
    void recordsEndpointOnlyAllowsOwnerTeacherAndShowsPendingForOngoingUnsigned() throws Exception {
        mockMvc.perform(get("/api/attendance/sessions/{sid}/records", SESSION_ID))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/attendance/sessions/{sid}/records", SESSION_ID)
                        .session(sessionFor(STUDENT_ID)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/attendance/sessions/{sid}/records", SESSION_ID)
                        .session(sessionFor(OTHER_TEACHER_ID)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/attendance/sessions/{sid}/records", SESSION_ID)
                        .session(sessionFor(TEACHER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("PENDING"));
        // 展示待签到不能修改数据库状态
        assertEquals(AttendanceStatus.ABSENT, record.getStatus());
    }

    @Test
    void teacherManualUpdateWorksForOwnerAndRejectsStudentsOtherTeachersAndAnonymous() throws Exception {
        mockMvc.perform(put("/api/attendance/sessions/{sid}/students/{uid}", SESSION_ID, STUDENT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"LEAVE\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/attendance/sessions/{sid}/students/{uid}", SESSION_ID, STUDENT_ID)
                        .session(sessionFor(STUDENT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"LEAVE\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/attendance/sessions/{sid}/students/{uid}", SESSION_ID, STUDENT_ID)
                        .session(sessionFor(OTHER_TEACHER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"LEAVE\"}"))
                .andExpect(status().isForbidden());
        verify(recordRepository, never()).save(any(AttendanceRecord.class));

        mockMvc.perform(put("/api/attendance/sessions/{sid}/students/{uid}", SESSION_ID, STUDENT_ID)
                        .session(sessionFor(TEACHER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"LEAVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LEAVE"))
                .andExpect(jsonPath("$.manuallyAdjusted").value(true))
                .andExpect(jsonPath("$.updatedBy").value(TEACHER_ID));
        assertEquals(AttendanceStatus.LEAVE, record.getStatus());
        assertTrue(record.isManuallyAdjusted());
        verify(recordRepository).save(record);
    }
}
