package com.example.ble_attendance_backend.repository;

import com.example.ble_attendance_backend.entity.AttendanceRecord;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, Long> {
    List<AttendanceRecord> findBySessionIdOrderByStudentId(Long sessionId);
    Optional<AttendanceRecord> findBySessionIdAndStudentId(Long sessionId, Long studentId);
    boolean existsBySessionIdAndStudentId(Long sessionId, Long studentId);
    List<AttendanceRecord> findBySessionClassroomIdAndStudentIdOrderBySessionDateDescSessionStartTimeDesc(Long classroomId, Long studentId);

    /**
     * 签到时的加锁读取：当前读可以拿到其他事务刚提交的记录，
     * 避免同一学生在并发签到（MySQL REPEATABLE READ）时因旧快照重复插入。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from AttendanceRecord r where r.session.id = :sessionId and r.student.id = :studentId")
    Optional<AttendanceRecord> findBySessionIdAndStudentIdForUpdate(@Param("sessionId") Long sessionId,
                                                                   @Param("studentId") Long studentId);
}
