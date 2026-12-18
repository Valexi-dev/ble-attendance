package com.example.ble_attendance_backend.dto;

import java.util.List;

/** 统计图表相关响应结构（教师班级统计 + 学生个人统计与月历）。 */
public final class AnalyticsDtos {
    private AnalyticsDtos() {
    }

    public record StatusCounts(int present, int late, int leave, int absent, int pending) {
    }

    public record DonutSegment(String key, String label, int count, double percent) {
    }

    public record TrendPoint(String date, int endedSessions, int present, int late, int leave, int absent,
                             double attendanceRate) {
    }

    public record StudentRanking(Long studentId, String name, String studentNo, String email, int total,
                                 int present, int late, int leave, int absent, double attendanceRate,
                                 boolean currentMember) {
    }

    public record AbsenceWarning(Long studentId, String name, String studentNo, int consecutiveAbsent,
                                 String lastAbsentDate) {
    }

    /**
     * 到课率口径：仅对已结束场次计算，出勤(PRESENT)+迟到(LATE) 计为到课；
     * 未结束/进行中场次未签到显示为待签到(pending)，不计入缺勤率分母。
     */
    public record TeacherStatsResponse(Long classId, String className, String from, String to, int memberCount,
                                       int sessionCount, int endedSessionCount, int ongoingSessionCount,
                                       StatusCounts totals, double attendanceRate, String rateBasis,
                                       List<DonutSegment> donut, List<TrendPoint> trend,
                                       List<StudentRanking> ranking, List<AbsenceWarning> absenceWarnings) {
    }

    public record CalendarDay(String date, String status, Long sessionId, boolean pending) {
    }

    public record StudentStatsResponse(Long classId, int totalSessions, int endedSessions, StatusCounts counts,
                                       double attendanceRate, String rateBasis, List<CalendarDay> calendar) {
    }
}
