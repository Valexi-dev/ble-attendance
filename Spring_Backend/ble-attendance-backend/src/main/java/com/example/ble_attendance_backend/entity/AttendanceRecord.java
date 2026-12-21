// 文件作用：考勤记录实体，对应 attendance_records 表；保存每个学生在某场次的状态、首次真实签到时间、最近更正信息与是否人工调整标记。
// 关联入口：AttendanceService 创建场次时为班级成员生成 ABSENT 记录，并在签到/教师更正/请假审批/补签审批时调用本类业务方法；
// AnalyticsService / ExcelExportService 读取状态做统计与导出。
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

// 实体映射：uk_session_student 保证同一场次同一学生只有一条记录；manuallyAdjusted 标记教师/审批是否覆盖过该记录。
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

// 无参构造供 JPA 使用；业务构造器初始为 ABSENT，attendanceTime 截断到微秒（与 MySQL DATETIME(6) 精度一致）。
    protected AttendanceRecord() {
    }

    public AttendanceRecord(AttendanceSession session, User student) {
        this.session = session;
        this.student = student;
        this.attendanceTime = micros(Instant.now());
        this.status = AttendanceStatus.ABSENT;
    }

// getter 组：isManuallyAdjusted 把 null 视为 false。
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
// effectiveFirstCheckInAt：对外返回“真实首次签到时间”——新数据取 firstCheckInAt；旧数据仅当未人工更正且状态为 PRESENT/LATE 时回退 attendanceTime；其余返回 null。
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
// effectiveStatus：非结束场次中未签到且未人工更正的 ABSENT 展示为 PENDING（仅响应态，不写库）；其余返回真实状态。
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
// applyStudentCheckIn：学生签到写库规则——已出勤/迟到（幂等）、已请假或已人工更正时返回 false 不覆盖；
// 否则写入新状态，首次签到才设置 firstCheckInAt（普通签到不写 updatedAt/updatedBy/manuallyAdjusted）。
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
// applyManualUpdate：教师手工更正或补签审批通过时调用——允许改成任意状态；若旧数据有真实签到历史先固化 firstCheckInAt；
// 更新 attendanceTime、updatedAt、updatedBy 并置 manuallyAdjusted=true。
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
// applyLeaveCoverage：请假审批通过后覆盖该场次记录为 LEAVE，保留首次签到时间，并记录审批人/时间。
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
// initializeLeave：新建场次时学生已有获批请假覆盖本场，直接初始化为 LEAVE（不算人工更正，不写 updatedAt/attendanceTime）。
    public void initializeLeave(Long actorId, Instant now) {
        this.status = AttendanceStatus.LEAVE;
        this.updatedBy = actorId;
    }

// micros：把时间截断到微秒，避免与数据库 DATETIME(6) 比较时出现精度差异。
    private static Instant micros(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
    }
}
