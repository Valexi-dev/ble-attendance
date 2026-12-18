package com.example.ble_attendance_backend.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "classrooms")
public class Classroom {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, unique = true, length = 8)
    private String code;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "teacher_id", nullable = false)
    private User teacher;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** 是否允许学生凭班级码自由加入；老班级为空时按允许处理。 */
    @Column(name = "join_open")
    private Boolean joinOpen;

    @OneToMany(mappedBy = "classroom", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ClassroomMembership> memberships = new ArrayList<>();

    @OneToMany(mappedBy = "classroom", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<AttendanceSession> sessions = new ArrayList<>();

    protected Classroom() {
    }

    public Classroom(String name, String code, User teacher) {
        this.name = name;
        this.code = code;
        this.teacher = teacher;
        this.createdAt = Instant.now();
        this.joinOpen = Boolean.TRUE;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getCode() { return code; }
    public User getTeacher() { return teacher; }
    public Instant getCreatedAt() { return createdAt; }
    public Boolean getJoinOpen() { return joinOpen; }
    public boolean isJoinOpen() { return joinOpen == null || joinOpen; }
    public List<ClassroomMembership> getMemberships() { return memberships; }

    public void rename(String newName) {
        this.name = newName.trim();
    }

    public void updateCode(String newCode) {
        this.code = newCode;
    }

    public void setJoinOpen(boolean open) {
        this.joinOpen = open;
    }
}
