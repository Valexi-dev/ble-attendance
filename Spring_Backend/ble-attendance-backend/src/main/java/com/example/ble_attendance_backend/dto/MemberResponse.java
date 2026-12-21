// 文件作用：班级成员响应 DTO（学生资料、加入时间、展示标签 displayLabel）。
// 关联入口：ClassroomService / ClassroomManagementService 成员列表返回；对应前端 Models.kt 的 Member。
// 【答辩定位：班级成员】
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.User;
import java.time.Instant;

public record MemberResponse(Long studentId, String email, String name, String studentNo, String major,
                             String adminClass, String avatar, Instant joinedAt, String displayLabel) {
// from：displayLabel 规则——有学号显示“姓名 (学号)”，否则显示“姓名 (邮箱)”。
    public static MemberResponse from(ClassroomMembership membership) {
        User user = membership.getStudent();
        String label = user.getStudentNo() != null && !user.getStudentNo().isBlank()
                ? user.getName() + " (" + user.getStudentNo() + ")"
                : user.getName() + " (" + user.getEmail() + ")";
        return new MemberResponse(user.getId(), user.getEmail(), user.getName(), user.getStudentNo(),
                user.getMajor(), user.getAdminClass(), user.getAvatar(), membership.getJoinedAt(), label);
    }
}
