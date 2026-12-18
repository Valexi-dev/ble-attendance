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

@Service
public class UserService {
    private final UserRepository userRepository;
    private final ClassroomRepository classroomRepository;
    private final ClassroomMembershipRepository membershipRepository;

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

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        User user = userRepository.findByEmailIgnoreCase(request.email().trim())
                .orElseThrow(() -> new ResourceNotFoundException("Account does not exist"));
        if (user.getPassword() == null || !user.getPassword().equals(request.password())) {
            throw new BadRequestException("Invalid credentials");
        }
        return LoginResponse.from(UserResponse.from(user));
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        // 邮箱大小写不敏感且跨角色唯一，密码按用户原始输入保存
        String email = request.email().trim().toLowerCase(java.util.Locale.ROOT);
        if (userRepository.findByEmailIgnoreCase(email).isPresent()) {
            throw new ConflictException("An account with that email already exists");
        }
        return UserResponse.from(userRepository.save(new User(email, request.password(), request.role())));
    }

    @Transactional(readOnly = true)
    public User requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
    }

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
