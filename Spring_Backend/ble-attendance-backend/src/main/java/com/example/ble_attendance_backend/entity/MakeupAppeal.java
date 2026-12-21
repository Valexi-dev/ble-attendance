// 文件作用：补签申诉实体，对应 makeup_appeals 表；记录学生对某场次考勤的申诉原因、原状态、审批目标状态、实际更正状态与审批信息。
// 关联入口：AppealService 提交/审批补签，审批通过时把考勤记录更正为目标状态；AppealController 暴露接口。
// 【答辩定位：补签】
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

// 实体映射：originalStatus 保留提交时的状态；targetStatus 为同意后的目标状态；correctedStatus 为实际写入状态。
@Entity
@Table(name = "makeup_appeals")
public class MakeupAppeal {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private AttendanceSession session;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @Column(nullable = false, length = 500)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AppealStatus status;

    /** 提交时的原始状态（保留历史）。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "original_status", nullable = false, length = 20)
    private AttendanceStatus originalStatus;

    /** 同意后更正到的目标状态，默认 PRESENT。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "target_status", length = 20)
    private AttendanceStatus targetStatus;

    /** 同意后实际写入的状态。 */
    @Enumerated(EnumType.STRING)
    @Column(name = "corrected_status", length = 20)
    private AttendanceStatus correctedStatus;

    @Column(length = 500)
    private String reviewComment;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

// 无参构造供 JPA 使用；业务构造器初始状态 PENDING 并保存原始状态。
    protected MakeupAppeal() {
    }

    public MakeupAppeal(AttendanceSession session, User student, String reason, AttendanceStatus originalStatus) {
        this.session = session;
        this.student = student;
        this.reason = reason;
        this.originalStatus = originalStatus;
        this.status = AppealStatus.PENDING;
        this.createdAt = Instant.now();
    }

// getter 组。
    public Long getId() { return id; }
    public AttendanceSession getSession() { return session; }
    public User getStudent() { return student; }
    public String getReason() { return reason; }
    public AppealStatus getStatus() { return status; }
    public AttendanceStatus getOriginalStatus() { return originalStatus; }
    public AttendanceStatus getTargetStatus() { return targetStatus; }
    public AttendanceStatus getCorrectedStatus() { return correctedStatus; }
    public String getReviewComment() { return reviewComment; }
    public Long getReviewedBy() { return reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public Instant getCreatedAt() { return createdAt; }

// approve：记录同意结果、审批人/意见、目标状态与实际更正状态、审批时间。
    public void approve(Long reviewerId, String comment, AttendanceStatus target, AttendanceStatus corrected, Instant now) {
        this.status = AppealStatus.APPROVED;
        this.reviewedBy = reviewerId;
        this.reviewComment = comment;
        this.targetStatus = target;
        this.correctedStatus = corrected;
        this.reviewedAt = now;
    }

// reject：记录驳回结果、审批人/意见与审批时间。
    public void reject(Long reviewerId, String comment, Instant now) {
        this.status = AppealStatus.REJECTED;
        this.reviewedBy = reviewerId;
        this.reviewComment = comment;
        this.reviewedAt = now;
    }
}
