// 文件作用：统计口径与 Excel 导出回归测试——验证教师/学生统计只算已结束场次真实记录、进行中未签到记待签到不计入到课率、连续缺勤预警、月历状态、已退班学生历史保留、新成员不虚构缺勤，以及 xlsx 是真实 ZIP 且 XML 特殊字符被转义。
// 测试方式：Mockito 仓库 + 固定北京时间时钟（2026-12-13 22:27），构造真实 AnalyticsService 与 ExcelExportService。
package com.example.ble_attendance_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.ble_attendance_backend.dto.AnalyticsDtos.CalendarDay;
import com.example.ble_attendance_backend.dto.AnalyticsDtos.StudentStatsResponse;
import com.example.ble_attendance_backend.dto.AnalyticsDtos.TeacherStatsResponse;
import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AnalyticsAndExportTest {
    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-13T14:27:00Z"), BEIJING);
    private static final Long CLASS_ID = 10L;
    private static final Long TEACHER_ID = 1L;

    private User teacher;
    private User student1;
    private User student2;
    private Classroom classroom;
    private AttendanceSession ended1;
    private AttendanceSession ended2;
    private AttendanceSession ongoing;

    private ClassroomRepository classroomRepository;
    private ClassroomMembershipRepository membershipRepository;
    private AttendanceSessionRepository sessionRepository;
    private AttendanceRecordRepository recordRepository;
    private UserRepository userRepository;
    private AnalyticsService analyticsService;
    private ExcelExportService excelExportService;

// setUp：构造教师、两名学生（Bob 姓名含 & 与 < 用于验证 XML 转义）、班级；
// 场次 ended1（12-11 已结束）、ended2（12-12 已结束）、ongoing（12-13 22:00-23:00 进行中）；配置 6 条考勤记录与仓库 stub。
    @BeforeEach
    void setUp() {
        teacher = user(TEACHER_ID, "teacher1@gmail.com", Role.TEACHER, "Teacher", null);
        student1 = user(101L, "s1@gmail.com", Role.STUDENT, "Alice", "2026001");
        student2 = user(102L, "s2@gmail.com", Role.STUDENT, "Bob & <B>", "2026002");
        classroom = new Classroom("Math", "ABC234", teacher);
        ReflectionTestUtils.setField(classroom, "id", CLASS_ID);

        ended1 = session(30L, LocalDate.of(2026, 12, 11), LocalTime.of(22, 0), LocalTime.of(23, 0), true);
        ended2 = session(31L, LocalDate.of(2026, 12, 12), LocalTime.of(22, 0), LocalTime.of(23, 0), false);
        ongoing = session(32L, LocalDate.of(2026, 12, 13), LocalTime.of(22, 0), LocalTime.of(23, 0), false);

        classroomRepository = mock(ClassroomRepository.class);
        membershipRepository = mock(ClassroomMembershipRepository.class);
        sessionRepository = mock(AttendanceSessionRepository.class);
        recordRepository = mock(AttendanceRecordRepository.class);
        userRepository = mock(UserRepository.class);

        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.of(classroom));
        when(userRepository.findById(TEACHER_ID)).thenReturn(Optional.of(teacher));
        when(userRepository.findById(101L)).thenReturn(Optional.of(student1));
        when(userRepository.findById(102L)).thenReturn(Optional.of(student2));
        ClassroomMembership m1 = new ClassroomMembership(classroom, student1);
        ClassroomMembership m2 = new ClassroomMembership(classroom, student2);
        when(membershipRepository.findByClassroomIdOrderByJoinedAtAsc(CLASS_ID)).thenReturn(List.of(m1, m2));
        when(membershipRepository.findByClassroomIdAndStudentId(CLASS_ID, 101L)).thenReturn(Optional.of(m1));
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, 101L)).thenReturn(true);

        AttendanceRecord r1 = record(ended1, student1, AttendanceStatus.PRESENT);
        AttendanceRecord r2 = record(ended1, student2, AttendanceStatus.ABSENT);
        AttendanceRecord r3 = record(ended2, student1, AttendanceStatus.PRESENT);
        AttendanceRecord r4 = record(ended2, student2, AttendanceStatus.ABSENT);
        AttendanceRecord r5 = record(ongoing, student1, AttendanceStatus.PRESENT);
        AttendanceRecord r6 = record(ongoing, student2, AttendanceStatus.ABSENT);
        when(recordRepository.findBySessionClassroomId(CLASS_ID)).thenReturn(List.of(r1, r2, r3, r4, r5, r6));
        when(recordRepository.findBySessionClassroomIdAndStudentIdOrderBySessionDateDescSessionStartTimeDesc(CLASS_ID, 101L))
                .thenReturn(List.of(r5, r3, r1));
        when(recordRepository.findBySessionIdOrderByStudentId(30L)).thenReturn(List.of(r1, r2));
        when(sessionRepository.findById(30L)).thenReturn(Optional.of(ended1));
        when(sessionRepository.findByClassroomIdAndDateBetweenOrderByDateAscStartTimeAsc(
                CLASS_ID, LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 13)))
                .thenReturn(List.of(ended1, ended2, ongoing));
        when(sessionRepository.findByClassroomIdOrderByDateDescStartTimeDesc(CLASS_ID))
                .thenReturn(List.of(ongoing, ended2, ended1));

        analyticsService = new AnalyticsService(classroomRepository, membershipRepository, sessionRepository,
                recordRepository, userRepository, CLOCK);
        excelExportService = new ExcelExportService(classroomRepository, membershipRepository, sessionRepository,
                recordRepository, userRepository, CLOCK);
    }

    private User user(Long id, String email, Role role, String name, String studentNo) {
        User user = new User(email, "password123", role);
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "name", name);
        ReflectionTestUtils.setField(user, "studentNo", studentNo);
        return user;
    }

    private AttendanceSession session(Long id, LocalDate date, LocalTime start, LocalTime end, boolean stopped) {
        AttendanceSession session = new AttendanceSession(classroom, date, start, end);
        ReflectionTestUtils.setField(session, "id", id);
        if (stopped) {
            session.stop();
        }
        return session;
    }

    private AttendanceRecord record(AttendanceSession session, User student, AttendanceStatus status) {
        AttendanceRecord record = new AttendanceRecord(session, student);
        record.setStatus(status);
        return record;
    }

// 场景：教师统计 12-11~12-13——成员数 2、场次 3（已结束 2、进行中 1）；总体出勤 2、缺勤 2、待签到 1；到课率 50%；
// 排行 Alice 100% 第一、Bob 0% 第二且连续缺勤 2 次触发预警；趋势 3 天每天已结束场次数正确；口径说明包含“已结束”。
    @Test
    void teacherStatsExcludeOngoingPendingFromRateAndWarnConsecutiveAbsence() {
        TeacherStatsResponse stats = analyticsService.teacherStats(CLASS_ID, TEACHER_ID, "2026-12-11", "2026-12-13");

        assertEquals(2, stats.memberCount());
        assertEquals(3, stats.sessionCount());
        assertEquals(2, stats.endedSessionCount());
        assertEquals(1, stats.ongoingSessionCount());
        assertEquals(2, stats.totals().present());
        assertEquals(2, stats.totals().absent());
        assertEquals(1, stats.totals().pending());
        assertEquals(50.0, stats.attendanceRate());
        // 排行：Alice 100%，Bob 0%
        assertEquals(101L, stats.ranking().get(0).studentId());
        assertEquals(100.0, stats.ranking().get(0).attendanceRate());
        assertEquals(102L, stats.ranking().get(1).studentId());
        assertEquals(0.0, stats.ranking().get(1).attendanceRate());
        // Bob 连续两次缺勤预警
        assertEquals(1, stats.absenceWarnings().size());
        assertEquals(102L, stats.absenceWarnings().get(0).studentId());
        assertEquals(2, stats.absenceWarnings().get(0).consecutiveAbsent());
        // 趋势覆盖日期范围，按天统计已结束场次，进行中待签到不计入缺勤率
        assertEquals(3, stats.trend().size());
        assertEquals(1, stats.trend().get(0).endedSessions());
        assertEquals(1, stats.trend().get(1).endedSessions());
        assertEquals(0, stats.trend().get(2).endedSessions());
        assertTrue(stats.rateBasis().contains("已结束"));
    }

// 场景：学生统计 2026-12——总场次 3、已结束 2；出勤 2、缺勤 0、待签到 1（进行中未签到不落库）；到课率 100%；
// 月历 12-13 为 PENDING/pending=true，12-11 为 PRESENT。
    @Test
    void studentStatsShowPendingForOngoingUnsignedAndMonthlyCalendar() {
        // 学生1在已结束场次出勤、进行中场次尚未签到
        AttendanceRecord endedFirst = record(ended1, student1, AttendanceStatus.PRESENT);
        AttendanceRecord endedSecond = record(ended2, student1, AttendanceStatus.PRESENT);
        AttendanceRecord ongoingAbsent = record(ongoing, student1, AttendanceStatus.ABSENT);
        when(recordRepository.findBySessionClassroomIdAndStudentIdOrderBySessionDateDescSessionStartTimeDesc(CLASS_ID, 101L))
                .thenReturn(List.of(ongoingAbsent, endedSecond, endedFirst));

        StudentStatsResponse stats = analyticsService.studentStats(CLASS_ID, 101L, 101L, "2026-12");

        assertEquals(3, stats.totalSessions());
        assertEquals(2, stats.endedSessions());
        assertEquals(2, stats.counts().present());
        assertEquals(0, stats.counts().absent());
        assertEquals(1, stats.counts().pending());
        assertEquals(100.0, stats.attendanceRate());
        CalendarDay day13 = stats.calendar().stream().filter(d -> d.date().equals("2026-12-13")).findFirst().orElseThrow();
        assertTrue(day13.pending());
        assertEquals("PENDING", day13.status());
        CalendarDay day11 = stats.calendar().stream().filter(d -> d.date().equals("2026-12-11")).findFirst().orElseThrow();
        assertEquals("PRESENT", day11.status());
    }

// 场景：单场次导出——文件名为 attendance-session-30.xlsx；解压 ZIP 验证包含 [Content_Types].xml、xl/workbook.xml、xl/worksheets/sheet1.xml；
// 工作表含姓名 Alice、学号 2026001，且 Bob & <B> 被转义为 Bob &amp; &lt;B&gt;；escapeXml 单元断言。
    @Test
    void xlsxIsRealZipWithEscapedData() throws Exception {
        ExcelExportService.ExcelFile file = excelExportService.exportSession(30L, TEACHER_ID);
        assertEquals("attendance-session-30.xlsx", file.filename());
        Set<String> entries = new HashSet<>();
        String sheet = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file.content()), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entries.add(entry.getName());
                if ("xl/worksheets/sheet1.xml".equals(entry.getName())) {
                    sheet = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        assertTrue(entries.contains("[Content_Types].xml"));
        assertTrue(entries.contains("xl/workbook.xml"));
        assertTrue(entries.contains("xl/worksheets/sheet1.xml"));
        assertTrue(sheet != null && sheet.contains("Alice") && sheet.contains("2026001"));
        assertTrue(sheet.contains("Bob &amp; &lt;B&gt;"));
        assertEquals("A&amp;B&lt;&lt;", ExcelExportService.escapeXml("A&B<<"));
    }

// 场景：班级汇总导出——文件名以 attendance-class-10- 开头；工作表含“到课率”“Alice”“待签到”以及 100.00%。
    @Test
    void classSummaryExportIncludesSessionsAndAttendanceRate() throws Exception {
        ClassroomMembership m1 = new ClassroomMembership(classroom, student1);
        ClassroomMembership m2 = new ClassroomMembership(classroom, student2);
        when(membershipRepository.findByClassroomIdOrderByJoinedAtAsc(CLASS_ID)).thenReturn(List.of(m1, m2));
        ExcelExportService.ExcelFile file = excelExportService.exportClassSummary(
                CLASS_ID, TEACHER_ID, "2026-12-11", "2026-12-13");
        assertTrue(file.filename().startsWith("attendance-class-10-"));
        String sheet = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file.content()), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            String found = null;
            while ((entry = zip.getNextEntry()) != null) {
                if ("xl/worksheets/sheet1.xml".equals(entry.getName())) {
                    found = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            sheet = found;
        }
        assertTrue(sheet != null && sheet.contains("到课率") && sheet.contains("Alice") && sheet.contains("待签到"));
        assertTrue(sheet.contains("100.00%"));
    }

// 场景：新成员（12-13 加入）月历——已结束且无记录的 12-11/12-12 为 NONE 不计缺勤；进行中 12-13 无记录为 PENDING；缺勤 0、到课率 0%。
    @Test
    void newMemberCalendarDoesNotFabricateAbsenceForEndedSessionsWithoutRecord() {
        ClassroomMembership m2 = new ClassroomMembership(classroom, student2);
        ReflectionTestUtils.setField(m2, "joinedAt", Instant.parse("2026-12-13T00:00:00Z"));
        when(membershipRepository.findByClassroomIdAndStudentId(CLASS_ID, 102L)).thenReturn(Optional.of(m2));
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, 102L)).thenReturn(true);
        when(recordRepository.findBySessionClassroomIdAndStudentIdOrderBySessionDateDescSessionStartTimeDesc(CLASS_ID, 102L))
                .thenReturn(List.of());

        StudentStatsResponse stats = analyticsService.studentStats(CLASS_ID, 102L, 102L, "2026-12");
        assertEquals(0, stats.counts().absent());
        assertEquals(1, stats.counts().pending());
        assertEquals(0, stats.endedSessions());
        assertEquals(0.0, stats.attendanceRate());
        CalendarDay day11 = stats.calendar().stream().filter(d -> d.date().equals("2026-12-11")).findFirst().orElseThrow();
        CalendarDay day12 = stats.calendar().stream().filter(d -> d.date().equals("2026-12-12")).findFirst().orElseThrow();
        CalendarDay day13 = stats.calendar().stream().filter(d -> d.date().equals("2026-12-13")).findFirst().orElseThrow();
        assertEquals("NONE", day11.status());
        assertEquals("NONE", day12.status());
        assertEquals("PENDING", day13.status());
        assertTrue(day13.pending());
    }

// 场景：进行中场次单场导出——未签到记录显示“待签到”且不出现“缺勤”。
    @Test
    void singleSessionExportShowsPendingForOngoingUnsigned() throws Exception {
        when(sessionRepository.findById(32L)).thenReturn(Optional.of(ongoing));
        when(recordRepository.findBySessionIdOrderByStudentId(32L))
                .thenReturn(List.of(record(ongoing, student1, AttendanceStatus.ABSENT)));
        ExcelExportService.ExcelFile file = excelExportService.exportSession(32L, TEACHER_ID);
        String sheet = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file.content()), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("xl/worksheets/sheet1.xml".equals(entry.getName())) {
                    sheet = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        assertTrue(sheet != null && sheet.contains("待签到"));
        assertTrue(!sheet.contains("缺勤"));
    }

// 场景：学生与教师到课率一致——仅已结束场次计入分母；已结束缺勤 1 场、进行中已签到 1 场 -> 双方到课率均 0%，学生缺勤 1、出勤 0、已结束 1、总场次 2、待签到 0。
    @Test
    void studentRateMatchesTeacherAndOnlyEndedRecordsCount() {
        // 已结束 1 场缺勤，进行中 1 场已签到；另一场已结束但无记录，不可虚构缺勤
        AttendanceRecord endedAbsent = record(ended1, student1, AttendanceStatus.ABSENT);
        AttendanceRecord ongoingSigned = record(ongoing, student1, AttendanceStatus.PRESENT);
        when(recordRepository.findBySessionClassroomId(CLASS_ID)).thenReturn(List.of(endedAbsent, ongoingSigned));
        when(recordRepository.findBySessionClassroomIdAndStudentIdOrderBySessionDateDescSessionStartTimeDesc(CLASS_ID, 101L))
                .thenReturn(List.of(ongoingSigned, endedAbsent));

        TeacherStatsResponse teacher = analyticsService.teacherStats(CLASS_ID, TEACHER_ID, "2026-12-11", "2026-12-13");
        StudentStatsResponse student = analyticsService.studentStats(CLASS_ID, 101L, 101L, "2026-12");

        assertEquals(0.0, teacher.attendanceRate());
        assertEquals(1, teacher.totals().absent());
        assertEquals(0, teacher.totals().present());
        assertEquals(0.0, student.attendanceRate());
        assertEquals(teacher.attendanceRate(), student.attendanceRate());
        assertEquals(1, student.counts().absent());
        assertEquals(0, student.counts().present());
        assertEquals(1, student.endedSessions());
        assertEquals(2, student.totalSessions());
        assertEquals(0, student.counts().pending());
    }

// 场景：已退班学生历史保留——当前成员只有新成员 New Bob，但已退班 Removed Alice 的 3 场出勤记录仍计入统计与导出（currentMember=false），新成员不虚构缺勤；
// 结束看板同样只按当场记录展示（已退班学生仍计入已签到），当前新成员不被虚构为缺勤。
    @Test
    void removedStudentHistoryIsKeptAndNewMemberGetsNoFabricatedAbsence() throws Exception {
        User removed = user(103L, "removed@gmail.com", Role.STUDENT, "Removed Alice", "2026103");
        User joined = user(104L, "joined@gmail.com", Role.STUDENT, "New Bob", "2026104");
        AttendanceSession old1 = session(40L, LocalDate.of(2026, 12, 8), LocalTime.of(22, 0), LocalTime.of(23, 0), true);
        AttendanceSession old2 = session(41L, LocalDate.of(2026, 12, 9), LocalTime.of(22, 0), LocalTime.of(23, 0), true);
        AttendanceSession old3 = session(42L, LocalDate.of(2026, 12, 10), LocalTime.of(22, 0), LocalTime.of(23, 0), true);
        AttendanceRecord a1 = record(old1, removed, AttendanceStatus.PRESENT);
        AttendanceRecord a2 = record(old2, removed, AttendanceStatus.PRESENT);
        AttendanceRecord a3 = record(old3, removed, AttendanceStatus.PRESENT);
        ClassroomMembership onlyJoined = new ClassroomMembership(classroom, joined);
        when(membershipRepository.findByClassroomIdOrderByJoinedAtAsc(CLASS_ID)).thenReturn(List.of(onlyJoined));
        when(sessionRepository.findByClassroomIdAndDateBetweenOrderByDateAscStartTimeAsc(
                CLASS_ID, LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 10)))
                .thenReturn(List.of(old1, old2, old3));
        when(recordRepository.findBySessionClassroomId(CLASS_ID)).thenReturn(List.of(a1, a2, a3));
        when(sessionRepository.findById(40L)).thenReturn(Optional.of(old1));
        when(recordRepository.findBySessionIdOrderByStudentId(40L)).thenReturn(List.of(a1));

        TeacherStatsResponse stats = analyticsService.teacherStats(CLASS_ID, TEACHER_ID, "2026-12-08", "2026-12-10");
        assertEquals(1, stats.memberCount());
        assertEquals(3, stats.totals().present());
        assertEquals(0, stats.totals().absent());
        assertEquals(0, stats.totals().pending());
        assertEquals(100.0, stats.attendanceRate());
        assertEquals(1, stats.ranking().size());
        assertEquals(103L, stats.ranking().get(0).studentId());
        assertEquals(3, stats.ranking().get(0).present());
        assertEquals(100.0, stats.ranking().get(0).attendanceRate());
        assertEquals(false, stats.ranking().get(0).currentMember());
        assertTrue(stats.absenceWarnings().isEmpty());

        ExcelExportService.ExcelFile file = excelExportService.exportClassSummary(
                CLASS_ID, TEACHER_ID, "2026-12-08", "2026-12-10");
        String sheet = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file.content()), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("xl/worksheets/sheet1.xml".equals(entry.getName())) {
                    sheet = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        assertTrue(sheet != null && sheet.contains("Removed Alice") && sheet.contains("New Bob"));
        assertTrue(sheet.contains("当前在班") && sheet.contains("未在班"));
        assertTrue(sheet.contains("100.00%"));
        assertTrue(sheet.contains("出勤"));
        // 新成员没有所选场次记录：显示未在班与 —，不能虚构缺勤或 0% 到课率
        assertTrue(!sheet.contains("缺勤"));
        assertTrue(sheet.contains("—"));

        // 结束看板按当场记录（已退班学生仍计入），不把当前新成员虚构为缺勤
        AttendanceService attendanceService = new AttendanceService(sessionRepository, recordRepository,
                classroomRepository, membershipRepository, userRepository, CLOCK);
        var live = attendanceService.getLiveSession(40L, TEACHER_ID);
        assertEquals(1, live.totalMembers());
        assertEquals(1, live.presentCount());
        assertEquals(0, live.pendingCount());
        assertEquals(0, live.absentCount());
        assertEquals(1, live.checkedIn().size());
        assertEquals(103L, live.checkedIn().get(0).studentId());
        assertTrue(live.notCheckedIn().isEmpty());
    }
}
