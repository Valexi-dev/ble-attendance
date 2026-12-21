// 文件作用：班级实体，对应 classrooms 表；记录班级名、6 位唯一邀请码、任课教师、创建时间、是否允许自由加入，并级联成员与场次。
// 关联入口：ClassroomService（建班/入班/退班/查询/删除）、ClassroomManagementService（改名/重置邀请码/开关加入）；
// ClassroomController 对外提供接口。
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

// 实体映射：code 唯一（8 位内），teacher 多对一指向 User；memberships/sessions 级联删除（orphanRemoval），删班级时一并清理。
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

// 构造器：新建班级默认 joinOpen=true（允许凭邀请码加入）。
    protected Classroom() {
    }

    public Classroom(String name, String code, User teacher) {
        this.name = name;
        this.code = code;
        this.teacher = teacher;
        this.createdAt = Instant.now();
        this.joinOpen = Boolean.TRUE;
    }

// getter 组：isJoinOpen 把 null 视为允许加入，兼容旧数据。
    public Long getId() { return id; }
    public String getName() { return name; }
    public String getCode() { return code; }
    public User getTeacher() { return teacher; }
    public Instant getCreatedAt() { return createdAt; }
    public Boolean getJoinOpen() { return joinOpen; }
    public boolean isJoinOpen() { return joinOpen == null || joinOpen; }
    public List<ClassroomMembership> getMemberships() { return memberships; }

// 业务方法：rename 改名（trim）；updateCode 重置邀请码；setJoinOpen 切换是否允许加入。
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
