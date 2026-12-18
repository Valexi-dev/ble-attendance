package com.example.ble_attendance_backend.repository;

import com.example.ble_attendance_backend.entity.AttendanceRecord;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, Long> {
    List<AttendanceRecord> findBySessionIdOrderByStudentId(Long sessionId);
    Optional<AttendanceRecord> findBySessionIdAndStudentId(Long sessionId, Long studentId);
    boolean existsBySessionIdAndStudentId(Long sessionId, Long studentId);
    List<AttendanceRecord> findBySessionClassroomIdAndStudentIdOrderBySessionDateDescSessionStartTimeDesc(Long classroomId, Long studentId);
    List<AttendanceRecord> findBySessionClassroomId(Long classroomId);
    List<AttendanceRecord> findBySessionClassroomIdAndStudentId(Long classroomId, Long studentId);
    List<AttendanceRecord> findBySessionIdIn(Collection<Long> sessionIds);
    long countBySessionIdAndStatus(Long sessionId, com.example.ble_attendance_backend.entity.AttendanceStatus status);

    /**
     * 签到时的加锁读取：当前读可以拿到其他事务刚提交的记录，
     * 避免同一学生在并发签到（MySQL REPEATABLE READ）时因旧快照重复插入。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from AttendanceRecord r where r.session.id = :sessionId and r.student.id = :studentId")
    Optional<AttendanceRecord> findBySessionIdAndStudentIdForUpdate(@Param("sessionId") Long sessionId,
                                                                   @Param("studentId") Long studentId);

    /**
     * 删除班级前清理该班所有考勤记录（不区分场次是否仍在进行）。
     * 用显式子查询定位 session_id，避免依赖隐式关联删除。
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from AttendanceRecord r where r.session.id in "
            + "(select s.id from AttendanceSession s where s.classroom.id = :classroomId)")
    int deleteByClassroomId(@Param("classroomId") Long classroomId);
}
