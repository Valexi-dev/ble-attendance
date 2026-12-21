package com.example.ble_attendance_backend.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.RestExceptionHandler;
import com.example.ble_attendance_backend.repository.UserRepository;
import com.example.ble_attendance_backend.service.UserService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * 注册/登录接口的回归测试：不启动 Spring 容器、不连数据库。
 *
 * <p>用真实的 AuthController + UserService + Bean Validation + MockMvc，Repository 用 Mockito 的内存实现，
 * 因此 201/400/404/409 的判定与邮箱规范化、跨角色去重都走真实代码路径。</p>
 */
// 文件作用：注册/登录接口回归测试——覆盖邮箱规范化与跨角色去重、邮箱/密码/角色校验边界、密码原样保存、登录 404/400 分支。
// 测试方式：真实 AuthController + UserService + Bean Validation + RestExceptionHandler，UserRepository 用 Mockito 内存列表模拟，不连数据库。
class AuthRegistrationApiTest {

    private static final String REGISTER_URL = "/api/auth/register";
    private static final String LOGIN_URL = "/api/auth/login";
    private static final String PASSWORD = "Pa55word!";

    private final List<User> storedUsers = new ArrayList<>();
    private final AtomicLong idSequence = new AtomicLong();

    private UserRepository userRepository;
    private MockMvc mockMvc;

// setUp：用内存 storedUsers 模拟邮箱忽略大小写查询与自增 id 保存；注册 LocalValidatorFactoryBean 启用 DTO 校验注解。
    @BeforeEach
    void setUp() {
        storedUsers.clear();
        idSequence.set(0);

        userRepository = mock(UserRepository.class);
        when(userRepository.findByEmailIgnoreCase(anyString())).thenAnswer(invocation -> {
            String email = invocation.getArgument(0);
            return storedUsers.stream()
                    .filter(user -> user.getEmail().equalsIgnoreCase(email))
                    .findFirst();
        });
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", idSequence.incrementAndGet());
            storedUsers.add(user);
            return user;
        });

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(new UserService(userRepository)))
                .setControllerAdvice(new RestExceptionHandler())
                .setValidator(validator)
                .build();
    }

// 场景：教师用 QQ 邮箱注册（带前后空格与大小写）-> 201，邮箱被 trim+小写化，id=1，角色 TEACHER；随后用大写邮箱登录成功。
    @Test
    void teacherRegistersWithPersonalMailboxAndCanLogin() throws Exception {
        register("  Wang.Teacher@qq.com  ", PASSWORD, "TEACHER")
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.userId").value(1))
                .andExpect(jsonPath("$.email").value("wang.teacher@qq.com"))
                .andExpect(jsonPath("$.role").value("TEACHER"));

        login("WANG.TEACHER@QQ.COM", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("wang.teacher@qq.com"))
                .andExpect(jsonPath("$.role").value("TEACHER"));
    }

// 场景：学生用学校多级域名邮箱注册 -> 201；登录邮箱带空格也能成功。
    @Test
    void studentRegistersWithCustomDomainMailboxAndCanLogin() throws Exception {
        register("li.lei@school.edu.cn", PASSWORD, "STUDENT")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("li.lei@school.edu.cn"))
                .andExpect(jsonPath("$.role").value("STUDENT"));

        login("  li.lei@school.edu.cn ", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STUDENT"));
    }

// 场景：跨角色重复邮箱（大小写+空格不同）-> 409 且 message 固定；断言未新增用户、只调用一次 save。
    @Test
    void duplicateEmailIsRejectedAcrossRolesIgnoringCaseAndSpaces() throws Exception {
        register("shared@163.com", PASSWORD, "TEACHER").andExpect(status().isCreated());

        register("  SHARED@163.com ", PASSWORD, "STUDENT")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("An account with that email already exists"))
                .andExpect(jsonPath("$.email").doesNotExist());

        assertEquals(1, storedUsers.size());
        assertEquals(Role.TEACHER, storedUsers.get(0).getRole());
        verify(userRepository, times(1)).save(any(User.class));
    }

// 场景：同角色重复邮箱 -> 409，用户数仍为 1。
    @Test
    void duplicateEmailInsideSameRoleIsRejected() throws Exception {
        register("member@qq.com", PASSWORD, "STUDENT").andExpect(status().isCreated());

        register("member@qq.com", "AnotherPass1", "STUDENT").andExpect(status().isConflict());

        assertEquals(1, storedUsers.size());
    }

// 场景：非法邮箱格式（空、缺 @、缺域名、含空格等）-> 400 且 fieldErrors.email 存在，不写库。
    @Test
    void rejectsInvalidEmailFormatsWithoutWritingData() throws Exception {
        for (String email : List.of("", "no-at-sign", "user@", "@example.com", "user name@example.com")) {
            register(email, PASSWORD, "STUDENT")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.fieldErrors.email").exists());
        }

        assertTrue(storedUsers.isEmpty());
        verify(userRepository, never()).save(any(User.class));
    }

// 场景：密码边界（空、7 位、纯空格、121 位）-> 400 且 fieldErrors.password 存在，不写库。
    @Test
    void rejectsPasswordOutsideAllowedRangeOrBlank() throws Exception {
        for (String password : List.of("", "short", "1234567", "        ", "x".repeat(121))) {
            register("learner@qq.com", password, "STUDENT")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.password").exists());
        }

        assertTrue(storedUsers.isEmpty());
    }

// 场景：缺少 role 字段 -> 400 且 fieldErrors.role 存在。
    @Test
    void rejectsMissingRole() throws Exception {
        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"norole@qq.com\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.role").exists());

        assertTrue(storedUsers.isEmpty());
    }

// 场景：role 显式 null -> 400，不写库。
    @Test
    void rejectsNullRole() throws Exception {
        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nullrole@qq.com\",\"password\":\"" + PASSWORD + "\",\"role\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        assertTrue(storedUsers.isEmpty());
        verify(userRepository, never()).save(any(User.class));
    }

// 场景：role 传非法值（未知字符串、小写、空串、数字序号、布尔、数组）-> 全部 400 而非 500（防止 Jackson 把数字当枚举序号）。
    @Test
    void rejectsRoleValuesOtherThanTeacherOrStudentString() throws Exception {
        // JSON 里数字默认会被 Jackson 3 当成枚举序号（0 -> TEACHER），必须一并拒绝且返回 400 而不是 500
        for (String roleJson : List.of("\"UNKNOWN\"", "\"0\"", "\"teacher\"", "\"\"", "0", "1", "true", "[]")) {
            mockMvc.perform(post(REGISTER_URL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"badrole@qq.com\",\"password\":\"" + PASSWORD + "\",\"role\":" + roleJson + "}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400));
        }

        assertTrue(storedUsers.isEmpty());
        verify(userRepository, never()).save(any(User.class));
    }

// 场景：邮箱域名后缀非法（无点、末段仅 1 位、空标签、连续点等）-> 400 且 fieldErrors.email 存在。
    @Test
    void rejectsEmailWithoutUsableDomainSuffix() throws Exception {
        // 与安卓端规则一致：每个域名标签非空，最后一段不含点号且至少 2 个字符
        for (String email : List.of("user@nodot", "user@site.c", "user@.com", "user@site.",
                "xy@sub.school.c", "xy@sub..test.com", "xy@campus..edu.cn")) {
            register(email, PASSWORD, "STUDENT")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.fieldErrors.email").exists());
        }

        assertTrue(storedUsers.isEmpty());
        verify(userRepository, never()).save(any(User.class));
    }

// 场景：常见合法邮箱（含 + 标签与多级域名）-> 全部 201，共 5 个用户。
    @Test
    void acceptsCommonMailboxesIncludingMultiLevelDomains() throws Exception {
        for (String email : List.of("student01@qq.com", "user@163.com", "a_b+tag@mail.example.com",
                "li.lei@school.edu.cn", "xy@campus.example.edu.cn")) {
            register(email, PASSWORD, "STUDENT").andExpect(status().isCreated());
        }

        assertEquals(5, storedUsers.size());
    }

// 场景：密码含前后空格与内部空格 -> 原样保存不做 trim；正确密码可登录，大小写不同的密码 400。
    @Test
    void keepsPasswordExactlyAsSubmitted() throws Exception {
        String password = " Pa55 word! ";

        register("keep@163.com", password, "TEACHER").andExpect(status().isCreated());

        assertEquals(password, storedUsers.get(0).getPassword());
        login("keep@163.com", password).andExpect(status().isOk());
        login("keep@163.com", "pa55 word! ").andExpect(status().isBadRequest());
    }

// 场景：登录失败分支——不存在账号 404 "Account does not exist"；密码错误 400 "Invalid credentials"。
    @Test
    void loginFailsForUnknownAccountAndWrongPassword() throws Exception {
        login("ghost@example.com", PASSWORD)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account does not exist"));

        register("member2@qq.com", PASSWORD, "STUDENT").andExpect(status().isCreated());

        login("member2@qq.com", "WrongPass1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid credentials"));
    }

// 测试辅助：register/login 通过 MockMvc 发送 JSON 请求；body 按 role 是否为 null 决定是否拼接 role 字段。
    private ResultActions register(String email, String password, String role) throws Exception {
        return mockMvc.perform(post(REGISTER_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(email, password, role)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post(LOGIN_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(email, password, null)));
    }

    private String body(String email, String password, String role) {
        String roleField = role == null ? "" : ",\"role\":\"" + role + "\"";
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"" + roleField + "}";
    }
}
