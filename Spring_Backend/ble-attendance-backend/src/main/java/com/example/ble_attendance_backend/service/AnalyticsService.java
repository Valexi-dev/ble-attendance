// 文件作用：考勤统计业务层——教师端班级统计（总览/环形图/趋势/排行/缺勤预警）与学生端个人统计（总览/环形图/月历）。
// 关联入口：ClassroomController 的 /stats 与 /attendance/me/stats 接口；数据来自场次、考勤记录与成员关系表。
// 【答辩定位：统计】教师班级统计与学生个人统计业务层。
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
// @Service：统计口径见类注释；注入各仓库与业务时钟 Clock，所有查询在只读事务内执行。
@Service
public class AnalyticsService {
// RATE_BASIS：返回给前端的到课率口径说明文案（前端直接展示）。
    public static final String RATE_BASIS = "到课率=(出勤+迟到)/(出勤+迟到+请假+缺勤)，仅统计已结束场次；进行中未签到记为待签到";
    private final ClassroomRepository classroomRepository;
    private final ClassroomMembershipRepository membershipRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceRecordRepository recordRepository;
    private final UserRepository userRepository;
    private final Clock clock;

// 构造函数：注入仓库与 Clock（AttendanceClockConfig 提供）。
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

// 【答辩定位：统计】teacherStats：仅任课教师可调用。
// 参数：from/to 为 yyyy-MM-dd，to 默认今天、from 默认 to 往前 29 天；from 晚于 to 或 ChronoUnit.DAYS.between(from, to) 超过 366（两端日期差大于 366 天，不是含首尾共 366 天）抛 400。
// 计算：按日期区间取场次，区分已结束/进行中；只统计已结束场次的真实记录，进行中未签到未更正计入 pending；
// 输出：总体计数、到课率、环形图、逐日趋势、学生排行（含是否当前成员）、连续缺勤 >=2 次预警（按连续次数倒序）。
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
// 遍历区间内场次：用 AttendanceService.isEnded 判断是否已结束（教师已结束或已过结束时刻），并统计每天已结束场次数。
        for (AttendanceSession session : sessions) {
            if (AttendanceService.isEnded(session, now)) {
                endedSessionIds.add(session.getId());
                endedSessionsByDate.merge(session.getDate(), 1, Integer::sum);
            } else {
                ongoingSessionIds.add(session.getId());
            }
        }
// 取该班全部考勤记录，仅保留属于已结束场次的记录进入统计；其余场次记录不参与比率计算。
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
// 初始化区间内每一天的趋势数组（[出勤,迟到,请假,缺勤,未使用]），保证无场次的日期也输出 0 值趋势点。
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
// 进行中场次的待签到计数：仅对真实存在的记录中 effectiveStatus(false)==PENDING 的计数，不为缺记录成员虚构待定。
        // 进行中：只对非结束场次的真实记录统计待签到（手工更正例外按实际状态展示，不虚构当前成员缺勤）
        if (records != null) {
            for (AttendanceRecord record : records) {
                if (ongoingSessionIds.contains(record.getSession().getId())
                        && record.effectiveStatus(false) == AttendanceStatus.PENDING) {
                    pending++;
                }
            }
        }
// 到课率 = (出勤 + 迟到) / (出勤 + 迟到 + 请假 + 缺勤)，分母为 0 时返回 0。
        int denominator = present + late + leave + absent;
        double rate = percentage(present + late, denominator);
        StatusCounts totals = new StatusCounts(present, late, leave, absent, pending);
// 环形图四段（出勤/迟到/请假/缺勤），key 使用小写以匹配前端配色表。
        List<DonutSegment> donut = List.of(
                new DonutSegment("present", "出勤", present, percentage(present, denominator)),
                new DonutSegment("late", "迟到", late, percentage(late, denominator)),
                new DonutSegment("leave", "请假", leave, percentage(leave, denominator)),
                new DonutSegment("absent", "缺勤", absent, percentage(absent, denominator)));
// 趋势点：每个日期输出已结束场次数、四状态人数与当日到课率。
        List<TrendPoint> trend = new ArrayList<>();
        for (Map.Entry<LocalDate, int[]> entry : trendByDate.entrySet()) {
            int[] day = entry.getValue();
            int endedCount = endedSessionsByDate.getOrDefault(entry.getKey(), 0);
            int dayPresent = day[0], dayLate = day[1], dayLeave = day[2], dayAbsent = day[3];
            int dayDenom = dayPresent + dayLate + dayLeave + dayAbsent;
            trend.add(new TrendPoint(entry.getKey().toString(), endedCount, dayPresent, dayLate, dayLeave, dayAbsent,
                    percentage(dayPresent + dayLate, dayDenom)));
        }
// 当前在班成员 id 集合（用于排行中标记 currentMember，成员数单独按当前成员关系计数）。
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
// 按学生聚合已结束场次记录：计算个人四状态计数与到课率生成排行；同时从最新记录往前数连续 ABSENT 次数生成缺勤预警。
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
// 连续缺勤计算：记录已按场次日期+开始时间升序，从最后一条往前连续 ABSENT 计数，遇到非缺勤停止；lastAbsent 记录最近一次缺勤日期。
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
// 排行排序：到课率降序 -> 总场次降序 -> 姓名升序；预警按连续缺勤次数降序。
        ranking.sort(Comparator.comparingDouble(StudentRanking::attendanceRate).reversed()
                .thenComparing(Comparator.comparingInt(StudentRanking::total).reversed())
                .thenComparing(r -> r.name() == null ? "" : r.name()));
        warnings.sort(Comparator.comparingInt(AbsenceWarning::consecutiveAbsent).reversed());
        int currentMemberCount = members == null ? 0 : members.size();
        return new TeacherStatsResponse(classId, classroom.getName(), from.toString(), to.toString(), currentMemberCount,
                sessions.size(), endedSessionIds.size(), ongoingSessionIds.size(), totals, rate, RATE_BASIS, donut,
                trend, ranking, warnings);
    }

// 【答辩定位：统计】studentStats：仅学生本人可查看（actorId 必须等于 studentId 且角色 STUDENT 且是该班成员）。
// 规则：已结束场次以当场记录为准（无记录跳过不虚构缺勤）；未结束场次只统计已存在记录或加入班级之后日期的场次，缺记录记 PENDING；
// month 参数格式 yyyy-MM，默认当前月；输出总场次/已结束场次/状态计数/到课率与整月每日状态月历（无场次 NONE、进行中待定 PENDING）。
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
// 查询成员关系以获取加入日期（用于判断进行中场次是否应计入该生），并解析统计月份。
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
// 遍历班级全部场次（含区间外，仅用于月历过滤）：分别处理已结束与未结束场次。
        if (sessions != null) {
            for (AttendanceSession session : sessions) {
                boolean ended = AttendanceService.isEnded(session, now);
                AttendanceRecord record = recordBySession.get(session.getId());
// 已结束场次：无记录视为未参与并跳过；有记录则计入总场次与状态计数，并登记到月历（同一天多场取开始时间最晚、id 最大的一场）。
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
// 未结束场次：有记录或场次日期不早于加入日期才计入；无记录或记录为 PENDING 时计入待签到。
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
// 个人到课率与状态计数汇总。
        int denom = present + late + leave + absent;
        double rate = percentage(present + late, denom);
// 生成整月月历：无场次 NONE；已结束无记录 NONE（带 sessionId）；无记录 PENDING；有记录按 effectiveStatus 输出状态名，PENDING 标记 pending=true。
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

// recordCalendarSession：只登记属于目标月份的场次；同一天多场时保留开始时间更晚（相同则 id 更大）的一场。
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

// requireOwner：校验班级存在、用户存在、角色 TEACHER 且为任课教师，否则 404/403。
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

// parseDate：空值返回默认日期；格式非 yyyy-MM-dd 抛 400。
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

// parseMonth：空值返回时钟当前月；格式非 yyyy-MM 抛 400。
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

// percentage：百分比保留 2 位小数（内部按万分比四舍五入），分母 <=0 返回 0。
    private double percentage(int numerator, int denominator) {
        if (denominator <= 0) {
            return 0.0;
        }
        return Math.round((numerator * 10000.0) / denominator) * 100.0 / 10000.0;
    }
}
