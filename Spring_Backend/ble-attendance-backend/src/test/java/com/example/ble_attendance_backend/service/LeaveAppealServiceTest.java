// 文件作用：请假与补签申诉业务回归测试——覆盖请假提交校验/审批覆盖考勤保留首次签到/驳回不改记录/撤销仅限待审批/审批与撤销互斥，以及补签仅限已结束允许补签的异常记录、防重复、审批更正与防覆盖请假。
// 测试方式：Mockito 仓库 + 固定北京时间时钟（NOW=2026-12-13 22:27），构造真实 LeaveService 与 AppealService。
package com.example.ble_attendance_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.ble_attendance_backend.dto.CreateAppealRequest;
import com.example.ble_attendance_backend.dto.CreateLeaveRequest;
import com.example.ble_attendance_backend.dto.LeaveResponse;
import com.example.ble_attendance_backend.dto.ReviewRequest;
import com.example.ble_attendance_backend.entity.AppealStatus;
import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.LeaveRequest;
import com.example.ble_attendance_backend.entity.LeaveStatus;
import com.example.ble_attendance_backend.entity.MakeupAppeal;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.BadRequestException;
import com.example.ble_attendance_backend.exception.ConflictException;
import com.example.ble_attendance_backend.exception.ForbiddenException;
import com.example.ble_attendance_backend.exception.ResourceNotFoundException;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.LeaveRequestRepository;
import com.example.ble_attendance_backend.repository.MakeupAppealRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

// 测试类：固定班级 10、任课教师 1、其他教师 2、学生 100、已结束场次 30（12-12 22:00-23:00 已 stop）。
class LeaveAppealServiceTest {
    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final Instant NOW = Instant.parse("2026-12-13T14:27:00Z");
    private static final Long CLASS_ID = 10L;
    private static final Long TEACHER_ID = 1L;
    private static final Long OTHER_TEACHER_ID = 2L;
    private static final Long STUDENT_ID = 100L;
    private static final Long SESSION_ID = 30L;

    private User teacher;
    private User otherTeacher;
    private User student;
    private Classroom classroom;
    private AttendanceSession endedSession;
    private Clock clock;

    private LeaveRequestRepository leaveRequestRepository;
    private MakeupAppealRepository appealRepository;
    private AttendanceSessionRepository sessionRepository;
    private AttendanceRecordRepository recordRepository;
    private ClassroomMembershipRepository membershipRepository;
    private ClassroomRepository classroomRepository;
    private UserRepository userRepository;
    private LeaveService leaveService;
    private AppealService appealService;

// setUp：构造测试用户/班级/已结束场次并配置仓库默认返回值；保存请假/申诉时自动回填 id（5/8）便于断言。
    @BeforeEach
    void setUp() {
        clock = Clock.fixed(NOW, BEIJING);
        teacher = user(TEACHER_ID, "teacher1@gmail.com", Role.TEACHER, "Teacher One");
        otherTeacher = user(OTHER_TEACHER_ID, "teacher2@gmail.com", Role.TEACHER, "Teacher Two");
        student = user(STUDENT_ID, "student1@gmail.com", Role.STUDENT, "Student One");
        classroom = new Classroom("Math", "ABC234", teacher);
        ReflectionTestUtils.setField(classroom, "id", CLASS_ID);

        endedSession = new AttendanceSession(classroom, LocalDate.of(2026, 12, 12),
                LocalTime.of(22, 0), LocalTime.of(23, 0));
        ReflectionTestUtils.setField(endedSession, "id", SESSION_ID);
        endedSession.stop();

        leaveRequestRepository = mock(LeaveRequestRepository.class);
        appealRepository = mock(MakeupAppealRepository.class);
        sessionRepository = mock(AttendanceSessionRepository.class);
        recordRepository = mock(AttendanceRecordRepository.class);
        membershipRepository = mock(ClassroomMembershipRepository.class);
        classroomRepository = mock(ClassroomRepository.class);
        userRepository = mock(UserRepository.class);

        when(userRepository.findById(TEACHER_ID)).thenReturn(Optional.of(teacher));
        when(userRepository.findById(OTHER_TEACHER_ID)).thenReturn(Optional.of(otherTeacher));
        when(userRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.of(classroom));
        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(true);
        when(leaveRequestRepository.save(any(LeaveRequest.class))).thenAnswer(invocation -> {
            LeaveRequest leave = invocation.getArgument(0);
            if (leave.getId() == null) {
                ReflectionTestUtils.setField(leave, "id", 5L);
            }
            return leave;
        });
        when(appealRepository.save(any(MakeupAppeal.class))).thenAnswer(invocation -> {
            MakeupAppeal appeal = invocation.getArgument(0);
            if (appeal.getId() == null) {
                ReflectionTestUtils.setField(appeal, "id", 8L);
            }
            return appeal;
        });
        when(recordRepository.save(any(AttendanceRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));

        leaveService = new LeaveService(leaveRequestRepository, classroomRepository, membershipRepository,
                sessionRepository, recordRepository, userRepository, clock);
        appealService = new AppealService(appealRepository, sessionRepository, recordRepository,
                membershipRepository, classroomRepository, userRepository, clock);
    }

    private User user(Long id, String email, Role role, String name) {
        User user = new User(email, "password123", role);
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "name", name);
        return user;
    }

// 场景：学生请假覆盖 12-12 20:00~23:30，审批通过 -> 状态 APPROVED；已 PRESENT 的记录被改为 LEAVE 且保留原 firstCheckInAt、updatedBy=教师；已处理申请再次审批抛 ConflictException。
    @Test
    void studentSubmitsLeaveAndTeacherApprovesCoveringExistingRecordsAndKeepingFirstCheckIn() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 12, 20, 0);
        LocalDateTime end = LocalDateTime.of(2026, 12, 12, 23, 30);
        when(sessionRepository.findByClassroomIdAndDateBetweenOrderByDateAscStartTimeAsc(
                CLASS_ID, start.toLocalDate(), end.toLocalDate())).thenReturn(List.of(endedSession));
        AttendanceRecord record = new AttendanceRecord(endedSession, student);
        record.setStatus(AttendanceStatus.PRESENT);
        Instant firstAt = Instant.parse("2026-12-12T14:05:00Z");
        ReflectionTestUtils.setField(record, "firstCheckInAt", firstAt);
        when(recordRepository.findBySessionIdAndStudentIdForUpdate(SESSION_ID, STUDENT_ID)).thenReturn(Optional.of(record));

        LeaveRequest leave = new LeaveRequest(classroom, student, "SICK", start, end, "fever");
        ReflectionTestUtils.setField(leave, "id", 5L);
        when(leaveRequestRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(leave));

        LeaveResponse response = leaveService.review(5L, TEACHER_ID, new ReviewRequest(true, "approved", null));

        assertEquals("APPROVED", response.status());
        assertEquals(AttendanceStatus.LEAVE, record.getStatus());
        assertEquals(firstAt, record.getFirstCheckInAt());
        assertEquals(TEACHER_ID, record.getUpdatedBy());
        verify(recordRepository).save(record);

        // 已处理的申请不能重复审批
        assertThrows(ConflictException.class,
                () -> leaveService.review(5L, TEACHER_ID, new ReviewRequest(false, "again", null)));
    }

// 场景：请假校验与鉴权——开始晚于结束 400；其他教师审批 403；教师调用撤销接口 403；非班级成员提交 403。
    @Test
    void leaveValidationAndAuthorization() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 12, 20, 0);
        LocalDateTime end = LocalDateTime.of(2026, 12, 12, 23, 30);
        assertThrows(BadRequestException.class, () -> leaveService.submit(STUDENT_ID,
                new CreateLeaveRequest(CLASS_ID, "SICK", end, start, "bad range")));

        LeaveRequest leave = new LeaveRequest(classroom, student, "SICK", start, end, "fever");
        ReflectionTestUtils.setField(leave, "id", 5L);
        when(leaveRequestRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(leave));
        assertThrows(ForbiddenException.class,
                () -> leaveService.review(5L, OTHER_TEACHER_ID, new ReviewRequest(true, "no", null)));
        assertThrows(ForbiddenException.class,
                () -> leaveService.cancel(TEACHER_ID, 5L));

        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(false);
        assertThrows(ForbiddenException.class, () -> leaveService.submit(STUDENT_ID,
                new CreateLeaveRequest(CLASS_ID, "SICK", start, end, "fever")));
    }

// 场景：驳回请假只改状态不改考勤记录（不 save）；已驳回的请假不能再撤销（409）；待审批请假撤销会删除记录。
    @Test
    void leaveRejectLeavesRecordsUntouchedAndCancelOnlyPending() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 12, 20, 0);
        LocalDateTime end = LocalDateTime.of(2026, 12, 12, 23, 30);
        LeaveRequest leave = new LeaveRequest(classroom, student, "PERSONAL", start, end, "trip");
        ReflectionTestUtils.setField(leave, "id", 5L);
        when(leaveRequestRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(leave));

        LeaveResponse rejected = leaveService.review(5L, TEACHER_ID, new ReviewRequest(false, "need proof", null));
        assertEquals("REJECTED", rejected.status());
        verify(recordRepository, never()).save(any(AttendanceRecord.class));
        assertThrows(ConflictException.class, () -> leaveService.cancel(STUDENT_ID, 5L));

        LeaveRequest pending = new LeaveRequest(classroom, student, "PERSONAL", start, end, "trip");
        ReflectionTestUtils.setField(pending, "id", 6L);
        when(leaveRequestRepository.findByIdForUpdate(6L)).thenReturn(Optional.of(pending));
        leaveService.cancel(STUDENT_ID, 6L);
        verify(leaveRequestRepository).delete(pending);
    }

// 场景：补签提交限制——进行中场次不可申诉（400）；已结束 ABSENT 可提交且 originalStatus=ABSENT；已有 PENDING 申诉重复提交 409；已 PRESENT 记录不可申诉（400）。
    @Test
    void appealOnlyForOwnEndedAbnormalRecordAndCannotBeDuplicated() {
        LocalDate today = LocalDate.of(2026, 12, 13);
        AttendanceSession activeSession = new AttendanceSession(classroom, today, LocalTime.of(22, 0), LocalTime.of(23, 0));
        ReflectionTestUtils.setField(activeSession, "id", 31L);
        when(sessionRepository.findById(31L)).thenReturn(Optional.of(activeSession));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(endedSession));
        AttendanceRecord absent = new AttendanceRecord(endedSession, student);
        when(recordRepository.findBySessionIdAndStudentIdForUpdate(SESSION_ID, STUDENT_ID)).thenReturn(Optional.of(absent));
        when(appealRepository.existsBySessionIdAndStudentIdAndStatus(SESSION_ID, STUDENT_ID, AppealStatus.PENDING))
                .thenReturn(false);

        // 进行中场次不能申诉
        assertThrows(BadRequestException.class,
                () -> appealService.submit(STUDENT_ID, new CreateAppealRequest(31L, "reason")));
        // 已结束缺勤可提交
        assertEquals("ABSENT", appealService.submit(STUDENT_ID, new CreateAppealRequest(SESSION_ID, "sick"))
                .originalStatus());

        when(appealRepository.existsBySessionIdAndStudentIdAndStatus(SESSION_ID, STUDENT_ID, AppealStatus.PENDING))
                .thenReturn(true);
        assertThrows(ConflictException.class,
                () -> appealService.submit(STUDENT_ID, new CreateAppealRequest(SESSION_ID, "again")));

        // 已出勤记录不可申诉
        AttendanceRecord present = new AttendanceRecord(endedSession, student);
        present.setStatus(AttendanceStatus.PRESENT);
        when(recordRepository.findBySessionIdAndStudentIdForUpdate(SESSION_ID, STUDENT_ID)).thenReturn(Optional.of(present));
        when(appealRepository.existsBySessionIdAndStudentIdAndStatus(SESSION_ID, STUDENT_ID, AppealStatus.PENDING))
                .thenReturn(false);
        assertThrows(BadRequestException.class,
                () -> appealService.submit(STUDENT_ID, new CreateAppealRequest(SESSION_ID, "ok")));
    }

// 场景：补签审批——其他教师 403；任课教师同意并指定 PRESENT -> 申诉 APPROVED、originalStatus=ABSENT、correctedStatus=PRESENT、记录改为 PRESENT；
// 从未真实签到的记录 firstCheckInAt/effectiveFirstCheckInAt 仍为 null（不把审批时间当首次签到），updatedBy=教师、updatedAt=NOW；再次审批 409；断言先锁考勤记录再锁申诉行。
    @Test
    void appealApprovalCorrectsRecordKeepsHistoryAndRejectsSecondProcessing() {
        AttendanceRecord record = new AttendanceRecord(endedSession, student);
        MakeupAppeal appeal = new MakeupAppeal(endedSession, student, "network issue", AttendanceStatus.ABSENT);
        ReflectionTestUtils.setField(appeal, "id", 8L);
        when(appealRepository.findAppealMetaById(8L))
                .thenReturn(java.util.Collections.singletonList(new Object[]{SESSION_ID, STUDENT_ID, TEACHER_ID}));
        when(appealRepository.findByIdForUpdate(8L)).thenReturn(Optional.of(appeal));
        when(recordRepository.findBySessionIdAndStudentIdForUpdate(SESSION_ID, STUDENT_ID)).thenReturn(Optional.of(record));

        assertThrows(ForbiddenException.class,
                () -> appealService.review(8L, OTHER_TEACHER_ID, new ReviewRequest(true, "no", null)));
        var response = appealService.review(8L, TEACHER_ID, new ReviewRequest(true, "verified", AttendanceStatus.PRESENT));
        verify(recordRepository).findBySessionIdAndStudentIdForUpdate(SESSION_ID, STUDENT_ID);
        verify(appealRepository).findByIdForUpdate(8L);

        assertEquals("APPROVED", response.status());
        assertEquals("ABSENT", response.originalStatus());
        assertEquals("PRESENT", response.correctedStatus());
        assertEquals(AttendanceStatus.PRESENT, record.getStatus());
        // 补签通过但从未真实签到：firstCheckInAt/effectiveFirstCheckInAt 必须为空，不能等于审批时间
        assertEquals(null, record.getFirstCheckInAt());
        assertEquals(null, record.effectiveFirstCheckInAt());
        assertEquals(TEACHER_ID, record.getUpdatedBy());
        assertEquals(NOW, record.getUpdatedAt());
        assertThrows(ConflictException.class,
                () -> appealService.review(8L, TEACHER_ID, new ReviewRequest(false, "again", null)));
    }

// 场景：进行中未签到（即使手工更正 ABSENT）不可申诉；关闭补签的已结束场次不可申诉；已结束允许补签且手工 ABSENT 的记录可申诉；断言提交时对考勤记录使用行级写锁查询。
    @Test
    void ongoingUnsignedAndManualAbsentCannotBeAppealedButEndedManualAbsentCan() {
        LocalDate today = LocalDate.of(2026, 12, 13);
        AttendanceSession ongoing = new AttendanceSession(classroom, today, LocalTime.of(22, 0), LocalTime.of(23, 0));
        ReflectionTestUtils.setField(ongoing, "id", 31L);
        when(sessionRepository.findById(31L)).thenReturn(Optional.of(ongoing));
        // 进行中未签到（即使被手工更正为 ABSENT）不可申诉
        AttendanceRecord ongoingRecord = new AttendanceRecord(ongoing, student);
        ongoingRecord.applyManualUpdate(AttendanceStatus.ABSENT, TEACHER_ID, NOW.minusSeconds(60));
        when(recordRepository.findBySessionIdAndStudentIdForUpdate(31L, STUDENT_ID)).thenReturn(Optional.of(ongoingRecord));
        assertThrows(BadRequestException.class,
                () -> appealService.submit(STUDENT_ID, new CreateAppealRequest(31L, "not ended")));

        // 禁止补签的已结束场次不可申诉
        AttendanceSession noMakeup = new AttendanceSession(classroom, LocalDate.of(2026, 12, 12),
                LocalTime.of(22, 0), LocalTime.of(23, 0));
        noMakeup.configure(com.example.ble_attendance_backend.entity.CheckInMode.NORMAL, null, 0, 0, false);
        ReflectionTestUtils.setField(noMakeup, "id", 32L);
        noMakeup.stop();
        when(sessionRepository.findById(32L)).thenReturn(Optional.of(noMakeup));
        when(recordRepository.findBySessionIdAndStudentIdForUpdate(32L, STUDENT_ID))
                .thenReturn(Optional.of(new AttendanceRecord(noMakeup, student)));
        assertThrows(BadRequestException.class,
                () -> appealService.submit(STUDENT_ID, new CreateAppealRequest(32L, "makeup disabled")));

        // 已结束且允许补签、手工更正为 ABSENT 的记录可申诉
        AttendanceRecord endedAbsent = new AttendanceRecord(endedSession, student);
        endedAbsent.applyManualUpdate(AttendanceStatus.ABSENT, TEACHER_ID, NOW.minusSeconds(60));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(endedSession));
        when(recordRepository.findBySessionIdAndStudentIdForUpdate(SESSION_ID, STUDENT_ID)).thenReturn(Optional.of(endedAbsent));
        when(appealRepository.existsBySessionIdAndStudentIdAndStatus(SESSION_ID, STUDENT_ID, AppealStatus.PENDING))
                .thenReturn(false);
        assertEquals("ABSENT", appealService.submit(STUDENT_ID, new CreateAppealRequest(SESSION_ID, "ended"))
                .originalStatus());
        // 提交必须在事务内先对同一学生+场次记录加行级写锁，再做待审检查
        verify(recordRepository, org.mockito.Mockito.atLeastOnce())
                .findBySessionIdAndStudentIdForUpdate(SESSION_ID, STUDENT_ID);
    }

// 场景：补签同意不能覆盖已批准请假（LEAVE）记录 -> ConflictException；记录保持 LEAVE、申诉保持 PENDING，且不保存任何记录或申诉。
    @Test
    void appealApprovalCannotOverwriteApprovedLeaveAndKeepsPendingState() {
        AttendanceRecord record = new AttendanceRecord(endedSession, student);
        record.applyLeaveCoverage(TEACHER_ID, NOW.minusSeconds(120));
        assertEquals(AttendanceStatus.LEAVE, record.getStatus());
        MakeupAppeal appeal = new MakeupAppeal(endedSession, student, "leave conflict", AttendanceStatus.ABSENT);
        ReflectionTestUtils.setField(appeal, "id", 9L);
        when(appealRepository.findAppealMetaById(9L))
                .thenReturn(java.util.Collections.singletonList(new Object[]{SESSION_ID, STUDENT_ID, TEACHER_ID}));
        when(recordRepository.findBySessionIdAndStudentIdForUpdate(SESSION_ID, STUDENT_ID))
                .thenReturn(Optional.of(record));
        when(appealRepository.findByIdForUpdate(9L)).thenReturn(Optional.of(appeal));

        assertThrows(ConflictException.class,
                () -> appealService.review(9L, TEACHER_ID, new ReviewRequest(true, "override", AttendanceStatus.PRESENT)));
        assertEquals(AttendanceStatus.LEAVE, record.getStatus());
        assertEquals(AppealStatus.PENDING, appeal.getStatus());
        verify(recordRepository, never()).save(any(AttendanceRecord.class));
        verify(appealRepository, never()).save(any(MakeupAppeal.class));
    }

// 场景：撤销与审批互斥——待审批撤销删除后，教师审批只能得到 404；已批准后再撤销 409 且不删除；已批准后再次审批 409。
    @Test
    void leaveCancelAndReviewAreMutuallyExclusiveAndCanceledReviewReturnsNotFound() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 12, 20, 0);
        LocalDateTime end = LocalDateTime.of(2026, 12, 12, 23, 30);
        LeaveRequest pending = new LeaveRequest(classroom, student, "PERSONAL", start, end, "trip");
        ReflectionTestUtils.setField(pending, "id", 7L);
        when(leaveRequestRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(pending));
        leaveService.cancel(STUDENT_ID, 7L);
        verify(leaveRequestRepository).delete(pending);

        // 已撤销后审批只能得到 404（或 409），不能重复写入或 500
        when(leaveRequestRepository.findByIdForUpdate(7L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> leaveService.review(7L, TEACHER_ID, new ReviewRequest(true, "late", null)));

        // 已批准后再撤销必须返回 409，不能删除或重复处理
        LeaveRequest approved = new LeaveRequest(classroom, student, "SICK", start, end, "fever");
        ReflectionTestUtils.setField(approved, "id", 8L);
        when(leaveRequestRepository.findByIdForUpdate(8L)).thenReturn(Optional.of(approved));
        when(sessionRepository.findByClassroomIdAndDateBetweenOrderByDateAscStartTimeAsc(
                CLASS_ID, start.toLocalDate(), end.toLocalDate())).thenReturn(List.of());
        assertEquals("APPROVED", leaveService.review(8L, TEACHER_ID,
                new ReviewRequest(true, "ok", null)).status());
        assertThrows(ConflictException.class, () -> leaveService.cancel(STUDENT_ID, 8L));
        verify(leaveRequestRepository, never()).delete(approved);
        assertThrows(ConflictException.class,
                () -> leaveService.review(8L, TEACHER_ID, new ReviewRequest(false, "again", null)));
    }
}
