// 文件作用：班级数据访问接口，提供按邀请码（忽略大小写）查询、按教师查班级列表与计数、删班加锁与直接删除。
// 关联入口：ClassroomService（建班/入班/查询/删班）、ClassroomManagementService（改名/重置邀请码）、UserService（classCount）。
package com.example.ble_attendance_backend.repository;

import com.example.ble_attendance_backend.entity.Classroom;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

// 派生查询组：按邀请码忽略大小写查找班级；按教师查班级（创建时间倒序）；统计教师创建班级数。
public interface ClassroomRepository extends JpaRepository<Classroom, Long> {
    Optional<Classroom> findByCodeIgnoreCase(String code);
    List<Classroom> findByTeacherIdOrderByCreatedAtDesc(Long teacherId);
    long countByTeacherId(Long teacherId);

    /** 删除班级前锁定该行，避免与并发发起签到等操作交叉。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Classroom c where c.id = :classroomId")
    Optional<Classroom> findByIdForUpdate(@Param("classroomId") Long classroomId);

    /** 直接删除班级行；成员、场次与考勤记录由业务层按外键顺序先行清理。 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Classroom c where c.id = :classroomId")
    int deleteClassroomById(@Param("classroomId") Long classroomId);
}
