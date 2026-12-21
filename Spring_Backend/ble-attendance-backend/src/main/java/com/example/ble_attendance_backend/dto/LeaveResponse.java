// 文件作用：请假单响应 DTO，展平请假单、班级与学生信息（教师端列表显示学生姓名/学号/邮箱）。
// 关联入口：LeaveService 返回给 LeaveController；对应前端 Models.kt 的 LeaveItem。
// 【答辩定位：请假】
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.LeaveRequest;
import java.time.Instant;
import java.time.LocalDateTime;

public record LeaveResponse(Long id, Long classId, String className, Long studentId, String studentName,
                            String studentNo, String email, String type, LocalDateTime startAt,
                            LocalDateTime endAt, String reason, String status, String reviewComment,
                            Long reviewedBy, LocalDateTime reviewedAt, Instant createdAt) {
// from：从 LeaveRequest 及其关联 classroom/student 组装响应；reviewerName 参数保留兼容但当前未输出到字段。
    public static LeaveResponse from(LeaveRequest leave, String reviewerName) {
        return new LeaveResponse(leave.getId(), leave.getClassroom().getId(), leave.getClassroom().getName(),
                leave.getStudent().getId(), leave.getStudent().getName(), leave.getStudent().getStudentNo(),
                leave.getStudent().getEmail(), leave.getLeaveType(), leave.getStartAt(), leave.getEndAt(),
                leave.getReason(), leave.getStatus().name(), leave.getReviewComment(), leave.getReviewedBy(),
                leave.getReviewedAt(), leave.getCreatedAt());
    }
}
