// 文件作用：用户业务层（Spring Service Bean）：登录校验、注册查重、查询用户、个人资料读取/更新与修改密码。
// 关联入口：AuthController / UserController 调用；被 ClassroomService 复用 requireUser（其他业务 Service 直接使用 UserRepository）。
// 注意：这里是与 Android 组件 Service 完全不同的业务层 Bean。
package com.example.ble_attendance_backend.service;

import com.example.ble_attendance_backend.dto.ChangePasswordRequest;
import com.example.ble_attendance_backend.dto.LoginRequest;
import com.example.ble_attendance_backend.dto.LoginResponse;
import com.example.ble_attendance_backend.dto.ProfileResponse;
import com.example.ble_attendance_backend.dto.RegisterRequest;
import com.example.ble_attendance_backend.dto.UpdateProfileRequest;
import com.example.ble_attendance_backend.dto.UserResponse;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.BadRequestException;
import com.example.ble_attendance_backend.exception.ConflictException;
import com.example.ble_attendance_backend.exception.ResourceNotFoundException;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// @Service：注册为 Spring Bean；@Transactional 管理事务边界。
@Service
public class UserService {
    private final UserRepository userRepository;
    private final ClassroomRepository classroomRepository;
    private final ClassroomMembershipRepository membershipRepository;

// 兼容旧测试的构造：仅注入 UserRepository（登录/注册不需要统计班级数）；生产使用下方 @Autowired 三参构造。
    /** 兼容旧测试/旧调用：仅登录注册场景使用。 */
    public UserService(UserRepository userRepository) {
        this(userRepository, null, null);
    }

    @Autowired
    public UserService(UserRepository userRepository, ClassroomRepository classroomRepository,
                       ClassroomMembershipRepository membershipRepository) {
        this.userRepository = userRepository;
        this.classroomRepository = classroomRepository;
        this.membershipRepository = membershipRepository;
    }

// 【答辩定位：登录】login：按邮箱（trim、忽略大小写）查用户，不存在 404；密码为空或不匹配 400；成功返回 LoginResponse（含数据库中的真实角色等字段；LoginRequest 只有 email/password，入口角色比对由手机端 LoginScreen 完成）。
    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        User user = userRepository.findByEmailIgnoreCase(request.email().trim())
                .orElseThrow(() -> new ResourceNotFoundException("Account does not exist"));
        if (user.getPassword() == null || !user.getPassword().equals(request.password())) {
            throw new BadRequestException("Invalid credentials");
        }
        return LoginResponse.from(UserResponse.from(user));
    }

// 【答辩定位：注册】register：邮箱 trim + 小写化后全局唯一（跨角色），重复抛 409；保存新用户并返回 UserResponse（不含密码）。
    @Transactional
    public UserResponse register(RegisterRequest request) {
        // 邮箱大小写不敏感且跨角色唯一，密码按用户原始输入保存
        String email = request.email().trim().toLowerCase(java.util.Locale.ROOT);
        if (userRepository.findByEmailIgnoreCase(email).isPresent()) {
            throw new ConflictException("An account with that email already exists");
        }
        return UserResponse.from(userRepository.save(new User(email, request.password(), request.role())));
    }

// requireUser：按 id 查用户，不存在抛 404；供 ClassroomService 等调用方按 id 查询用户。
    @Transactional(readOnly = true)
    public User requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
    }

// 【答辩定位：个人资料】getProfile：返回资料并按角色统计班级数（教师统计创建班级数，学生统计加入班级数）；旧构造下依赖为空时计数为 0。
    @Transactional(readOnly = true)
    public ProfileResponse getProfile(Long userId) {
        User user = requireUser(userId);
        long classCount = 0;
        if (user.getRole() == Role.TEACHER && classroomRepository != null) {
            classCount = classroomRepository.countByTeacherId(userId);
        } else if (user.getRole() == Role.STUDENT && membershipRepository != null) {
            classCount = membershipRepository.countByStudentId(userId);
        }
        return ProfileResponse.from(user, classCount);
    }

// updateProfile：校验 name 非空（若提供）且 <=120、avatar 仅允许 [A-Za-z0-9_-]{1,64} 或空串；然后调用 User.updateProfile（null 字段保持原值）并返回最新 ProfileResponse。
    @Transactional
    public ProfileResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = requireUser(userId);
        if (request.name() != null && request.name().trim().isEmpty()) {
            throw new BadRequestException("name must not be blank");
        }
        if (request.avatar() != null && !request.avatar().isEmpty()
                && !request.avatar().trim().matches("[A-Za-z0-9_-]{1,64}")) {
            throw new BadRequestException("Unsupported avatar");
        }
        if (request.name() != null && request.name().trim().length() > 120) {
            throw new BadRequestException("name is too long");
        }
        user.updateProfile(request.name(), request.avatar(), request.studentNo(), request.major(),
                request.adminClass());
        userRepository.save(user);
        return getProfile(userId);
    }

// changePassword：校验旧密码一致（否则 400），再校验新密码 8~120 且非纯空白，保存新密码。
    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = requireUser(userId);
        if (user.getPassword() == null || !user.getPassword().equals(request.oldPassword())) {
            throw new BadRequestException("Old password is incorrect");
        }
        if (request.newPassword() == null || request.newPassword().length() < 8
                || request.newPassword().length() > 120 || request.newPassword().trim().isEmpty()) {
            throw new BadRequestException("newPassword must be between 8 and 120 characters");
        }
        user.changePassword(request.newPassword());
        userRepository.save(user);
    }
}
