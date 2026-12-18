package com.example.ble_attendance_backend.repository;

import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClassroomMembershipRepository extends JpaRepository<ClassroomMembership, Long> {
    boolean existsByClassroomIdAndStudentId(Long classroomId, Long studentId);
    Optional<ClassroomMembership> findByClassroomIdAndStudentId(Long classroomId, Long studentId);
    List<ClassroomMembership> findByStudentIdOrderByJoinedAtDesc(Long studentId);
    List<ClassroomMembership> findByClassroomId(Long classroomId);
    List<ClassroomMembership> findByClassroomIdOrderByJoinedAtAsc(Long classroomId);
    long countByClassroom(Classroom classroom);
    long countByClassroomId(Long classroomId);
    long countByStudentId(Long studentId);

    /**
     * 退班时按班级与学生条件直接删除成员关系并返回删除条数。
     * 条件删除本身是当前读，并发重复退班时只有一笔能删到行，另一笔返回 0 用于映射 404。
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ClassroomMembership m where m.classroom.id = :classroomId and m.student.id = :studentId")
    int deleteByClassroomIdAndStudentId(@Param("classroomId") Long classroomId,
                                        @Param("studentId") Long studentId);

    /** 删除班级时批量清理全部成员关系（不删除用户账号）。 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ClassroomMembership m where m.classroom.id = :classroomId")
    int deleteByClassroomId(@Param("classroomId") Long classroomId);
}
