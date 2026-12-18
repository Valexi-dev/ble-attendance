package com.example.ble_attendance_backend.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ble_attendance_backend.auth.AuthSession;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.RestExceptionHandler;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import com.example.ble_attendance_backend.service.ClassroomService;
import com.example.ble_attendance_backend.service.UserService;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * 退班 / 删除班级接口的回归测试：不启动 Spring 容器、不连数据库。
 *
 * <p>使用真实的 AuthController + ClassroomController + ClassroomService + UserService，
 * Repository 由 Mockito 模拟，因此登录会话绑定、401/403/404/204 判定、删除顺序都走真实代码路径。</p>
 */
class ClassroomRemovalApiTest {

    private static final String PASSWORD = "password123";
    private static final Long CLASS_ID = 10L;
    private static final Long STUDENT_ID = 100L;
    private static final Long TEACHER_ID = 1L;
    private static final Long OTHER_TEACHER_ID = 2L;

    private final Map<Long, User> users = new HashMap<>();

    private UserRepository userRepository;
    private ClassroomRepository classroomRepository;
    private ClassroomMembershipRepository membershipRepository;
    private AttendanceRecordRepository recordRepository;
    private AttendanceSessionRepository sessionRepository;
    private MockMvc mockMvc;
    private Classroom classroom;
    private User student;
    private User teacher;
    private User otherTeacher;

    @BeforeEach
    void setUp() {
        users.clear();
        userRepository = mock(UserRepository.class);
        classroomRepository = mock(ClassroomRepository.class);
        membershipRepository = mock(ClassroomMembershipRepository.class);
        recordRepository = mock(AttendanceRecordRepository.class);
        sessionRepository = mock(AttendanceSessionRepository.class);

        student = registerUser(100L, "student1@gmail.com", Role.STUDENT);
        teacher = registerUser(1L, "teacher1@gmail.com", Role.TEACHER);
        otherTeacher = registerUser(2L, "teacher2@gmail.com", Role.TEACHER);

        when(userRepository.findById(anyLong()))
                .thenAnswer(invocation -> Optional.ofNullable(users.get(invocation.getArgument(0))));
        when(userRepository.findByEmailIgnoreCase(anyString())).thenAnswer(invocation -> {
            String email = invocation.getArgument(0);
            return users.values().stream()
                    .filter(user -> user.getEmail().equalsIgnoreCase(email))
                    .findFirst();
        });

        classroom = mock(Classroom.class);
        when(classroom.getId()).thenReturn(CLASS_ID);
        when(classroom.getName()).thenReturn("Math 101");
        when(classroom.getCode()).thenReturn("ABC234");
        when(classroom.getTeacher()).thenReturn(teacher);
        when(classroom.getCreatedAt()).thenReturn(Instant.parse("2026-01-01T00:00:00Z"));
        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.of(classroom));
        when(classroomRepository.findByIdForUpdate(CLASS_ID)).thenReturn(Optional.of(classroom));
        when(membershipRepository.countByClassroom(classroom)).thenReturn(1L);

        UserService userService = new UserService(userRepository);
        ClassroomService classroomService = new ClassroomService(classroomRepository, membershipRepository,
                recordRepository, sessionRepository, userService);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AuthController(userService), new ClassroomController(classroomService))
                .setControllerAdvice(new RestExceptionHandler())
                .build();
    }

    @Test
    void loginBindsAccountToSessionSoLeaveUsesServerSideIdentity() throws Exception {
        when(membershipRepository.deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(1);

        MockHttpSession session = loginAs("student1@gmail.com");
        assertEquals(STUDENT_ID, session.getAttribute(AuthSession.USER_ID));

        mockMvc.perform(delete("/api/classrooms/{classId}/membership", CLASS_ID).session(session))
                .andExpect(status().isNoContent());

        verify(membershipRepository).deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID);
        // 退班只删成员关系，历史考勤记录与场次必须保留
        verify(recordRepository, never()).deleteByClassroomId(anyLong());
        verify(sessionRepository, never()).deleteByClassroomId(anyLong());
    }

    @Test
    void removalEndpointsRejectRequestsWithoutLogin() throws Exception {
        mockMvc.perform(delete("/api/classrooms/{classId}/membership", CLASS_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(delete("/api/classrooms/{classId}", CLASS_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verify(membershipRepository, never()).deleteByClassroomIdAndStudentId(anyLong(), anyLong());
        verify(classroomRepository, never()).deleteClassroomById(anyLong());
    }

    @Test
    void teacherCannotUseLeaveEndpoint() throws Exception {
        MockHttpSession session = loginAs("teacher1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}/membership", CLASS_ID).session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(membershipRepository, never()).deleteByClassroomIdAndStudentId(anyLong(), anyLong());
    }

    @Test
    void studentCannotDeleteClassroom() throws Exception {
        MockHttpSession session = loginAs("student1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}", CLASS_ID).session(session))
                .andExpect(status().isForbidden());

        verify(recordRepository, never()).deleteByClassroomId(anyLong());
        verify(classroomRepository, never()).deleteClassroomById(anyLong());
    }

    @Test
    void leavingWithoutMembershipReturnsNotFoundAndWritesNothing() throws Exception {
        when(membershipRepository.deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(0);
        MockHttpSession session = loginAs("student1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}/membership", CLASS_ID).session(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        verify(membershipRepository).deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID);
    }

    @Test
    void secondConcurrentLeaveReturnsNotFoundInsteadOfServerError() throws Exception {
        // 两个独立会话（同一学生两次登录）同时退班：条件删除只有一笔能删到行，另一笔删除 0 行映射 404
        when(membershipRepository.deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(1, 0);
        MockHttpSession firstSession = loginAs("student1@gmail.com");
        MockHttpSession secondSession = loginAs("student1@gmail.com");
        assertEquals(STUDENT_ID, secondSession.getAttribute(AuthSession.USER_ID));

        mockMvc.perform(delete("/api/classrooms/{classId}/membership", CLASS_ID).session(firstSession))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/classrooms/{classId}/membership", CLASS_ID).session(secondSession))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        verify(membershipRepository, times(2)).deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID);
        verify(recordRepository, never()).deleteByClassroomId(anyLong());
        verify(sessionRepository, never()).deleteByClassroomId(anyLong());
    }

    @Test
    void leavingUnknownClassroomReturnsNotFound() throws Exception {
        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.empty());
        MockHttpSession session = loginAs("student1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}/membership", CLASS_ID).session(session))
                .andExpect(status().isNotFound());
    }

    @Test
    void ownerDeletesClassroomInForeignKeySafeOrder() throws Exception {
        MockHttpSession session = loginAs("teacher1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}", CLASS_ID).session(session))
                .andExpect(status().isNoContent());

        InOrder inOrder = inOrder(recordRepository, sessionRepository, membershipRepository, classroomRepository);
        inOrder.verify(recordRepository).deleteByClassroomId(CLASS_ID);
        inOrder.verify(sessionRepository).deleteByClassroomId(CLASS_ID);
        inOrder.verify(membershipRepository).deleteByClassroomId(CLASS_ID);
        inOrder.verify(classroomRepository).deleteClassroomById(CLASS_ID);

        // 删除班级不应删除任何用户账号
        verify(userRepository, never()).deleteById(anyLong());
        verify(userRepository, never()).delete(any(User.class));
    }

    @Test
    void otherTeacherCannotDeleteClassroomAndDataStaysIntact() throws Exception {
        MockHttpSession session = loginAs("teacher2@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}", CLASS_ID).session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(recordRepository, never()).deleteByClassroomId(anyLong());
        verify(sessionRepository, never()).deleteByClassroomId(anyLong());
        verify(membershipRepository, never()).deleteByClassroomId(anyLong());
        verify(classroomRepository, never()).deleteClassroomById(anyLong());
    }

    @Test
    void deletingUnknownClassroomReturnsNotFound() throws Exception {
        when(classroomRepository.findByIdForUpdate(CLASS_ID)).thenReturn(Optional.empty());
        MockHttpSession session = loginAs("teacher1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}", CLASS_ID).session(session))
                .andExpect(status().isNotFound());

        verify(recordRepository, never()).deleteByClassroomId(anyLong());
    }

    @Test
    void studentCanRejoinAfterLeavingAndHistoryIsNeverDeleted() throws Exception {
        when(membershipRepository.deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(1);
        MockHttpSession session = loginAs("student1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}/membership", CLASS_ID).session(session))
                .andExpect(status().isNoContent());

        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(false);
        when(classroomRepository.findByCodeIgnoreCase("ABC234")).thenReturn(Optional.of(classroom));
        // 该班允许自由入班（Mockito 对未 stub 的 Boolean 返回 false，重入用例必须明确开启）
        when(classroom.getJoinOpen()).thenReturn(true);

        mockMvc.perform(post("/api/classrooms/join")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":100,\"code\":\"ABC234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.classId").value(CLASS_ID));

        verify(membershipRepository).save(any(ClassroomMembership.class));
        verify(recordRepository, never()).deleteByClassroomId(anyLong());
    }

    private MockHttpSession loginAs(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private User registerUser(Long id, String email, Role role) {
        User user = new User(email, PASSWORD, role);
        ReflectionTestUtils.setField(user, "id", id);
        users.put(id, user);
        return user;
    }
}
