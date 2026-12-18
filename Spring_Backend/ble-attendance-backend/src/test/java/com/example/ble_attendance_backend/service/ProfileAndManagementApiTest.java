package com.example.ble_attendance_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ble_attendance_backend.controller.AuthController;
import com.example.ble_attendance_backend.controller.ClassroomController;
import com.example.ble_attendance_backend.controller.UserController;
import com.example.ble_attendance_backend.dto.ChangePasswordRequest;
import com.example.ble_attendance_backend.dto.ClassroomResponse;
import com.example.ble_attendance_backend.dto.ProfileResponse;
import com.example.ble_attendance_backend.dto.RandomRollCallResponse;
import com.example.ble_attendance_backend.dto.UpdateProfileRequest;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.BadRequestException;
import com.example.ble_attendance_backend.exception.ForbiddenException;
import com.example.ble_attendance_backend.exception.ResourceNotFoundException;
import com.example.ble_attendance_backend.exception.RestExceptionHandler;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.LeaveRequestRepository;
import com.example.ble_attendance_backend.repository.MakeupAppealRepository;
import com.example.ble_attendance_backend.repository.QrTokenRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

class ProfileAndManagementApiTest {
    private static final Long TEACHER_ID = 1L;
    private static final Long OTHER_TEACHER_ID = 2L;
    private static final Long STUDENT_ID = 100L;
    private static final Long CLASS_ID = 10L;

    private final Map<Long, User> users = new HashMap<>();
    private UserRepository userRepository;
    private ClassroomRepository classroomRepository;
    private ClassroomMembershipRepository membershipRepository;
    private AttendanceRecordRepository recordRepository;
    private Classroom classroom;
    private MockMvc mockMvc;
    private ClassroomManagementService managementService;
    private UserService userService;

    @BeforeEach
    void setUp() {
        users.clear();
        User teacher = register(1L, "teacher1@gmail.com", Role.TEACHER);
        register(2L, "teacher2@gmail.com", Role.TEACHER);
        register(100L, "student1@gmail.com", Role.STUDENT);

        userRepository = mock(UserRepository.class);
        classroomRepository = mock(ClassroomRepository.class);
        membershipRepository = mock(ClassroomMembershipRepository.class);
        recordRepository = mock(AttendanceRecordRepository.class);
        AttendanceSessionRepository sessionRepository = mock(AttendanceSessionRepository.class);
        LeaveRequestRepository leaveRepository = mock(LeaveRequestRepository.class);
        MakeupAppealRepository appealRepository = mock(MakeupAppealRepository.class);
        QrTokenRepository qrRepository = mock(QrTokenRepository.class);

        when(userRepository.findById(anyLong()))
                .thenAnswer(invocation -> Optional.ofNullable(users.get(invocation.getArgument(0))));
        when(userRepository.findByEmailIgnoreCase(any()))
                .thenAnswer(invocation -> users.values().stream()
                        .filter(u -> u.getEmail().equalsIgnoreCase(invocation.getArgument(0))).findFirst());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(classroomRepository.countByTeacherId(TEACHER_ID)).thenReturn(2L);
        when(classroomRepository.save(any(Classroom.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(classroomRepository.saveAndFlush(any(Classroom.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(classroomRepository.findByCodeIgnoreCase(any())).thenReturn(Optional.empty());

        classroom = new Classroom("Math 101", "ABC234", teacher);
        ReflectionTestUtils.setField(classroom, "id", CLASS_ID);
        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.of(classroom));
        when(membershipRepository.countByClassroom(classroom)).thenReturn(1L);

        userService = new UserService(userRepository, classroomRepository, membershipRepository);
        ClassroomService classroomService = new ClassroomService(classroomRepository, membershipRepository,
                recordRepository, sessionRepository, userService, leaveRepository, appealRepository, qrRepository);
        managementService = new ClassroomManagementService(classroomRepository, membershipRepository,
                recordRepository, userRepository, classroomService);

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new AuthController(userService),
                        new UserController(userService),
                        new ClassroomController(classroomService, managementService, null, null, null))
                .setControllerAdvice(new RestExceptionHandler())
                .setValidator(validator)
                .build();
    }

    private User register(Long id, String email, Role role) {
        User user = new User(email, "password123", role);
        ReflectionTestUtils.setField(user, "id", id);
        users.put(id, user);
        return user;
    }

    private MockHttpSession loginAs(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk()).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test
    void profileRequiresLoginAndUpdatesWithSessionIdentityAndClassCount() throws Exception {
        mockMvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());

        MockHttpSession session = loginAs("teacher1@gmail.com");
        mockMvc.perform(get("/api/users/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.classCount").value(2))
                .andExpect(jsonPath("$.email").value("teacher1@gmail.com"));

        mockMvc.perform(put("/api/users/me").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"王老师\",\"avatar\":\"panda\",\"studentNo\":\"T001\",\"major\":\"计算机\",\"adminClass\":\"计科1班\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("王老师"))
                .andExpect(jsonPath("$.avatar").value("panda"))
                .andExpect(jsonPath("$.studentNo").value("T001"));
    }

    @Test
    void passwordChangeVerifiesOldPassword() throws Exception {
        MockHttpSession session = loginAs("student1@gmail.com");
        mockMvc.perform(put("/api/users/me/password").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"wrong\",\"newPassword\":\"newpass123\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/users/me/password").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"password123\",\"newPassword\":\"newpass123\"}"))
                .andExpect(status().isNoContent());
        assertEquals("newpass123", users.get(STUDENT_ID).getPassword());
        assertThrows(BadRequestException.class,
                () -> userService.changePassword(STUDENT_ID, new ChangePasswordRequest("wrong", "newpass456")));
    }

    @Test
    void memberManagementPermissionsAndBehavior() {
        User student = users.get(STUDENT_ID);
        ClassroomMembership membership = new ClassroomMembership(classroom, student);
        ReflectionTestUtils.setField(membership, "joinedAt", Instant.parse("2026-01-01T00:00:00Z"));
        when(membershipRepository.findByClassroomIdOrderByJoinedAtAsc(CLASS_ID)).thenReturn(List.of(membership));

        List<?> members = managementService.getMembers(CLASS_ID, TEACHER_ID, "student");
        assertEquals(1, members.size());
        assertThrows(ForbiddenException.class, () -> managementService.getMembers(CLASS_ID, OTHER_TEACHER_ID, null));
        assertThrows(ForbiddenException.class, () -> managementService.getMembers(CLASS_ID, STUDENT_ID, null));

        when(membershipRepository.deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(1);
        managementService.removeMember(CLASS_ID, STUDENT_ID, TEACHER_ID);
        verify(recordRepository, never()).deleteByClassroomId(anyLong());
        when(membershipRepository.deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(0);
        assertThrows(ResourceNotFoundException.class,
                () -> managementService.removeMember(CLASS_ID, STUDENT_ID, TEACHER_ID));

        managementService.renameClassroom(CLASS_ID, TEACHER_ID, "  New Name ");
        assertEquals("New Name", classroom.getName());
        managementService.updateJoinOpen(CLASS_ID, TEACHER_ID, false);
        assertEquals(false, classroom.getJoinOpen());
        managementService.updateJoinOpen(CLASS_ID, TEACHER_ID, true);
        assertEquals(true, classroom.getJoinOpen());

        ClassroomResponse reset = managementService.resetCode(CLASS_ID, TEACHER_ID);
        assertEquals(6, reset.code().length());
        assertTrue(reset.code().matches("[A-Z0-9]{6}"));
        verify(classroomRepository).saveAndFlush(classroom);
    }

    @Test
    void closedClassroomRejectsJoinAndRandomRollCallHandlesEmptyClass() {
        classroom.setJoinOpen(false);
        User student = users.get(STUDENT_ID);
        when(classroomRepository.findByCodeIgnoreCase("ABC234")).thenReturn(Optional.of(classroom));
        ClassroomService classroomService = new ClassroomService(classroomRepository, membershipRepository,
                recordRepository, mock(AttendanceSessionRepository.class), userService, null, null, null);
        assertThrows(ForbiddenException.class, () -> classroomService.joinClassroom(STUDENT_ID, "ABC234"));

        when(membershipRepository.findByClassroomIdOrderByJoinedAtAsc(CLASS_ID)).thenReturn(List.of());
        assertThrows(ResourceNotFoundException.class,
                () -> managementService.randomRollCall(CLASS_ID, TEACHER_ID));

        ClassroomMembership membership = new ClassroomMembership(classroom, student);
        when(membershipRepository.findByClassroomIdOrderByJoinedAtAsc(CLASS_ID)).thenReturn(List.of(membership));
        RandomRollCallResponse picked = managementService.randomRollCall(CLASS_ID, TEACHER_ID);
        assertEquals(STUDENT_ID, picked.studentId());
    }

    @Test
    void newManagementEndpointsRequireSessionAndOwnership() throws Exception {
        mockMvc.perform(get("/api/classrooms/{classId}/members", CLASS_ID)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/classrooms/{classId}/reset-code", CLASS_ID)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/classrooms/{classId}/random-student", CLASS_ID)).andExpect(status().isUnauthorized());

        MockHttpSession studentSession = loginAs("student1@gmail.com");
        mockMvc.perform(get("/api/classrooms/{classId}/members", CLASS_ID).session(studentSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/classrooms/{classId}/reset-code", CLASS_ID).session(studentSession))
                .andExpect(status().isForbidden());

        MockHttpSession otherTeacherSession = loginAs("teacher2@gmail.com");
        mockMvc.perform(post("/api/classrooms/{classId}/reset-code", CLASS_ID).session(otherTeacherSession))
                .andExpect(status().isForbidden());

        MockHttpSession ownerSession = loginAs("teacher1@gmail.com");
        mockMvc.perform(post("/api/classrooms/{classId}/reset-code", CLASS_ID).session(ownerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").exists());
    }

    private void assertTrue(boolean condition) {
        org.junit.jupiter.api.Assertions.assertTrue(condition);
    }
}
