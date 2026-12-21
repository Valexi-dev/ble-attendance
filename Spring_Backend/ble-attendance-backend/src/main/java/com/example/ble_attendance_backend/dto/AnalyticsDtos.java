// 文件作用：统计接口的响应 DTO 集合（内部类为 Java record）：状态计数、环形图分段、趋势点、学生排行、缺勤预警、教师统计响应、月历天、学生统计响应。
// 关联入口：AnalyticsService 计算并返回；AnalyticsDtos 与前端 Models.kt 的 StatusCounts/DonutSegment/TrendPoint/StudentRanking/AbsenceWarning/TeacherStats/CalendarDay/StudentStats 字段对应。
// 【答辩定位：统计】
package com.example.ble_attendance_backend.dto;

import java.util.List;

/** 统计图表相关响应结构（教师班级统计 + 学生个人统计与月历）。 */
public final class AnalyticsDtos {
    private AnalyticsDtos() {
    }

// StatusCounts：五类状态人数汇总；pending 为未结束场次未签到人数。
    public record StatusCounts(int present, int late, int leave, int absent, int pending) {
    }

// DonutSegment：环形图一段（key 状态键、label 中文标签、count 人数、percent 百分比）。
    public record DonutSegment(String key, String label, int count, double percent) {
    }

// TrendPoint：某一天的已结束场次数、各状态人数与到课率。
    public record TrendPoint(String date, int endedSessions, int present, int late, int leave, int absent,
                             double attendanceRate) {
    }

// StudentRanking：学生考勤排行项；currentMember 标记该生当前是否仍在班级。
    public record StudentRanking(Long studentId, String name, String studentNo, String email, int total,
                                 int present, int late, int leave, int absent, double attendanceRate,
                                 boolean currentMember) {
    }

// AbsenceWarning：连续缺勤预警（连续缺勤次数与最近缺勤日期）。
    public record AbsenceWarning(Long studentId, String name, String studentNo, int consecutiveAbsent,
                                 String lastAbsentDate) {
    }

    /**
     * 到课率口径：仅对已结束场次计算，出勤(PRESENT)+迟到(LATE) 计为到课；
     * 未结束/进行中场次未签到显示为待签到(pending)，不计入缺勤率分母。
     */
// TeacherStatsResponse：教师班级统计总响应，rateBasis 说明到课率计算口径。
    public record TeacherStatsResponse(Long classId, String className, String from, String to, int memberCount,
                                       int sessionCount, int endedSessionCount, int ongoingSessionCount,
                                       StatusCounts totals, double attendanceRate, String rateBasis,
                                       List<DonutSegment> donut, List<TrendPoint> trend,
                                       List<StudentRanking> ranking, List<AbsenceWarning> absenceWarnings) {
    }

// CalendarDay：学生月历中的一天（日期、状态、关联场次 id、是否待定）。
    public record CalendarDay(String date, String status, Long sessionId, boolean pending) {
    }

// StudentStatsResponse：学生个人统计响应（总场次/已结束场次/状态计数/到课率/月历）。
    public record StudentStatsResponse(Long classId, int totalSessions, int endedSessions, StatusCounts counts,
                                       double attendanceRate, String rateBasis, List<CalendarDay> calendar) {
    }
}
