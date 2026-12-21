// 文件作用：随机点名响应 DTO（抽中学生 id、姓名、学号、邮箱、头像）。
// 关联入口：ClassroomController POST api/classrooms/{classId}/random-student；ClassroomService 随机抽取返回；对应前端 Models.kt 的 RandomRollCall。
// 【答辩定位：随机点名】
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.User;

public record RandomRollCallResponse(Long studentId, String name, String studentNo, String email, String avatar) {
// from：从 User 实体提取展示所需字段。
    public static RandomRollCallResponse from(User user) {
        return new RandomRollCallResponse(user.getId(), user.getName(), user.getStudentNo(), user.getEmail(),
                user.getAvatar());
    }
}
