// 文件作用：实时看板/名单中的单个学生条目（学生信息、状态、首次签到时间、是否已签到、是否待定）。
// 关联入口：LiveSessionResponse 的三个名单列表；对应前端 Models.kt 的 LiveStudentEntry。
// 【答辩定位：实时看板】
package com.example.ble_attendance_backend.dto;

import java.time.Instant;

// checkedIn 仅当状态为 PRESENT/LATE 时为 true；LEAVE 归入 notCheckedIn，不等于缺勤或待签到；pending 表示未结束场次尚未签到。
public record LiveStudentEntry(Long studentId, String name, String studentNo, String email, String status,
                               Instant firstCheckInAt, boolean checkedIn, boolean pending) {
}
