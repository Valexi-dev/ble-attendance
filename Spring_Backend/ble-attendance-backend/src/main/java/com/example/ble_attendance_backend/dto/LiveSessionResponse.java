package com.example.ble_attendance_backend.dto;

import java.time.Instant;
import java.util.List;

/**
 * 教师实时看板/场次报告。
 *
 * @param remainingSeconds 距离签到结束的剩余秒数；已结束为 0
 * @param checkInCode 仅教师看板返回的数字口令（非 CODE 模式为 null）
 */
public record LiveSessionResponse(Long sessionId, Long classId, String classIdName, String date, String startTime,
                                  String endTime, String status, String checkInMode, String checkInCode,
                                  int allowEarlyMinutes, int lateThresholdMinutes, boolean allowMakeup,
                                  Instant serverTime, Instant endsAt, long remainingSeconds, int totalMembers,
                                  int presentCount, int lateCount, int leaveCount, int absentCount,
                                  int pendingCount, List<LiveStudentEntry> checkedIn, List<LiveStudentEntry> notCheckedIn,
                                  List<LiveStudentEntry> latestCheckIns) {
}
