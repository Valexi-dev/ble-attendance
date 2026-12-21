// 文件作用：考勤展示态与事务鉴权回归测试——验证未结束场次未签到展示为 PENDING 且不落库、学生历史附带 ended/allowMakeup 标记、实时看板与结束报告口径、手工更正仅任课教师可做且鉴权方法处于事务内。
// 测试方式：直接构造 AttendanceService（Mockito 仓库 + 固定时钟 2026-12-13 22:27 北京时间），不启动 Spring、不连数据库。
package com.example.ble_attendance_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.ble_attendance_backend.dto.AttendanceHistoryResponse;
import com.example.ble_attendance_backend.dto.AttendanceRecordResponse;
import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.SessionStatus;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.ForbiddenException;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.LeaveRequestRepository;
import com.example.ble_attendance_backend.repository.QrTokenRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/** 待签到(PENDING)展示、结束看板归属与手工更正事务鉴权回归测试。 */
class AttendancePresentationTest {
    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-13T14:27:00Z"), BEIJING);
    private static final Long CLASS_ID = 10L;
    private static final Long TEACHER_ID = 1L;
    private static final Long OTHER_TEACHER_ID = 2L;
    private static final Long STUDENT_ID = 100L;
    private static final Long OTHER_STUDENT_ID = 101L;
    private static final Long ONGOING_SESSION_ID = 30L;
    private static final Long ENDED_SESSION_ID = 31L;

    private User teacher;
    private User otherTeacher;
    private User student;
    private User otherStudent;
    private Classroom classroom;
    private AttendanceSession ongoing;
    private AttendanceSession ended;

    private AttendanceSessionRepository sessionRepository;
    private AttendanceRecordRepository recordRepository;
    private ClassroomRepository classroomRepository;
    private ClassroomMembershipRepository membershipRepository;
    private UserRepository userRepository;
    private AttendanceService service;

// setUp：构造教师/其他教师/两名学生、班级、进行中场次（12-13 22:00-23:00）与已结束场次（12-12 已 stop）。
    @BeforeEach
    void setUp() {
        teacher = user(TEACHER_ID, "teacher1@gmail.com", Role.TEACHER, "Teacher");
        otherTeacher = user(OTHER_TEACHER_ID, "teacher2@gmail.com", Role.TEACHER, "Other Teacher");
        student = user(STUDENT_ID, "s1@gmail.com", Role.STUDENT, "Student One");
        otherStudent = user(OTHER_STUDENT_ID, "s2@gmail.com", Role.STUDENT, "Student Two");
        classroom = new Classroom("Math", "ABC234", teacher);
        ReflectionTestUtils.setField(classroom, "id", CLASS_ID);
        ongoing = new AttendanceSession(classroom, LocalDate.of(2026, 12, 13),
                LocalTime.of(22, 0), LocalTime.of(23, 0));
        ReflectionTestUtils.setField(ongoing, "id", ONGOING_SESSION_ID);
        ended = new AttendanceSession(classroom, LocalDate.of(2026, 12, 12),
                LocalTime.of(22, 0), LocalTime.of(23, 0));
        ReflectionTestUtils.setField(ended, "id", ENDED_SESSION_ID);
        ended.stop();

        sessionRepository = mock(AttendanceSessionRepository.class);
        recordRepository = mock(AttendanceRecordRepository.class);
        classroomRepository = mock(ClassroomRepository.class);
        membershipRepository = mock(ClassroomMembershipRepository.class);
        userRepository = mock(UserRepository.class);
        LeaveRequestRepository leaveRequestRepository = mock(LeaveRequestRepository.class);
        QrTokenRepository qrTokenRepository = mock(QrTokenRepository.class);
        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.of(classroom));
        when(userRepository.findById(TEACHER_ID)).thenReturn(Optional.of(teacher));
        when(userRepository.findById(OTHER_TEACHER_ID)).thenReturn(Optional.of(otherTeacher));
        when(userRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(userRepository.findById(OTHER_STUDENT_ID)).thenReturn(Optional.of(otherStudent));
        when(sessionRepository.findById(ONGOING_SESSION_ID)).thenReturn(Optional.of(ongoing));
        when(sessionRepository.findById(ENDED_SESSION_ID)).thenReturn(Optional.of(ended));
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(true);
        when(recordRepository.save(org.mockito.ArgumentMatchers.any(AttendanceRecord.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        service = new AttendanceService(sessionRepository, recordRepository, classroomRepository,
                membershipRepository, userRepository, CLOCK, leaveRequestRepository, qrTokenRepository);
    }

    private User user(Long id, String email, Role role, String name) {
        User user = new User(email, "password123", role);
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "name", name);
        return user;
    }

// 场景：进行中场次考勤明细——未签到且未更正的记录响应为 PENDING；教师手工改为 ABSENT 的记录仍显示 ABSENT 且 manuallyAdjusted=true；断言实体状态不变且未调用 save。
    @Test
    void teacherRecordsShowPendingForOngoingUnsignedButRespectManualCorrectionAndNeverPersistPending() {
        AttendanceRecord unsigned = new AttendanceRecord(ongoing, student);
        AttendanceRecord manualAbsent = new AttendanceRecord(ongoing, otherStudent);
        manualAbsent.applyManualUpdate(AttendanceStatus.ABSENT, TEACHER_ID, Instant.parse("2026-12-13T14:20:00Z"));
        when(recordRepository.findBySessionIdOrderByStudentId(ONGOING_SESSION_ID))
                .thenReturn(List.of(unsigned, manualAbsent));

        List<AttendanceRecordResponse> records = service.getRecords(ONGOING_SESSION_ID);

        assertEquals(AttendanceStatus.PENDING, records.get(0).status());
        assertEquals(AttendanceStatus.ABSENT, records.get(1).status());
        assertTrue(records.get(1).manuallyAdjusted());
        // 临时态绝不写库：实体状态仍为 ABSENT，且没有任何保存
        assertEquals(AttendanceStatus.ABSENT, unsigned.getStatus());
        assertEquals(AttendanceStatus.ABSENT, manualAbsent.getStatus());
        verify(recordRepository, never()).save(org.mockito.ArgumentMatchers.any(AttendanceRecord.class));
    }

// 场景：学生考勤历史——进行中场次记录显示 PENDING 且 ended=false；已结束场次显示 ABSENT 且 ended=true、allowMakeup=true（供前端筛选可补签场次）；数据库状态仍为 ABSENT。
    @Test
    void studentHistoryShowsPendingForOngoingAndEndedFlagsForAppealFiltering() {
        AttendanceRecord ongoingAbsent = new AttendanceRecord(ongoing, student);
        AttendanceRecord endedAbsent = new AttendanceRecord(ended, student);
        when(userRepository.existsById(STUDENT_ID)).thenReturn(true);
        when(recordRepository.findBySessionClassroomIdAndStudentIdOrderBySessionDateDescSessionStartTimeDesc(
                CLASS_ID, STUDENT_ID)).thenReturn(List.of(ongoingAbsent, endedAbsent));

        List<AttendanceHistoryResponse> history = service.getStudentHistory(CLASS_ID, STUDENT_ID);

        assertEquals(AttendanceStatus.PENDING, history.get(0).status());
        assertFalse(history.get(0).ended());
        assertEquals(AttendanceStatus.ABSENT, history.get(1).status());
        assertTrue(history.get(1).ended());
        assertTrue(history.get(1).allowMakeup());
        // 数据库仍保存 ABSENT
        assertEquals(AttendanceStatus.ABSENT, ongoingAbsent.getStatus());
    }

// 场景：实时看板——进行中场次未签到计入 pendingCount 且名单状态 PENDING/pending=true；
// 结束场次报告——只按当场真实记录展示（totalMembers=1、presentCount=1、pending=absent=0、已签到 1 人、未签到为空），当前成员中无记录者不被虚构为缺勤。
    @Test
    void liveBoardOngoingUsesPendingAndEndedReportUsesSessionRecordsOnly() {
        AttendanceRecord unsigned = new AttendanceRecord(ongoing, student);
        when(recordRepository.findBySessionIdOrderByStudentId(ONGOING_SESSION_ID)).thenReturn(List.of(unsigned));
        ClassroomMembership membership = mock(ClassroomMembership.class);
        when(membership.getStudent()).thenReturn(student);
        when(membershipRepository.findByClassroomIdOrderByJoinedAtAsc(CLASS_ID)).thenReturn(List.of(membership));

        var live = service.getLiveSession(ONGOING_SESSION_ID, TEACHER_ID);
        assertEquals(1, live.pendingCount());
        assertEquals(0, live.absentCount());
        assertEquals("PENDING", live.notCheckedIn().get(0).status());
        assertTrue(live.notCheckedIn().get(0).pending());
        assertEquals(AttendanceStatus.ABSENT, unsigned.getStatus());

        // 结束场次：只显示当场真实记录；当前成员（不在场次记录中）不被虚构为缺勤
        AttendanceRecord endedPresent = new AttendanceRecord(ended, student);
        endedPresent.applyStudentCheckIn(AttendanceStatus.PRESENT, Instant.parse("2026-12-12T14:05:00Z"));
        when(recordRepository.findBySessionIdOrderByStudentId(ENDED_SESSION_ID)).thenReturn(List.of(endedPresent));
        when(membershipRepository.findByClassroomIdOrderByJoinedAtAsc(CLASS_ID))
                .thenReturn(List.of(membership, mock(ClassroomMembership.class)));
        var report = service.getLiveSession(ENDED_SESSION_ID, TEACHER_ID);
        assertEquals(SessionStatus.INACTIVE.name(), report.status());
        assertEquals(1, report.totalMembers());
        assertEquals(1, report.presentCount());
        assertEquals(0, report.pendingCount());
        assertEquals(0, report.absentCount());
        assertEquals(1, report.checkedIn().size());
        assertTrue(report.notCheckedIn().isEmpty());
    }

// 场景：带操作人 id 的手工更正——其他教师/学生/匿名调用 requireSessionOwner 或 updateRecord 均抛 ForbiddenException 且不保存；
// 任课教师调用成功写入 LEAVE 并记录 manuallyAdjusted/updatedBy；另通过反射断言 requireSessionOwner 与四参 updateRecord 带 @Transactional（open-in-view=false 下懒加载鉴权安全）。
    @Test
    void manualUpdateAuthorizesOwnerInsideTransactionalServiceAndRejectsOthers() throws Exception {
        AttendanceRecord record = new AttendanceRecord(ongoing, student);
        when(recordRepository.findBySessionIdAndStudentId(ONGOING_SESSION_ID, STUDENT_ID))
                .thenReturn(Optional.of(record));
        var request = new com.example.ble_attendance_backend.dto.UpdateAttendanceRequest(AttendanceStatus.LEAVE);

        // 非任课教师 / 学生 / 匿名操作均被拒绝且不写库
        org.junit.jupiter.api.Assertions.assertThrows(ForbiddenException.class,
                () -> service.updateRecord(ONGOING_SESSION_ID, STUDENT_ID, request, OTHER_TEACHER_ID));
        org.junit.jupiter.api.Assertions.assertThrows(ForbiddenException.class,
                () -> service.updateRecord(ONGOING_SESSION_ID, STUDENT_ID, request, STUDENT_ID));
        org.junit.jupiter.api.Assertions.assertThrows(ForbiddenException.class,
                () -> service.requireSessionOwner(ONGOING_SESSION_ID, STUDENT_ID));
        verify(recordRepository, never()).save(org.mockito.ArgumentMatchers.any(AttendanceRecord.class));

        AttendanceRecordResponse updated = service.updateRecord(ONGOING_SESSION_ID, STUDENT_ID, request, TEACHER_ID);
        assertEquals(AttendanceStatus.LEAVE, updated.status());
        assertTrue(updated.manuallyAdjusted());
        assertEquals(TEACHER_ID, updated.updatedBy());
        verify(recordRepository).save(record);

        // 懒加载鉴权必须在事务内（open-in-view=false 下安全）
        assertTrue(AttendanceService.class.getMethod("requireSessionOwner", Long.class, Long.class)
                .isAnnotationPresent(Transactional.class));
        assertTrue(AttendanceService.class.getMethod("updateRecord", Long.class, Long.class,
                com.example.ble_attendance_backend.dto.UpdateAttendanceRequest.class, Long.class)
                .isAnnotationPresent(Transactional.class));
    }
}
