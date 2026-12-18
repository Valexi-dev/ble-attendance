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
