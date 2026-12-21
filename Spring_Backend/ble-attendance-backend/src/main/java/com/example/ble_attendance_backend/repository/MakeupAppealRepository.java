// 文件作用：补签申诉数据访问接口，提供按学生/班级/教师/场次查询申诉、存在性判断、审批加锁读取、轻量元数据投影与删班批量清理。
// 关联入口：AppealService（提交/审批/列表）、ClassroomService（删班清理）。
// 【答辩定位：补签】
package com.example.ble_attendance_backend.repository;

import com.example.ble_attendance_backend.entity.AppealStatus;
import com.example.ble_attendance_backend.entity.MakeupAppeal;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

// 派生查询组：按学生查申诉；按班级查申诉（可按状态过滤）；按教师查其班级申诉（可按状态过滤）；查某学生某场次申诉；判断是否已有某状态申诉（防重复提交）。
public interface MakeupAppealRepository extends JpaRepository<MakeupAppeal, Long> {
    List<MakeupAppeal> findByStudentIdOrderByCreatedAtDesc(Long studentId);
    List<MakeupAppeal> findBySessionClassroomIdOrderByCreatedAtDesc(Long classroomId);
    List<MakeupAppeal> findBySessionClassroomIdAndStatusOrderByCreatedAtDesc(Long classroomId, AppealStatus status);
    List<MakeupAppeal> findBySessionClassroomTeacherIdOrderByCreatedAtDesc(Long teacherId);
    List<MakeupAppeal> findBySessionClassroomTeacherIdAndStatusOrderByCreatedAtDesc(Long teacherId, AppealStatus status);
    List<MakeupAppeal> findBySessionIdAndStudentIdOrderByCreatedAtDesc(Long sessionId, Long studentId);
    boolean existsBySessionIdAndStudentIdAndStatus(Long sessionId, Long studentId, AppealStatus status);

    /**
     * 审批时加行级写锁读取：当前读可绕过 MySQL REPEATABLE READ 旧快照，
     * 同一申诉的并发审批只有一个能拿到 PENDING 状态并提交，其余看到最新状态后返回 409/404。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from MakeupAppeal a where a.id = :appealId")
    Optional<MakeupAppeal> findByIdForUpdate(@Param("appealId") Long appealId);

    /**
     * 轻量元数据投影（不加载实体进一级缓存），用于在按“记录 -> 申诉”统一顺序加锁前获取关联 ID，
     * 避免并发审批/提交时因锁顺序不一致或持久化上下文旧状态导致覆盖。
     */
    @Query("select a.session.id, a.student.id, a.session.classroom.teacher.id from MakeupAppeal a "
            + "where a.id = :appealId")
    List<Object[]> findAppealMetaById(@Param("appealId") Long appealId);

// deleteByClassroomId：删班时批量删除该班场次关联的全部补签申诉。
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from MakeupAppeal a where a.session.id in "
            + "(select s.id from AttendanceSession s where s.classroom.id = :classroomId)")
    int deleteByClassroomId(@Param("classroomId") Long classroomId);
}
