// 文件作用：请假单数据访问接口，提供学生/教师/班级维度的列表查询、按时间区间查已批准请假、审批/撤销加锁读取与删班批量清理。
// 关联入口：LeaveService（提交/撤销/审批/列表/覆盖场次）、ClassroomService（删班清理）。
// 【答辩定位：请假】
package com.example.ble_attendance_backend.repository;

import com.example.ble_attendance_backend.entity.LeaveRequest;
import com.example.ble_attendance_backend.entity.LeaveStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

// 派生查询组：按学生查请假（创建时间倒序，可按班级过滤）；按班级查请假（可按状态过滤）；按教师查其班级请假（可按状态过滤）。
public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {
    List<LeaveRequest> findByStudentIdOrderByCreatedAtDesc(Long studentId);
    List<LeaveRequest> findByStudentIdAndClassroomIdOrderByCreatedAtDesc(Long studentId, Long classroomId);
    List<LeaveRequest> findByClassroomIdOrderByCreatedAtDesc(Long classroomId);
    List<LeaveRequest> findByClassroomIdAndStatusOrderByCreatedAtDesc(Long classroomId, LeaveStatus status);
    List<LeaveRequest> findByClassroomTeacherIdOrderByCreatedAtDesc(Long teacherId);
    List<LeaveRequest> findByClassroomTeacherIdAndStatusOrderByCreatedAtDesc(Long teacherId, LeaveStatus status);

// findOverlappingApproved：查询某学生在某班已批准且时间区间与 [start, end] 有交集的请假单，用于新建场次或审批通过时自动覆盖考勤为 LEAVE。
    @Query("select l from LeaveRequest l where l.classroom.id = :classroomId and l.student.id = :studentId "
            + "and l.status = :status and l.startAt <= :end and l.endAt >= :start")
    List<LeaveRequest> findOverlappingApproved(@Param("classroomId") Long classroomId,
                                               @Param("studentId") Long studentId,
                                               @Param("status") LeaveStatus status,
                                               @Param("start") LocalDateTime start,
                                               @Param("end") LocalDateTime end);

    boolean existsByClassroomIdAndStudentIdAndStatus(Long classroomId, Long studentId, LeaveStatus status);

    /**
     * 审批/撤销请假的统一行锁读取：同一申请的并发审批、审批与撤销互斥，
     * 后到者在行锁释放后读到最新状态或已删除结果，返回 409/404 而不是重复处理或 500。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from LeaveRequest l where l.id = :leaveId")
    Optional<LeaveRequest> findByIdForUpdate(@Param("leaveId") Long leaveId);

// deleteByClassroomId：删班时批量删除该班全部请假单。
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from LeaveRequest l where l.classroom.id = :classroomId")
    int deleteByClassroomId(@Param("classroomId") Long classroomId);
}
