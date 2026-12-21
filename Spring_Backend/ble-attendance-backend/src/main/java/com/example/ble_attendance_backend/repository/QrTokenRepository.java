// 文件作用：动态二维码令牌数据访问接口，提供按 token 查询、按场次查询（含未过期过滤）与删班批量清理。
// 关联入口：AttendanceService 签发（每次先删除该场次旧令牌再生成新令牌）与校验动态二维码；ClassroomService 删班清理。
package com.example.ble_attendance_backend.repository;

import com.example.ble_attendance_backend.entity.QrToken;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

// 派生查询组：按 token 精确查令牌（签到校验）；按场次查全部令牌；按场次与过期时间查询尚未过期的令牌（findBySessionIdAndExpiresAtAfter）。
public interface QrTokenRepository extends JpaRepository<QrToken, Long> {
    Optional<QrToken> findByToken(String token);
    List<QrToken> findBySessionId(Long sessionId);
    List<QrToken> findBySessionIdAndExpiresAtAfter(Long sessionId, java.time.Instant now);

// deleteByClassroomId：删班时批量删除该班场次关联的二维码令牌。
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from QrToken t where t.session.id in "
            + "(select s.id from AttendanceSession s where s.classroom.id = :classroomId)")
    int deleteByClassroomId(@Param("classroomId") Long classroomId);
}
