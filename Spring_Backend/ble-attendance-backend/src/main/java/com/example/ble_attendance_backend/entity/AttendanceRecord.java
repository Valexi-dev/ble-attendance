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
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "attendance_records", uniqueConstraints = @UniqueConstraint(name = "uk_session_student", columnNames = {"session_id", "student_id"}))
public class AttendanceRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private AttendanceSession session;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @Column(nullable = false)
    private Instant attendanceTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AttendanceStatus status;

    /** 学生真实首次签到时间；重复点击、教师更正、请假审批、补签审批都不改它。 */
    @Column(name = "first_check_in_at")
    private Instant firstCheckInAt;

    /** 最近一次手工更正/审批/请假覆盖的时间；普通学生签到不写该列。 */
    @Column(name = "updated_at")
    private Instant updatedAt;

    /** 最近一次手工更正或审批处理人 ID。 */
    @Column(name = "updated_by")
    private Long updatedBy;

    /** 是否已被教师手工更正/补签审批覆盖，学生后续签到不能覆盖。 */
    @Column(name = "manually_adjusted")
    private Boolean manuallyAdjusted;

    protected AttendanceRecord() {
    }

    public AttendanceRecord(AttendanceSession session, User student) {
        this.session = session;
        this.student = student;
        this.attendanceTime = micros(Instant.now());
        this.status = AttendanceStatus.ABSENT;
    }

    public Long getId() { return id; }
    public AttendanceSession getSession() { return session; }
    public User getStudent() { return student; }
    public Instant getAttendanceTime() { return attendanceTime; }
    public AttendanceStatus getStatus() { return status; }
    public Instant getFirstCheckInAt() { return firstCheckInAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getUpdatedBy() { return updatedBy; }
    public boolean isManuallyAdjusted() { return Boolean.TRUE.equals(manuallyAdjusted); }

    /** 保留旧方法：直接设置状态并更新出勤时间，不视为手工更正、不写更正列。 */
    public void setStatus(AttendanceStatus status) {
        this.status = status;
        this.attendanceTime = micros(Instant.now());
    }

    /**
     * 仅返回真实首次签到时间：
     * - 新数据只认 firstCheckInAt；
     * - 旧数据仅在未手工更正且状态确为出勤/迟到时回退到 attendanceTime；
     * - 手工更正/补签审批（manuallyAdjusted）或且无 firstCheckInAt 时返回 null，不能把审批时间当首次签到。
     */
    public Instant effectiveFirstCheckInAt() {
        if (firstCheckInAt != null) {
            return firstCheckInAt;
        }
        if (!isManuallyAdjusted() && (status == AttendanceStatus.PRESENT || status == AttendanceStatus.LATE)) {
            return attendanceTime;
        }
        return null;
    }

    /**
     * 响应展示状态：非结束场次中未签到(ABSENT)且未经教师手工更正时展示为 PENDING（待签到）；
     * 手工更正过的状态（含手工缺勤）例外，按真实状态展示。该值永不写回数据库。
     */
    public AttendanceStatus effectiveStatus(boolean sessionEnded) {
        if (!sessionEnded && status == AttendanceStatus.ABSENT && !isManuallyAdjusted()) {
            return AttendanceStatus.PENDING;
        }
        return status;
    }

    /**
     * 学生签到：已签到/已请假/已被手工更正时返回 false 且不改动任何状态；
     * 仅在首次成功签到时设置 firstCheckInAt，普通签到不写 updatedAt。
     */
    public boolean applyStudentCheckIn(AttendanceStatus newStatus, Instant now) {
        if (status == AttendanceStatus.PRESENT || status == AttendanceStatus.LATE) {
            // 旧遗留签到数据：首次响应时稳定返回原 attendanceTime，不覆盖已有 firstCheckInAt
            if (firstCheckInAt == null && !isManuallyAdjusted()) {
                firstCheckInAt = micros(attendanceTime);
            }
            return false;
        }
        if (status == AttendanceStatus.LEAVE || isManuallyAdjusted()) {
            return false;
        }
        Instant normalized = micros(now);
        this.status = newStatus;
        if (firstCheckInAt == null) {
            firstCheckInAt = normalized;
        }
        this.attendanceTime = normalized;
        return true;
    }

    /**
     * 教师手工更正/补签审批更正：支持各状态，保留真实首次签到时间；
     * 若旧数据在更正前确实是真实签到（无 firstCheckInAt 且旧状态为出勤/迟到），先在更正前固化首次时间。
     * 处理时间写入 updatedAt（更正列），不写 firstCheckInAt。
     */
    public void applyManualUpdate(AttendanceStatus newStatus, Long actorId, Instant now) {
        if (firstCheckInAt == null && !isManuallyAdjusted()
                && (status == AttendanceStatus.PRESENT || status == AttendanceStatus.LATE)) {
            firstCheckInAt = micros(attendanceTime);
        }
        Instant normalized = micros(now);
        this.status = newStatus;
        this.attendanceTime = normalized;
        this.updatedAt = normalized;
        this.updatedBy = actorId;
        this.manuallyAdjusted = Boolean.TRUE;
    }

    /** 请假审批通过时自动覆盖：保留真实首次签到时间，写入审批更新信息。 */
    public void applyLeaveCoverage(Long actorId, Instant now) {
        if (firstCheckInAt == null && !isManuallyAdjusted()
                && (status == AttendanceStatus.PRESENT || status == AttendanceStatus.LATE)) {
            firstCheckInAt = micros(attendanceTime);
        }
        Instant normalized = micros(now);
        this.status = AttendanceStatus.LEAVE;
        this.updatedAt = normalized;
        this.updatedBy = actorId;
    }

    /** 新建场次时若学生已有批准的请假覆盖本场，则初始即为 LEAVE（不是手工更正）。 */
    public void initializeLeave(Long actorId, Instant now) {
        this.status = AttendanceStatus.LEAVE;
        this.updatedBy = actorId;
    }

    private static Instant micros(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
    }
}
