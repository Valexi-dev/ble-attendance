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

    public void approve(Long reviewerId, String comment, AttendanceStatus target, AttendanceStatus corrected, Instant now) {
        this.status = AppealStatus.APPROVED;
        this.reviewedBy = reviewerId;
        this.reviewComment = comment;
        this.targetStatus = target;
        this.correctedStatus = corrected;
        this.reviewedAt = now;
    }

    public void reject(Long reviewerId, String comment, Instant now) {
        this.status = AppealStatus.REJECTED;
        this.reviewedBy = reviewerId;
        this.reviewComment = comment;
        this.reviewedAt = now;
    }
}
