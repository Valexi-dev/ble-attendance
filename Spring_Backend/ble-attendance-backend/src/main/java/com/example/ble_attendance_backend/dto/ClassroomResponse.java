// 文件作用：班级响应 DTO（班级 id/名称/邀请码/教师 id/成员数/创建时间/是否允许加入）。
// 关联入口：ClassroomService / ClassroomManagementService 返回；对应前端 Models.kt 的 Classroom。
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import java.time.Instant;

public record ClassroomResponse(Long classId, String name, String code, Long teacherId, long memberCount,
                                Instant createdAt, boolean joinOpen) {
// from：成员数通过 ClassroomMembershipRepository.countByClassroom 实时统计；joinOpen 为 null（旧数据）时按 true 返回。
    public static ClassroomResponse from(Classroom classroom, ClassroomMembershipRepository membershipRepository) {
        return new ClassroomResponse(
                classroom.getId(),
                classroom.getName(),
                classroom.getCode(),
                classroom.getTeacher().getId(),
                membershipRepository.countByClassroom(classroom),
                classroom.getCreatedAt(),
                !Boolean.FALSE.equals(classroom.getJoinOpen()));
    }
}
