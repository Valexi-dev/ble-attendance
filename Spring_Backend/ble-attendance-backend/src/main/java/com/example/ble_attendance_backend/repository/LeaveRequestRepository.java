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

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {
    List<LeaveRequest> findByStudentIdOrderByCreatedAtDesc(Long studentId);
    List<LeaveRequest> findByStudentIdAndClassroomIdOrderByCreatedAtDesc(Long studentId, Long classroomId);
    List<LeaveRequest> findByClassroomIdOrderByCreatedAtDesc(Long classroomId);
    List<LeaveRequest> findByClassroomIdAndStatusOrderByCreatedAtDesc(Long classroomId, LeaveStatus status);
    List<LeaveRequest> findByClassroomTeacherIdOrderByCreatedAtDesc(Long teacherId);
    List<LeaveRequest> findByClassroomTeacherIdAndStatusOrderByCreatedAtDesc(Long teacherId, LeaveStatus status);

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

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from LeaveRequest l where l.classroom.id = :classroomId")
    int deleteByClassroomId(@Param("classroomId") Long classroomId);
}
