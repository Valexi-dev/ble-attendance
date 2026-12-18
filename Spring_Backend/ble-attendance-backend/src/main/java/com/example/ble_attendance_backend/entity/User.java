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

    protected User() {
    }

    public User(String email, String password, Role role) {
        this.email = email;
        this.password = password;
        this.name = email.substring(0, email.indexOf('@'));
        this.role = role;
        this.createdAt = Instant.now();
    }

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

    public void updateProfile(String name, String avatar, String studentNo, String major, String adminClass) {
        if (name != null && !name.isBlank()) {
            this.name = name.trim();
        }
        this.avatar = avatar == null ? this.avatar : avatar.trim();
        this.studentNo = studentNo == null ? this.studentNo : studentNo.trim();
        this.major = major == null ? this.major : major.trim();
        this.adminClass = adminClass == null ? this.adminClass : adminClass.trim();
    }

    public void changePassword(String newPassword) {
        this.password = newPassword;
    }
}
