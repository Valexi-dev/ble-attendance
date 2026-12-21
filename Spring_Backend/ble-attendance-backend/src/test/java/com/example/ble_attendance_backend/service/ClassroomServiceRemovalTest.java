// 文件作用：退班/删班业务语义单元测试——验证退班只删本人成员关系且保留历史、退班后可重新入班、重复退班返回 404、删班按外键顺序清理且不删用户、非创建者/不存在班级的异常。
// 测试方式：直接构造 ClassroomService（Mockito 仓库 + 真实 UserService），不启动 Spring、不连数据库。
package com.example.ble_attendance_backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.ble_attendance_backend.dto.ClassroomResponse;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.ForbiddenException;
import com.example.ble_attendance_backend.exception.ResourceNotFoundException;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * 退班 / 删除班级的业务语义测试：不启动 Spring 上下文、不连数据库。
 *
 * <p>重点验证退班只删本人成员关系并保留历史考勤、重新入班可延续记录，
 * 以及删除班级时按 AttendanceRecord -> AttendanceSession -> Membership -> Classroom 的外键顺序清理。</p>
 */
class ClassroomServiceRemovalTest {

    private static final Long CLASS_ID = 10L;
    private static final Long OTHER_CLASS_ID = 20L;
    private static final Long STUDENT_ID = 100L;
    private static final Long TEACHER_ID = 1L;
    private static final Long OTHER_TEACHER_ID = 2L;

    private Classroom classroom;
    private User teacher;
    private User otherTeacher;
    private User student;

    private ClassroomRepository classroomRepository;
    private ClassroomMembershipRepository membershipRepository;
    private AttendanceRecordRepository recordRepository;
    private AttendanceSessionRepository sessionRepository;
    private UserRepository userRepository;
    private ClassroomService service;

// setUp：mock 班级与用户实体，配置按 id/邀请码查询与成员计数 stub。
    @BeforeEach
    void setUp() {
        classroom = mock(Classroom.class);
        teacher = mockUser(TEACHER_ID, Role.TEACHER);
        otherTeacher = mockUser(OTHER_TEACHER_ID, Role.TEACHER);
        student = mockUser(STUDENT_ID, Role.STUDENT);

        when(classroom.getId()).thenReturn(CLASS_ID);
        when(classroom.getName()).thenReturn("Math 101");
        when(classroom.getCode()).thenReturn("ABC234");
        when(classroom.getTeacher()).thenReturn(teacher);
        when(classroom.getCreatedAt()).thenReturn(Instant.parse("2026-01-01T00:00:00Z"));

        classroomRepository = mock(ClassroomRepository.class);
        membershipRepository = mock(ClassroomMembershipRepository.class);
        recordRepository = mock(AttendanceRecordRepository.class);
        sessionRepository = mock(AttendanceSessionRepository.class);
        userRepository = mock(UserRepository.class);

        when(classroomRepository.findById(CLASS_ID)).thenReturn(Optional.of(classroom));
        when(classroomRepository.findByIdForUpdate(CLASS_ID)).thenReturn(Optional.of(classroom));
        when(classroomRepository.findByCodeIgnoreCase("ABC234")).thenReturn(Optional.of(classroom));
        when(userRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(userRepository.findById(TEACHER_ID)).thenReturn(Optional.of(teacher));
        when(userRepository.findById(OTHER_TEACHER_ID)).thenReturn(Optional.of(otherTeacher));
        when(membershipRepository.countByClassroom(classroom)).thenReturn(1L);

        service = new ClassroomService(classroomRepository, membershipRepository, recordRepository,
                sessionRepository, new UserService(userRepository));
    }

// 场景：学生退班只调用条件删除成员关系（返回 1 行），不删除考勤记录/场次/其他成员/班级本身。
    @Test
    void leavingRemovesOnlyOwnMembershipAndKeepsAttendanceHistory() {
        when(membershipRepository.deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(1);

        service.leaveClassroom(CLASS_ID, STUDENT_ID);

        verify(membershipRepository).deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID);
        verify(membershipRepository, never()).delete(any(ClassroomMembership.class));
        // 历史考勤、场次、其他人的成员关系、班级本身都不应被触碰
        verify(recordRepository, never()).deleteByClassroomId(anyLong());
        verify(sessionRepository, never()).deleteByClassroomId(anyLong());
        verify(membershipRepository, never()).deleteByClassroomId(anyLong());
        verify(classroomRepository, never()).deleteClassroomById(anyLong());
    }

// 场景：退班后用邀请码小写 "abc234" 重新入班成功（服务层规范化为大写匹配），不删除历史考勤；显式 stub joinOpen=true。
    @Test
    void studentCanRejoinWithValidCodeAfterLeaving() {
        when(membershipRepository.deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(1);
        service.leaveClassroom(CLASS_ID, STUDENT_ID);

        when(membershipRepository.existsByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(false);
        // 该班允许自由入班（Mockito 对未 stub 的 Boolean 返回 false，重入用例必须明确开启）
        when(classroom.getJoinOpen()).thenReturn(true);

        ClassroomResponse response = service.joinClassroom(STUDENT_ID, "abc234");

        assertEquals(CLASS_ID, response.classId());
        verify(membershipRepository).save(any(ClassroomMembership.class));
        verify(recordRepository, never()).deleteByClassroomId(anyLong());
    }

// 场景：教师调用退班 -> 403 且不删任何关系；非成员学生退班（删除 0 行）-> 404 "You are not a member of this classroom"。
    @Test
    void teacherCannotLeaveAndNonMemberCannotLeave() {
        ForbiddenException wrongRole = assertThrows(ForbiddenException.class,
                () -> service.leaveClassroom(CLASS_ID, TEACHER_ID));
        assertEquals("Only students can leave a classroom", wrongRole.getMessage());
        verify(membershipRepository, never()).deleteByClassroomIdAndStudentId(anyLong(), anyLong());

        when(membershipRepository.deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(0);
        ResourceNotFoundException notMember = assertThrows(ResourceNotFoundException.class,
                () -> service.leaveClassroom(CLASS_ID, STUDENT_ID));
        assertEquals("You are not a member of this classroom", notMember.getMessage());

        verify(membershipRepository).deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID);
    }

// 场景：同一学生连续退班两次——第一次成功，第二次删除 0 行映射 404，不删除历史考勤。
    @Test
    void secondLeaveAfterFirstRemovedReturnsNotFound() {
        // 并发/重复退班：条件删除只对首个请求返回 1，之后删除 0 行映射 404，不再触发删 0 行异常
        when(membershipRepository.deleteByClassroomIdAndStudentId(CLASS_ID, STUDENT_ID)).thenReturn(1, 0);

        service.leaveClassroom(CLASS_ID, STUDENT_ID);

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> service.leaveClassroom(CLASS_ID, STUDENT_ID));
        assertEquals("You are not a member of this classroom", exception.getMessage());
        verify(recordRepository, never()).deleteByClassroomId(anyLong());
    }

// 场景：任课教师删班——用 InOrder 断言清理顺序 考勤记录 -> 场次 -> 成员关系 -> 班级；从不删除用户，也不误操作其他班级。
    @Test
    void deletingClassroomCleansAttendanceFirstEvenWhenSessionsStillActive() {
        when(recordRepository.deleteByClassroomId(CLASS_ID)).thenReturn(12);
        when(sessionRepository.deleteByClassroomId(CLASS_ID)).thenReturn(3);
        when(membershipRepository.deleteByClassroomId(CLASS_ID)).thenReturn(4);

        service.deleteClassroom(CLASS_ID, TEACHER_ID);

        InOrder inOrder = inOrder(recordRepository, sessionRepository, membershipRepository, classroomRepository);
        inOrder.verify(recordRepository).deleteByClassroomId(CLASS_ID);
        inOrder.verify(sessionRepository).deleteByClassroomId(CLASS_ID);
        inOrder.verify(membershipRepository).deleteByClassroomId(CLASS_ID);
        inOrder.verify(classroomRepository).deleteClassroomById(CLASS_ID);

        verify(userRepository, never()).delete(any(User.class));
        verify(userRepository, never()).deleteById(anyLong());
        verify(classroomRepository, never()).findByIdForUpdate(OTHER_CLASS_ID);
    }

// 场景：非任课教师删班 -> 403 且不触发任何子表清理。
    @Test
    void nonOwnerCannotDeleteClassroomAndNothingIsCleaned() {
        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> service.deleteClassroom(CLASS_ID, OTHER_TEACHER_ID));
        assertEquals("Only the classroom owner can delete this classroom", exception.getMessage());

        verify(recordRepository, never()).deleteByClassroomId(anyLong());
        verify(sessionRepository, never()).deleteByClassroomId(anyLong());
        verify(membershipRepository, never()).deleteByClassroomId(anyLong());
        verify(classroomRepository, never()).deleteClassroomById(anyLong());
    }

// 场景：删除不存在的班级（加锁查询为空）-> 404，不执行清理。
    @Test
    void unknownClassroomCannotBeDeleted() {
        when(classroomRepository.findByIdForUpdate(CLASS_ID)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.deleteClassroom(CLASS_ID, TEACHER_ID));

        verify(recordRepository, never()).deleteByClassroomId(anyLong());
        verify(classroomRepository, never()).deleteClassroomById(anyLong());
    }

    private User mockUser(Long id, Role role) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getRole()).thenReturn(role);
        return user;
    }
}
