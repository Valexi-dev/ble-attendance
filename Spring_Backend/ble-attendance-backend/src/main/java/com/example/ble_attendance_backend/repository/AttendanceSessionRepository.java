// 文件作用：签到场次数据访问接口，提供按班级/日期查询、签到候选场次加锁读取、结束签到加锁读取与删班批量清理。
// 关联入口：AttendanceService（创建/列表/签到/结束/看板）、AnalyticsService（统计）、ClassroomService（删班清理）。
package com.example.ble_attendance_backend.repository;

import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.SessionStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

// 派生查询组：按班级查全部场次（日期时间倒序）；按日期区间查场次（升序）；查某班某天场次（id 倒序）。
public interface AttendanceSessionRepository extends JpaRepository<AttendanceSession, Long> {
    List<AttendanceSession> findByClassroomIdOrderByDateDescStartTimeDesc(Long classroomId);
    List<AttendanceSession> findByClassroomIdAndDateBetweenOrderByDateAscStartTimeAsc(Long classroomId,
                                                                                   LocalDate from, LocalDate to);
    List<AttendanceSession> findByClassroomIdAndDateOrderByIdDesc(Long classroomId, LocalDate date);

    /**
     * 签到时第一次读取候选场次就加悲观写锁（当前读），按 id 倒序返回当天该班所有 ACTIVE 场次，
     * 由业务层用注入的 Clock 在 Java 里判断时间窗，避免数据库直接比较 TIME 受 JVM 时区影响，
     * 也避免先读实体（可能进一级缓存）再锁导致读到旧状态。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from AttendanceSession s where s.classroom.id = :classId and s.status = :status "
            + "and s.date = :date order by s.id desc")
    List<AttendanceSession> findCandidatesForUpdate(@Param("classId") Long classId,
                                                    @Param("status") SessionStatus status,
                                                    @Param("date") LocalDate date);

    /**
     * 按场次加悲观写锁：教师结束签到与学生签到使用同一种行锁顺序（先场次、后记录）。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from AttendanceSession s where s.id = :sessionId")
    Optional<AttendanceSession> findByIdForUpdate(@Param("sessionId") Long sessionId);

    /** 删除班级时批量清理该班全部签到场次（考勤记录须先由业务层删除）。 */
// deleteByClassroomId：删班时批量删除该班全部场次（调用前需先删除考勤记录、申诉、二维码令牌等子表数据）。
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from AttendanceSession s where s.classroom.id = :classroomId")
    int deleteByClassroomId(@Param("classroomId") Long classroomId);
}
