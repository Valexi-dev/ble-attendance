// 文件作用：教师实时看板/场次报告响应 DTO：场次信息、倒计时剩余秒数、各状态人数与三类学生名单。
// 关联入口：AttendanceService 实时看板查询返回；对应前端 Models.kt 的 LiveSession，供 LiveSessionScreen 轮询展示。
// 【答辩定位：实时看板】
package com.example.ble_attendance_backend.dto;

import java.time.Instant;
import java.util.List;

/**
 * 教师实时看板/场次报告。
 *
 * @param remainingSeconds 距离签到结束的剩余秒数；已结束为 0
 * @param checkInCode 仅教师看板返回的数字口令（非 CODE 模式为 null）
 */
// 字段说明：checkedIn 仅包含状态为 PRESENT/LATE 的已签到名单；notCheckedIn 包含 LEAVE、ABSENT 与 PENDING 等未签到名单（LEAVE 不等于缺勤或待签到）；latestCheckIns 最近签到若干条；serverTime/endsAt 由服务端计算。
public record LiveSessionResponse(Long sessionId, Long classId, String classIdName, String date, String startTime,
                                  String endTime, String status, String checkInMode, String checkInCode,
                                  int allowEarlyMinutes, int lateThresholdMinutes, boolean allowMakeup,
                                  Instant serverTime, Instant endsAt, long remainingSeconds, int totalMembers,
                                  int presentCount, int lateCount, int leaveCount, int absentCount,
                                  int pendingCount, List<LiveStudentEntry> checkedIn, List<LiveStudentEntry> notCheckedIn,
                                  List<LiveStudentEntry> latestCheckIns) {
}
