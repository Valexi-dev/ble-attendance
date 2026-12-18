package com.example.ble_attendance_backend.repository;

import com.example.ble_attendance_backend.entity.QrToken;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QrTokenRepository extends JpaRepository<QrToken, Long> {
    Optional<QrToken> findByToken(String token);
    List<QrToken> findBySessionId(Long sessionId);
    List<QrToken> findBySessionIdAndExpiresAtAfter(Long sessionId, java.time.Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from QrToken t where t.session.id in "
            + "(select s.id from AttendanceSession s where s.classroom.id = :classroomId)")
    int deleteByClassroomId(@Param("classroomId") Long classroomId);
}
