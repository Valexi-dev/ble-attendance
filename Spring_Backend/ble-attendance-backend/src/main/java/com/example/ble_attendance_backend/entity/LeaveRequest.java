// 文件作用：请假单实体，对应 leave_requests 表；记录学生请假类型、起止时间、原因、审批状态与审批信息。
// 关联入口：LeaveService 提交/撤销/审批请假，并在新建场次或审批通过时判断是否覆盖场次考勤；LeaveController 暴露接口；
// coversSession 用于判断请假时间段是否与场次时间有交集。
// 【答辩定位：请假】
package com.example.ble_attendance_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDateTime;

// 实体映射：startAt/endAt 为本地日期时间（不带时区），与教师提交的场次时间口径一致；status 以字符串存 PENDING/APPROVED/REJECTED。
@Entity
@Table(name = "leave_requests")
public class LeaveRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "classroom_id", nullable = false)
    private Classroom classroom;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @Column(nullable = false, length = 40)
    private String leaveType;

    @Column(nullable = false)
    private LocalDateTime startAt;

    @Column(nullable = false)
    private LocalDateTime endAt;

    @Column(nullable = false, length = 500)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LeaveStatus status;

    @Column(length = 500)
    private String reviewComment;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

// 无参构造供 JPA 使用；业务构造器初始状态 PENDING 并记录创建时间。
    protected LeaveRequest() {
    }

    public LeaveRequest(Classroom classroom, User student, String leaveType, LocalDateTime startAt,
                        LocalDateTime endAt, String reason) {
        this.classroom = classroom;
        this.student = student;
        this.leaveType = leaveType;
        this.startAt = startAt;
        this.endAt = endAt;
        this.reason = reason;
        this.status = LeaveStatus.PENDING;
        this.createdAt = Instant.now();
    }

// getter 组。
    public Long getId() { return id; }
    public Classroom getClassroom() { return classroom; }
    public User getStudent() { return student; }
    public String getLeaveType() { return leaveType; }
    public LocalDateTime getStartAt() { return startAt; }
    public LocalDateTime getEndAt() { return endAt; }
    public String getReason() { return reason; }
    public LeaveStatus getStatus() { return status; }
    public String getReviewComment() { return reviewComment; }
    public Long getReviewedBy() { return reviewedBy; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public Instant getCreatedAt() { return createdAt; }

// approve / reject：写入审批结果、审批人、审批意见与审批时间。
    public void approve(Long reviewerId, String comment, LocalDateTime now) {
        this.status = LeaveStatus.APPROVED;
        this.reviewedBy = reviewerId;
        this.reviewComment = comment;
        this.reviewedAt = now;
    }

    public void reject(Long reviewerId, String comment, LocalDateTime now) {
        this.status = LeaveStatus.REJECTED;
        this.reviewedBy = reviewerId;
        this.reviewComment = comment;
        this.reviewedAt = now;
    }

// coversSession：场次起止时间段与请假起止时间段只要有交集（含端点）即视为覆盖。
    /** 判断某个场次日期与时间段是否落在请假时间范围内（有交集即覆盖）。 */
    public boolean coversSession(java.time.LocalDate date, java.time.LocalTime start, java.time.LocalTime end) {
        LocalDateTime sessionStart = LocalDateTime.of(date, start);
        LocalDateTime sessionEnd = LocalDateTime.of(date, end);
        return !sessionEnd.isBefore(startAt) && !sessionStart.isAfter(endAt);
    }
}
