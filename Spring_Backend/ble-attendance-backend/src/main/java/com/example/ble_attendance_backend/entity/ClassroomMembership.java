// 文件作用：班级成员关系实体，对应 classroom_members 表；记录哪个学生加入了哪个班级以及加入时间。
// 关联入口：ClassroomService 入班时创建、退班/移除成员时删除；ClassroomRepository/ClassroomMembershipRepository 查询；
// 唯一约束 uk_classroom_student 防止同一学生重复加入同一班级。
package com.example.ble_attendance_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

// 实体映射：classroom/student 均为懒加载多对一；joinedAt 不可更新。
@Entity
@Table(name = "classroom_members", uniqueConstraints = @UniqueConstraint(name = "uk_classroom_student", columnNames = {"classroom_id", "student_id"}))
public class ClassroomMembership {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "classroom_id", nullable = false)
    private Classroom classroom;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @Column(nullable = false, updatable = false)
    private Instant joinedAt;

// 无参构造供 JPA 使用；业务构造器记录加入时间。
    protected ClassroomMembership() {
    }

    public ClassroomMembership(Classroom classroom, User student) {
        this.classroom = classroom;
        this.student = student;
        this.joinedAt = Instant.now();
    }

// 标准 getter 组。
    public Long getId() { return id; }
    public Classroom getClassroom() { return classroom; }
    public User getStudent() { return student; }
    public Instant getJoinedAt() { return joinedAt; }
}