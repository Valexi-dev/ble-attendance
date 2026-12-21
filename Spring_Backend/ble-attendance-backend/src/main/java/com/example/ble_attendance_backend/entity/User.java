// 文件作用：用户实体，对应 users 表（教师与学生共用）；保存邮箱、密码、姓名、角色及个人资料字段。
// 关联入口：UserRepository 持久化；AuthController 调用 UserService 完成注册登录；Classroom/ClassroomMembership/AttendanceRecord 等通过外键关联本表；
// UserService 更新资料与密码。
package com.example.ble_attendance_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

// 实体映射：id 自增主键；email 唯一；role 以字符串枚举存储（TEACHER/STUDENT）；createdAt 不可更新。
@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(nullable = false, length = 120)
    private String password;

    @Column(nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** 个人头像标识（内置头像 key），老账号为空时回退到默认头像。 */
    @Column(length = 64)
    private String avatar;

    /** 学号（学生）或工号（教师）。 */
    @Column(length = 64)
    private String studentNo;

    @Column(length = 120)
    private String major;

    @Column(length = 120)
    private String adminClass;

// 受保护无参构造供 JPA 使用；业务构造器用邮箱 @ 前部分作为默认昵称并记录创建时间。
    protected User() {
    }

    public User(String email, String password, Role role) {
        this.email = email;
        this.password = password;
        this.name = email.substring(0, email.indexOf('@'));
        this.role = role;
        this.createdAt = Instant.now();
    }

// 以下为各字段的标准 getter。
    public Long getId() { return id; }
    public String getEmail() { return email; }
    public String getPassword() { return password; }
    public String getName() { return name; }
    public Role getRole() { return role; }
    public Instant getCreatedAt() { return createdAt; }
    public String getAvatar() { return avatar; }
    public String getStudentNo() { return studentNo; }
    public String getMajor() { return major; }
    public String getAdminClass() { return adminClass; }

// updateProfile：更新个人资料——name 非空才覆盖（trim），其余字段为 null 表示保持原值，非 null 则 trim 后写入。
    public void updateProfile(String name, String avatar, String studentNo, String major, String adminClass) {
        if (name != null && !name.isBlank()) {
            this.name = name.trim();
        }
        this.avatar = avatar == null ? this.avatar : avatar.trim();
        this.studentNo = studentNo == null ? this.studentNo : studentNo.trim();
        this.major = major == null ? this.major : major.trim();
        this.adminClass = adminClass == null ? this.adminClass : adminClass.trim();
    }

// changePassword：替换密码（由 UserService 在旧密码校验通过后调用）。
    public void changePassword(String newPassword) {
        this.password = newPassword;
    }
}
