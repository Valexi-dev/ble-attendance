// 文件作用：补签申诉响应 DTO，汇总申诉单、关联场次（日期/时间/班级）与学生（姓名/学号/邮箱）信息。
// 关联入口：AppealService 返回给 AppealController；对应前端 Models.kt 的 AppealItem。
// 【答辩定位：补签】
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.MakeupAppeal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record AppealResponse(Long id, Long sessionId, Long classId, String className, LocalDate date,
                             LocalTime startTime, LocalTime endTime, Long studentId, String studentName,
                             String studentNo, String email, String reason, String status,
                             String originalStatus, String targetStatus, String correctedStatus,
                             String reviewComment, Long reviewedBy, Instant reviewedAt, Instant createdAt) {
// from：把 MakeupAppeal 实体及其关联的 session/classroom/student 字段展平为响应；枚举转字符串，可空状态保持 null。
    public static AppealResponse from(MakeupAppeal appeal) {
        return new AppealResponse(appeal.getId(), appeal.getSession().getId(),
                appeal.getSession().getClassroom().getId(), appeal.getSession().getClassroom().getName(),
                appeal.getSession().getDate(), appeal.getSession().getStartTime(), appeal.getSession().getEndTime(),
                appeal.getStudent().getId(), appeal.getStudent().getName(), appeal.getStudent().getStudentNo(),
                appeal.getStudent().getEmail(), appeal.getReason(), appeal.getStatus().name(),
                appeal.getOriginalStatus() == null ? null : appeal.getOriginalStatus().name(),
                appeal.getTargetStatus() == null ? null : appeal.getTargetStatus().name(),
                appeal.getCorrectedStatus() == null ? null : appeal.getCorrectedStatus().name(),
                appeal.getReviewComment(), appeal.getReviewedBy(), appeal.getReviewedAt(), appeal.getCreatedAt());
    }
}
