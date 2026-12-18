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
import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Table(name = "attendance_sessions")
public class AttendanceSession {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "classroom_id", nullable = false)
    private Classroom classroom;

    @Column(nullable = false)
    private LocalDate date;

    @Column(nullable = false)
    private LocalTime startTime;

    @Column(nullable = false)
    private LocalTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SessionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "check_in_mode", length = 20)
    private CheckInMode checkInMode;

    /** 数字口令（4 或 6 位），仅教师接口返回，学生接口绝不泄露。 */
    @Column(name = "check_in_code", length = 8)
    private String checkInCode;

    /** 允许提前签到的分钟数（默认 0）。 */
    @Column(name = "allow_early_minutes")
    private Integer allowEarlyMinutes;

    /** 开始后多少分钟内仍算正常出勤，超过记为迟到（默认 0）。 */
    @Column(name = "late_threshold_minutes")
    private Integer lateThresholdMinutes;

    /** 是否允许学生对本场提交补签申诉（老场次默认允许）。 */
    @Column(name = "allow_makeup")
    private Boolean allowMakeup;

    protected AttendanceSession() {
    }

    public AttendanceSession(Classroom classroom, LocalDate date, LocalTime startTime, LocalTime endTime) {
        this.classroom = classroom;
        this.date = date;
        this.startTime = startTime;
        this.endTime = endTime;
        this.status = SessionStatus.ACTIVE;
        this.checkInMode = CheckInMode.NORMAL;
        this.allowEarlyMinutes = 0;
        this.lateThresholdMinutes = 0;
        this.allowMakeup = Boolean.TRUE;
    }

    public Long getId() { return id; }
    public Classroom getClassroom() { return classroom; }
    public LocalDate getDate() { return date; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
    public SessionStatus getStatus() { return status; }
    public CheckInMode getCheckInMode() { return checkInMode == null ? CheckInMode.NORMAL : checkInMode; }
    public String getCheckInCode() { return checkInCode; }
    public int getAllowEarlyMinutes() { return allowEarlyMinutes == null ? 0 : allowEarlyMinutes; }
    public int getLateThresholdMinutes() { return lateThresholdMinutes == null ? 0 : lateThresholdMinutes; }
    public boolean isAllowMakeup() { return allowMakeup == null || allowMakeup; }

    public void configure(CheckInMode mode, String code, int earlyMinutes, int lateThreshold, boolean makeup) {
        this.checkInMode = mode;
        this.checkInCode = code;
        this.allowEarlyMinutes = earlyMinutes;
        this.lateThresholdMinutes = lateThreshold;
        this.allowMakeup = makeup;
    }

    public void updateCode(String code) {
        this.checkInCode = code;
    }

    /** 教师结束签到；重复调用保持 INACTIVE。 */
    public void stop() {
        this.status = SessionStatus.INACTIVE;
    }
}
