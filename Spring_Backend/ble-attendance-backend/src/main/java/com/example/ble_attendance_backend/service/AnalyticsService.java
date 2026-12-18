package com.example.ble_attendance_backend.service;

import com.example.ble_attendance_backend.dto.AnalyticsDtos.AbsenceWarning;
import com.example.ble_attendance_backend.dto.AnalyticsDtos.CalendarDay;
import com.example.ble_attendance_backend.dto.AnalyticsDtos.DonutSegment;
import com.example.ble_attendance_backend.dto.AnalyticsDtos.StatusCounts;
import com.example.ble_attendance_backend.dto.AnalyticsDtos.StudentRanking;
import com.example.ble_attendance_backend.dto.AnalyticsDtos.StudentStatsResponse;
import com.example.ble_attendance_backend.dto.AnalyticsDtos.TeacherStatsResponse;
import com.example.ble_attendance_backend.dto.AnalyticsDtos.TrendPoint;
import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.SessionStatus;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.BadRequestException;
import com.example.ble_attendance_backend.exception.ForbiddenException;
import com.example.ble_attendance_backend.exception.ResourceNotFoundException;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 统计图表服务。
 *
 * <p>口径：所有比率与缺勤/请假计数只对“已结束场次”的真实考勤记录计算；
 * 到课率 = (出勤 + 迟到) / (出勤 + 迟到 + 请假 + 缺勤)。进行中/未开始场次未签到显示待签到(PENDING)，
 * 不计入分母，也绝不落库。历史统计、排行、预警、月历均以“当场记录”为准：
 * 缺记录不虚构缺勤，已退班学生仍保留其历史记录，当前成员数单独按当前成员关系统计。</p>
 */
@Service
public class AnalyticsService {
    public static final String RATE_BASIS = "到课率=(出勤+迟到)/(出勤+迟到+请假+缺勤)，仅统计已结束场次；进行中未签到记为待签到";
    private final ClassroomRepository classroomRepository;
    private final ClassroomMembershipRepository membershipRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceRecordRepository recordRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public AnalyticsService(ClassroomRepository classroomRepository,
                            ClassroomMembershipRepository membershipRepository,
                            AttendanceSessionRepository sessionRepository,
                            AttendanceRecordRepository recordRepository,
                            UserRepository userRepository, Clock clock) {
        this.classroomRepository = classroomRepository;
        this.membershipRepository = membershipRepository;
        this.sessionRepository = sessionRepository;
        this.recordRepository = recordRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TeacherStatsResponse teacherStats(Long classId, Long teacherId, String fromParam, String toParam) {
        Classroom classroom = requireOwner(classId, teacherId);
        LocalDate to = parseDate(toParam, LocalDate.now(clock));
        LocalDate from = parseDate(fromParam, to.minusDays(29));
        if (from.isAfter(to)) {
            throw new BadRequestException("from must not be after to");
        }
        if (ChronoUnit.DAYS.between(from, to) > 366) {
            throw new BadRequestException("Date range must be at most 366 days");
        }
        List<AttendanceSession> sessions = sessionRepository
                .findByClassroomIdAndDateBetweenOrderByDateAscStartTimeAsc(classId, from, to);
        List<ClassroomMembership> members = membershipRepository.findByClassroomIdOrderByJoinedAtAsc(classId);
        Map<Long, AttendanceSession> sessionById = new LinkedHashMap<>();
        for (AttendanceSession session : sessions) {
            sessionById.put(session.getId(), session);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        Set<Long> endedSessionIds = new HashSet<>();
        Set<Long> ongoingSessionIds = new HashSet<>();
        Map<LocalDate, Integer> endedSessionsByDate = new HashMap<>();
        for (AttendanceSession session : sessions) {
            if (AttendanceService.isEnded(session, now)) {
                endedSessionIds.add(session.getId());
                endedSessionsByDate.merge(session.getDate(), 1, Integer::sum);
            } else {
                ongoingSessionIds.add(session.getId());
            }
        }
        List<AttendanceRecord> records = recordRepository.findBySessionClassroomId(classId);
        List<AttendanceRecord> endedRecords = new ArrayList<>();
        if (records != null) {
            for (AttendanceRecord record : records) {
                Long sid = record.getSession().getId();
                if (endedSessionIds.contains(sid)) {
                    endedRecords.add(record);
                } else if (ongoingSessionIds.contains(sid) && record.effectiveStatus(false) == AttendanceStatus.PENDING) {
                    // 进行中未签到且未手工更正（不落库）
                }
            }
        }
        int present = 0, late = 0, leave = 0, absent = 0, pending = 0;
        Map<LocalDate, int[]> trendByDate = new LinkedHashMap<>();
        LocalDate cursor = from;
        while (!cursor.isAfter(to)) {
            trendByDate.put(cursor, new int[5]);
            cursor = cursor.plusDays(1);
        }
        for (AttendanceRecord record : endedRecords) {
            AttendanceStatus status = record.getStatus();
            int[] day = trendByDate.get(record.getSession().getDate());
            switch (status) {
                case PRESENT -> { present++; if (day != null) day[0]++; }
                case LATE -> { late++; if (day != null) day[1]++; }
                case LEAVE -> { leave++; if (day != null) day[2]++; }
                case ABSENT -> { absent++; if (day != null) day[3]++; }
                default -> { }
            }
        }
        // 进行中：只对非结束场次的真实记录统计待签到（手工更正例外按实际状态展示，不虚构当前成员缺勤）
        if (records != null) {
            for (AttendanceRecord record : records) {
                if (ongoingSessionIds.contains(record.getSession().getId())
                        && record.effectiveStatus(false) == AttendanceStatus.PENDING) {
                    pending++;
                }
            }
        }
        int denominator = present + late + leave + absent;
        double rate = percentage(present + late, denominator);
        StatusCounts totals = new StatusCounts(present, late, leave, absent, pending);
        List<DonutSegment> donut = List.of(
                new DonutSegment("present", "出勤", present, percentage(present, denominator)),
                new DonutSegment("late", "迟到", late, percentage(late, denominator)),
                new DonutSegment("leave", "请假", leave, percentage(leave, denominator)),
                new DonutSegment("absent", "缺勤", absent, percentage(absent, denominator)));
        List<TrendPoint> trend = new ArrayList<>();
        for (Map.Entry<LocalDate, int[]> entry : trendByDate.entrySet()) {
            int[] day = entry.getValue();
            int endedCount = endedSessionsByDate.getOrDefault(entry.getKey(), 0);
            int dayPresent = day[0], dayLate = day[1], dayLeave = day[2], dayAbsent = day[3];
            int dayDenom = dayPresent + dayLate + dayLeave + dayAbsent;
            trend.add(new TrendPoint(entry.getKey().toString(), endedCount, dayPresent, dayLate, dayLeave, dayAbsent,
                    percentage(dayPresent + dayLate, dayDenom)));
        }
        Set<Long> currentMemberIds = new HashSet<>();
        if (members != null) {
            for (ClassroomMembership membership : members) {
                currentMemberIds.add(membership.getStudent().getId());
            }
        }
        Map<Long, List<AttendanceRecord>> endedRecordsByStudent = new LinkedHashMap<>();
        Map<Long, User> studentById = new HashMap<>();
        for (AttendanceRecord record : endedRecords) {
            User student = record.getStudent();
            studentById.put(student.getId(), student);
            endedRecordsByStudent.computeIfAbsent(student.getId(), k -> new ArrayList<>()).add(record);
        }
        List<StudentRanking> ranking = new ArrayList<>();
        List<AbsenceWarning> warnings = new ArrayList<>();
        for (Map.Entry<Long, List<AttendanceRecord>> entry : endedRecordsByStudent.entrySet()) {
            User student = studentById.get(entry.getKey());
            List<AttendanceRecord> studentRecords = new ArrayList<>(entry.getValue());
            studentRecords.sort(Comparator.comparing((AttendanceRecord r) -> r.getSession().getDate())
                    .thenComparing(r -> r.getSession().getStartTime()));
            int sPresent = 0, sLate = 0, sLeave = 0, sAbsent = 0;
            for (AttendanceRecord record : studentRecords) {
                switch (record.getStatus()) {
                    case PRESENT -> sPresent++;
                    case LATE -> sLate++;
                    case LEAVE -> sLeave++;
                    case ABSENT -> sAbsent++;
                    default -> { }
                }
            }
            int sTotal = sPresent + sLate + sLeave + sAbsent;
            ranking.add(new StudentRanking(student.getId(), student.getName(), student.getStudentNo(),
                    student.getEmail(), sTotal, sPresent, sLate, sLeave, sAbsent,
                    percentage(sPresent + sLate, sTotal), currentMemberIds.contains(student.getId())));
            int streak = 0;
            LocalDate lastAbsent = null;
            for (int i = studentRecords.size() - 1; i >= 0; i--) {
                AttendanceRecord record = studentRecords.get(i);
                if (record.getStatus() == AttendanceStatus.ABSENT) {
                    streak++;
                    if (lastAbsent == null) {
                        lastAbsent = record.getSession().getDate();
                    }
                } else {
                    break;
                }
            }
            if (streak >= 2) {
                warnings.add(new AbsenceWarning(student.getId(), student.getName(), student.getStudentNo(),
                        streak, lastAbsent == null ? null : lastAbsent.toString()));
            }
        }
        ranking.sort(Comparator.comparingDouble(StudentRanking::attendanceRate).reversed()
                .thenComparing(Comparator.comparingInt(StudentRanking::total).reversed())
                .thenComparing(r -> r.name() == null ? "" : r.name()));
        warnings.sort(Comparator.comparingInt(AbsenceWarning::consecutiveAbsent).reversed());
        int currentMemberCount = members == null ? 0 : members.size();
        return new TeacherStatsResponse(classId, classroom.getName(), from.toString(), to.toString(), currentMemberCount,
                sessions.size(), endedSessionIds.size(), ongoingSessionIds.size(), totals, rate, RATE_BASIS, donut,
                trend, ranking, warnings);
    }

    @Transactional(readOnly = true)
    public StudentStatsResponse studentStats(Long classId, Long studentId, Long actorId, String monthParam) {
        if (actorId == null || !actorId.equals(studentId)) {
            throw new ForbiddenException("Students can only view their own attendance statistics");
        }
        User student = userRepository.findById(actorId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found: " + actorId));
        if (student.getRole() != Role.STUDENT) {
            throw new ForbiddenException("Only students can view personal attendance statistics");
        }
        if (!membershipRepository.existsByClassroomIdAndStudentId(classId, studentId)) {
            throw new ForbiddenException("You are not a member of this classroom");
        }
        ClassroomMembership membership = membershipRepository.findByClassroomIdAndStudentId(classId, studentId)
                .orElse(null);
        LocalDate joinedDate = membership == null ? null
                : membership.getJoinedAt().atZone(clock.getZone()).toLocalDate();
        YearMonth month = parseMonth(monthParam);
        List<AttendanceSession> sessions = sessionRepository.findByClassroomIdOrderByDateDescStartTimeDesc(classId);
        List<AttendanceRecord> studentRecords = recordRepository
                .findBySessionClassroomIdAndStudentIdOrderBySessionDateDescSessionStartTimeDesc(classId, studentId);
        Map<Long, AttendanceRecord> recordBySession = new HashMap<>();
        if (studentRecords != null) {
            for (AttendanceRecord record : studentRecords) {
                recordBySession.put(record.getSession().getId(), record);
            }
        }
        LocalDateTime now = LocalDateTime.now(clock);
        int totalSessions = 0, endedSessions = 0, present = 0, late = 0, leave = 0, absent = 0, pending = 0;
        Map<LocalDate, AttendanceSession> calendarSessionByDate = new HashMap<>();
        if (sessions != null) {
            for (AttendanceSession session : sessions) {
                boolean ended = AttendanceService.isEnded(session, now);
                AttendanceRecord record = recordBySession.get(session.getId());
                if (ended) {
                    // 已结束场次以当场记录为准；没有记录视为不在场/未参与，不虚构缺勤
                    if (record == null) {
                        continue;
                    }
                    totalSessions++;
                    endedSessions++;
                    switch (record.getStatus()) {
                        case PRESENT -> present++;
                        case LATE -> late++;
                        case LEAVE -> leave++;
                        case ABSENT -> absent++;
                        default -> { }
                    }
                    recordCalendarSession(calendarSessionByDate, session, month);
                } else {
                    boolean eligible = record != null
                            || joinedDate == null || !session.getDate().isBefore(joinedDate);
                    if (!eligible) {
                        continue;
                    }
                    totalSessions++;
                    boolean isPending = record == null || record.effectiveStatus(false) == AttendanceStatus.PENDING;
                    if (isPending) {
                        pending++;
                    }
                    recordCalendarSession(calendarSessionByDate, session, month);
                }
            }
        }
        int denom = present + late + leave + absent;
        double rate = percentage(present + late, denom);
        List<CalendarDay> calendar = new ArrayList<>();
        int daysInMonth = month.lengthOfMonth();
        for (int day = 1; day <= daysInMonth; day++) {
            LocalDate date = month.atDay(day);
            AttendanceSession session = calendarSessionByDate.get(date);
            if (session == null) {
                calendar.add(new CalendarDay(date.toString(), "NONE", null, false));
                continue;
            }
            boolean ended = AttendanceService.isEnded(session, now);
            AttendanceRecord record = recordBySession.get(session.getId());
            if (ended && record == null) {
                calendar.add(new CalendarDay(date.toString(), "NONE", session.getId(), false));
                continue;
            }
            if (record == null) {
                calendar.add(new CalendarDay(date.toString(), "PENDING", session.getId(), true));
                continue;
            }
            AttendanceStatus display = record.effectiveStatus(ended);
            if (display == AttendanceStatus.PENDING) {
                calendar.add(new CalendarDay(date.toString(), "PENDING", session.getId(), true));
            } else {
                calendar.add(new CalendarDay(date.toString(), display.name(), session.getId(), false));
            }
        }
        return new StudentStatsResponse(classId, totalSessions, endedSessions,
                new StatusCounts(present, late, leave, absent, pending), rate, RATE_BASIS, calendar);
    }

    private void recordCalendarSession(Map<LocalDate, AttendanceSession> map, AttendanceSession session, YearMonth month) {
        if (session.getDate().getYear() != month.getYear()
                || session.getDate().getMonthValue() != month.getMonthValue()) {
            return;
        }
        AttendanceSession previous = map.get(session.getDate());
        if (previous == null || session.getStartTime().isAfter(previous.getStartTime())
                || (session.getStartTime().equals(previous.getStartTime())
                && session.getId() != null && previous.getId() != null && session.getId() > previous.getId())) {
            map.put(session.getDate(), session);
        }
    }

    private Classroom requireOwner(Long classId, Long teacherId) {
        Classroom classroom = classroomRepository.findById(classId)
                .orElseThrow(() -> new ResourceNotFoundException("Classroom not found: " + classId));
        User user = userRepository.findById(teacherId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + teacherId));
        if (user.getRole() != Role.TEACHER || !classroom.getTeacher().getId().equals(teacherId)) {
            throw new ForbiddenException("Only the classroom teacher can view class statistics");
        }
        return classroom;
    }

    private LocalDate parseDate(String value, LocalDate fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException exception) {
            throw new BadRequestException("Date format must be yyyy-MM-dd");
        }
    }

    private YearMonth parseMonth(String value) {
        if (value == null || value.isBlank()) {
            return YearMonth.now(clock);
        }
        try {
            return YearMonth.parse(value.trim(), DateTimeFormatter.ofPattern("yyyy-MM"));
        } catch (DateTimeParseException exception) {
            throw new BadRequestException("Month format must be yyyy-MM");
        }
    }

    private double percentage(int numerator, int denominator) {
        if (denominator <= 0) {
            return 0.0;
        }
        return Math.round((numerator * 10000.0) / denominator) * 100.0 / 10000.0;
    }
}
