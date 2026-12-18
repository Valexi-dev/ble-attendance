package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.User;
import java.time.Instant;

public record MemberResponse(Long studentId, String email, String name, String studentNo, String major,
                             String adminClass, String avatar, Instant joinedAt, String displayLabel) {
    public static MemberResponse from(ClassroomMembership membership) {
        User user = membership.getStudent();
        String label = user.getStudentNo() != null && !user.getStudentNo().isBlank()
                ? user.getName() + " (" + user.getStudentNo() + ")"
                : user.getName() + " (" + user.getEmail() + ")";
        return new MemberResponse(user.getId(), user.getEmail(), user.getName(), user.getStudentNo(),
                user.getMajor(), user.getAdminClass(), user.getAvatar(), membership.getJoinedAt(), label);
    }
}
