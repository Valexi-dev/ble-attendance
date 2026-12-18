package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.LeaveRequest;
import java.time.Instant;
import java.time.LocalDateTime;

public record LeaveResponse(Long id, Long classId, String className, Long studentId, String studentName,
                            String studentNo, String email, String type, LocalDateTime startAt,
                            LocalDateTime endAt, String reason, String status, String reviewComment,
                            Long reviewedBy, LocalDateTime reviewedAt, Instant createdAt) {
    public static LeaveResponse from(LeaveRequest leave, String reviewerName) {
        return new LeaveResponse(leave.getId(), leave.getClassroom().getId(), leave.getClassroom().getName(),
                leave.getStudent().getId(), leave.getStudent().getName(), leave.getStudent().getStudentNo(),
                leave.getStudent().getEmail(), leave.getLeaveType(), leave.getStartAt(), leave.getEndAt(),
                leave.getReason(), leave.getStatus().name(), leave.getReviewComment(), leave.getReviewedBy(),
                leave.getReviewedAt(), leave.getCreatedAt());
    }
}
