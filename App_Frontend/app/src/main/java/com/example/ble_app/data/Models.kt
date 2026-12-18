package com.example.ble_app.data

enum class UserRole {
    TEACHER, STUDENT
}

data class User(
    val userId: Int,
    val email: String,
    val role: String,
    val name: String? = null,
    val avatar: String? = null,
    val studentNo: String? = null,
    val major: String? = null,
    val adminClass: String? = null
)

data class Profile(
    val userId: Int,
    val email: String,
    val role: String,
    val name: String? = null,
    val avatar: String? = null,
    val studentNo: String? = null,
    val major: String? = null,
    val adminClass: String? = null,
    val classCount: Int = 0
)

data class UpdateProfileRequest(
    val name: String?,
    val avatar: String?,
    val studentNo: String?,
    val major: String?,
    val adminClass: String?
)

data class ChangePasswordRequest(
    val oldPassword: String,
    val newPassword: String
)

data class Classroom(
    val classId: Int,
    val name: String,
    val code: String,
    val teacherId: Int,
    val memberCount: Int? = 0,
    val createdAt: String? = null,
    val joinOpen: Boolean? = true
)

data class UpdateClassroomRequest(val name: String)
data class ClassroomSettingsRequest(val joinOpen: Boolean)

data class JoinClassRequest(
    val studentId: Int,
    val code: String
)

data class CreateClassRequest(
    val teacherId: Int,
    val name: String
)

data class AttendanceSession(
    val sessionId: Int,
    val classId: Int,
    val date: String,
    val startTime: String,
    val endTime: String,
    val status: String? = "INACTIVE",
    val checkInMode: String? = "NORMAL",
    val allowEarlyMinutes: Int = 0,
    val lateThresholdMinutes: Int = 0,
    val allowMakeup: Boolean = true
)

data class TeacherSession(
    val sessionId: Int,
    val classId: Int,
    val date: String,
    val startTime: String,
    val endTime: String,
    val status: String? = "INACTIVE",
    val checkInMode: String? = "NORMAL",
    val checkInCode: String? = null,
    val allowEarlyMinutes: Int = 0,
    val lateThresholdMinutes: Int = 0,
    val allowMakeup: Boolean = true
)

data class AttendanceRecord(
    val studentId: Int,
    val email: String,
    val status: String,
    val name: String? = null,
    val studentNo: String? = null,
    val attendanceTime: String? = null,
    val firstCheckInAt: String? = null,
    val updatedAt: String? = null,
    val updatedBy: Int? = null,
    val manuallyAdjusted: Boolean = false
)

data class UpdateAttendanceRequest(
    val status: String
)

data class StudentAttendanceHistoryRecord(
    val sessionId: Int,
    val date: String,
    val startTime: String,
    val endTime: String,
    val status: String,
    val firstCheckInAt: String? = null,
    val updatedAt: String? = null,
    val ended: Boolean = true,
    val allowMakeup: Boolean = true
)

/** 学生按班级签到：场次由服务端决定，可选携带数字口令或二维码令牌。 */
data class CheckInRequest(
    val studentId: Int,
    val code: String? = null,
    val qrToken: String? = null
)

data class CheckInResponse(
    val sessionId: Int,
    val classId: Int,
    val studentId: Int,
    val date: String,
    val startTime: String,
    val endTime: String,
    val status: String,
    val firstCheckInAt: String? = null
)

/** 教师结束签到：只有本班任课教师可以操作。 */
data class StopSessionRequest(
    val teacherId: Int
)

sealed interface CheckInResult {
    data class Success(val record: CheckInResponse) : CheckInResult
    object NoActiveSession : CheckInResult
    data class Failure(val message: String) : CheckInResult
    /** 口令或二维码无效/过期，需要重新输入或刷新二维码 */
    data class InvalidCredential(val mode: String) : CheckInResult
    /** 记录已被请假覆盖或教师手工更正，签到不生效，不能显示签到成功 */
    data class Blocked(val reason: String) : CheckInResult
}

// ===== 成员管理 =====
data class Member(
    val studentId: Int,
    val email: String,
    val name: String? = null,
    val studentNo: String? = null,
    val major: String? = null,
    val adminClass: String? = null,
    val avatar: String? = null,
    val joinedAt: String? = null,
    val displayLabel: String? = null
)

data class RandomRollCall(
    val studentId: Int,
    val name: String? = null,
    val studentNo: String? = null,
    val email: String? = null,
    val avatar: String? = null
)

// ===== 实时看板 / 场次报告 =====
data class LiveStudentEntry(
    val studentId: Int,
    val name: String? = null,
    val studentNo: String? = null,
    val email: String? = null,
    val status: String? = null,
    val firstCheckInAt: String? = null,
    val checkedIn: Boolean = false,
    val pending: Boolean = false
)

data class LiveSession(
    val sessionId: Int,
    val classId: Int,
    val classIdName: String? = null,
    val date: String,
    val startTime: String,
    val endTime: String,
    val status: String? = null,
    val checkInMode: String? = "NORMAL",
    val checkInCode: String? = null,
    val allowEarlyMinutes: Int = 0,
    val lateThresholdMinutes: Int = 0,
    val allowMakeup: Boolean = true,
    val serverTime: String? = null,
    val endsAt: String? = null,
    val remainingSeconds: Long = 0,
    val totalMembers: Int = 0,
    val presentCount: Int = 0,
    val lateCount: Int = 0,
    val leaveCount: Int = 0,
    val absentCount: Int = 0,
    val pendingCount: Int = 0,
    val checkedIn: List<LiveStudentEntry> = emptyList(),
    val notCheckedIn: List<LiveStudentEntry> = emptyList(),
    val latestCheckIns: List<LiveStudentEntry> = emptyList()
)

data class QrInfo(
    val sessionId: Int,
    val token: String,
    val payload: String,
    val expiresAt: String,
    val refreshAfterSeconds: Int = 15
)

// ===== 统计图表 =====
data class StatusCounts(
    val present: Int = 0,
    val late: Int = 0,
    val leave: Int = 0,
    val absent: Int = 0,
    val pending: Int = 0
)

data class DonutSegment(
    val key: String,
    val label: String,
    val count: Int,
    val percent: Double
)

data class TrendPoint(
    val date: String,
    val endedSessions: Int = 0,
    val present: Int = 0,
    val late: Int = 0,
    val leave: Int = 0,
    val absent: Int = 0,
    val attendanceRate: Double = 0.0
)

data class StudentRanking(
    val studentId: Int,
    val name: String? = null,
    val studentNo: String? = null,
    val email: String? = null,
    val total: Int = 0,
    val present: Int = 0,
    val late: Int = 0,
    val leave: Int = 0,
    val absent: Int = 0,
    val attendanceRate: Double = 0.0,
    val currentMember: Boolean = true
)

data class AbsenceWarning(
    val studentId: Int,
    val name: String? = null,
    val studentNo: String? = null,
    val consecutiveAbsent: Int = 0,
    val lastAbsentDate: String? = null
)

data class TeacherStats(
    val classId: Int,
    val className: String? = null,
    val from: String? = null,
    val to: String? = null,
    val memberCount: Int = 0,
    val sessionCount: Int = 0,
    val endedSessionCount: Int = 0,
    val ongoingSessionCount: Int = 0,
    val totals: StatusCounts = StatusCounts(),
    val attendanceRate: Double = 0.0,
    val rateBasis: String? = null,
    val donut: List<DonutSegment> = emptyList(),
    val trend: List<TrendPoint> = emptyList(),
    val ranking: List<StudentRanking> = emptyList(),
    val absenceWarnings: List<AbsenceWarning> = emptyList()
)

data class CalendarDay(
    val date: String,
    val status: String? = null,
    val sessionId: Int? = null,
    val pending: Boolean = false
)

data class StudentStats(
    val classId: Int,
    val totalSessions: Int = 0,
    val endedSessions: Int = 0,
    val counts: StatusCounts = StatusCounts(),
    val attendanceRate: Double = 0.0,
    val rateBasis: String? = null,
    val calendar: List<CalendarDay> = emptyList()
)

// ===== 请假 / 补签申诉 =====
data class CreateLeaveRequest(
    val classId: Int,
    val type: String,
    val startAt: String,
    val endAt: String,
    val reason: String
)

data class LeaveItem(
    val id: Int,
    val classId: Int,
    val className: String? = null,
    val studentId: Int,
    val studentName: String? = null,
    val studentNo: String? = null,
    val email: String? = null,
    val type: String? = null,
    val startAt: String? = null,
    val endAt: String? = null,
    val reason: String? = null,
    val status: String? = null,
    val reviewComment: String? = null,
    val reviewedBy: Int? = null,
    val reviewedAt: String? = null,
    val createdAt: String? = null
)

data class CreateAppealRequest(
    val sessionId: Int,
    val reason: String
)

data class AppealItem(
    val id: Int,
    val sessionId: Int,
    val classId: Int,
    val className: String? = null,
    val date: String? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val studentId: Int,
    val studentName: String? = null,
    val studentNo: String? = null,
    val email: String? = null,
    val reason: String? = null,
    val status: String? = null,
    val originalStatus: String? = null,
    val targetStatus: String? = null,
    val correctedStatus: String? = null,
    val reviewComment: String? = null,
    val reviewedBy: Int? = null,
    val reviewedAt: String? = null,
    val createdAt: String? = null
)

data class ReviewRequest(
    val approve: Boolean,
    val comment: String? = null,
    val targetStatus: String? = null
)

data class CreateSessionRequest(
    val classId: Int,
    val date: String,
    val startTime: String,
    val endTime: String,
    val teacherId: Int,
    val checkInMode: String? = null,
    val checkInCode: String? = null,
    val allowEarlyMinutes: Int? = null,
    val lateThresholdMinutes: Int? = null,
    val allowMakeup: Boolean? = null
)
