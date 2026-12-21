// 文件作用：退班 / 删除班级接口回归测试——验证登录会话绑定、匿名/角色/归属权限（401/403/404/204）、退班只删成员关系保留历史、删班按外键顺序清理且不删用户。
// 测试方式：MockMvc standalone 装配真实 AuthController + ClassroomController + ClassroomService + UserService + RestExceptionHandler，Repository 用 Mockito。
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

// setUp：注册教师/其他教师/学生测试用户；mock 班级实体与仓库；构造仅含 5 个仓库的 ClassroomService（扩展仓库为 null，删班跳过扩展表清理）。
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

// 场景：学生登录后 session 绑定 AUTH_USER_ID=学生 id；退班只调用成员关系条件删除（返回 1 行 -> 204），不删除考勤记录与场次。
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

// 场景：未登录调用退班与删班 -> 均 401，且不执行任何删除。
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

// 场景：教师调用学生退班接口 -> 403（仅学生可退班）。
    @Test
    void teacherCannotUseLeaveEndpoint() throws Exception {
        MockHttpSession session = loginAs("teacher1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}/membership", CLASS_ID).session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(membershipRepository, never()).deleteByClassroomIdAndStudentId(anyLong(), anyLong());
    }

// 场景：学生调用删班接口 -> 403，不删除任何数据。
    @Test
    void studentCannotDeleteClassroom() throws Exception {
        MockHttpSession session = loginAs("student1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}", CLASS_ID).session(session))
                .andExpect(status().isForbidden());

        verify(recordRepository, never()).deleteByClassroomId(anyLong());
        verify(classroomRepository, never()).deleteClassroomById(anyLong());
    }

// 场景：学生退一个自己不在的班（条件删除返回 0 行）-> 404。
    @Test
    void leavingWithoutMembershipReturnsNotFoundAndWritesNothing() throws Exception {
        when(membershipRepository.deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(0);
        MockHttpSession session = loginAs("student1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}/membership", CLASS_ID).session(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        verify(membershipRepository).deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID);
    }

// 场景：同一学生两个会话并发退班——第一次删到 1 行 204，第二次删 0 行 404（不抛 500），历史数据不被删除。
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

// 场景：退不存在班级 -> 404。
    @Test
    void leavingUnknownClassroomReturnsNotFound() throws Exception {
        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.empty());
        MockHttpSession session = loginAs("student1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}/membership", CLASS_ID).session(session))
                .andExpect(status().isNotFound());
    }

// 场景：任课教师删班 -> 204，用 Mockito InOrder 断言清理顺序：考勤记录 -> 场次 -> 成员 -> 班级；且从不删除任何用户账号。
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

// 场景：其他教师删班 -> 403，所有数据保持完整（不调用任何删除方法）。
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

// 场景：删不存在的班级（加锁查询为空）-> 404，不触发子表删除。
    @Test
    void deletingUnknownClassroomReturnsNotFound() throws Exception {
        when(classroomRepository.findByIdForUpdate(CLASS_ID)).thenReturn(Optional.empty());
        MockHttpSession session = loginAs("teacher1@gmail.com");

        mockMvc.perform(delete("/api/classrooms/{classId}", CLASS_ID).session(session))
                .andExpect(status().isNotFound());

        verify(recordRepository, never()).deleteByClassroomId(anyLong());
    }

// 场景：学生退班后凭邀请码重新入班成功（返回班级），验证退班不会删除历史考勤记录；显式 stub joinOpen=true 避免 Mockito 默认 false。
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

// 测试辅助：loginAs 调用真实登录接口并取回服务端创建的 MockHttpSession；registerUser 反射设置 id 并放入内存用户表。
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
