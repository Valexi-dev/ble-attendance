// 文件作用：Android 端全部数据模型（DTO / 页面状态模型），字段名与后端 JSON 响应一一对应，由 Gson 自动反序列化。
// 关联入口：Network.kt 的 ApiService 接口参数与返回值、Repository.kt 的仓库方法、各 Compose 页面读取这些字段展示。
package com.example.ble_app.data

// 用户角色枚举：TEACHER 教师、STUDENT 学生；后端实际以字符串 "TEACHER"/"STUDENT" 传输。
enum class UserRole {
    TEACHER, STUDENT
}

// User：登录/注册接口返回的当前用户信息，保存到 Repository.currentUser 作为全局登录态。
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

// Profile：GET api/users/me 返回的详细个人资料，比 User 多一个 classCount（所属/创建班级数）。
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

// UpdateProfileRequest：修改个人资料请求体（昵称、头像、学号、专业、行政班）；null 字段表示不修改。
data class UpdateProfileRequest(
    val name: String?,
    val avatar: String?,
    val studentNo: String?,
    val major: String?,
    val adminClass: String?
)

// ChangePasswordRequest：修改密码请求体，需提供旧密码与新密码。
data class ChangePasswordRequest(
    val oldPassword: String,
    val newPassword: String
)

// Classroom：班级信息；code 是学生入班邀请码，joinOpen 控制是否允许加入，memberCount 为成员数。
data class Classroom(
    val classId: Int,
    val name: String,
    val code: String,
    val teacherId: Int,
    val memberCount: Int? = 0,
    val createdAt: String? = null,
    val joinOpen: Boolean? = true
)

// 班级管理相关请求体：改名、开关加入权限、学生入班（studentId+邀请码）、教师建班（teacherId+班级名）。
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

// AttendanceSession：签到场次；status 取值 SCHEDULED/ACTIVE/INACTIVE（数据库只存 ACTIVE/INACTIVE，SCHEDULED 由服务端按当前时间与开始时间计算），checkInMode 取值为 NORMAL（普通）/CODE（数字口令）/QR（动态二维码）。
// allowEarlyMinutes 允许提前签到分钟数，lateThresholdMinutes 迟到阈值分钟数，allowMakeup 是否允许补签。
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

// TeacherSession：教师端场次详情，比 AttendanceSession 多 checkInCode（数字口令，仅 CODE 模式有值；动态二维码令牌不在此字段）。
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

// AttendanceRecord：某场次中单个学生的考勤记录；manuallyAdjusted 表示教师手工改过，updatedBy 为操作人。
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

// UpdateAttendanceRequest：教师手工修改某学生考勤状态的请求体。
data class UpdateAttendanceRequest(
    val status: String
)

// StudentAttendanceHistoryRecord：学生本人历史考勤记录；ended 标记场次是否已结束，allowMakeup 决定能否发起补签。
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

// CheckInResponse：学生签到成功后的结果，包含场次、班级、状态（PRESENT/LATE）与首次签到时间。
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

// CheckInResult：客户端对签到结果的封装——成功 / 当前无进行中场次 / 一般失败 / 口令或二维码无效 / 记录被请假或人工更正阻断。
sealed interface CheckInResult {
    data class Success(val record: CheckInResponse) : CheckInResult
    object NoActiveSession : CheckInResult
    data class Failure(val message: String) : CheckInResult
    /** 口令或二维码无效/过期，需要重新输入或刷新二维码 */
    data class InvalidCredential(val mode: String) : CheckInResult
    /** 记录已被请假覆盖或教师手工更正，签到不生效，不能显示签到成功 */
    data class Blocked(val reason: String) : CheckInResult
}

// Member 为班级成员信息，RandomRollCall 为随机点名抽中的学生。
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

// LiveStudentEntry 为看板中的学生条目（checkedIn 仅 PRESENT/LATE 为 true，LEAVE 属于 notCheckedIn 且不等于缺勤或待签到）；LiveSession 汇总场次状态、倒计时、各状态人数与三类名单。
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

// LiveSession：实时看板数据；serverTime/endsAt/remainingSeconds 由服务端计算，避免客户端时间不准；checkedIn 仅含 PRESENT/LATE，notCheckedIn 含 LEAVE/ABSENT/PENDING，latestCheckIns 为最近签到。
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

// QrInfo：动态二维码信息；payload 为二维码内容，格式 BLEATT:<sessionId>:<token>（学生扫码后取最后一个冒号后的 token），refreshAfterSeconds 控制客户端刷新周期（默认 15 秒）。
data class QrInfo(
    val sessionId: Int,
    val token: String,
    val payload: String,
    val expiresAt: String,
    val refreshAfterSeconds: Int = 15
)

// StatusCounts 汇总各考勤状态人数；DonutSegment 环形图分段；TrendPoint 趋势折线点；StudentRanking 学生排行；AbsenceWarning 连续缺勤预警；TeacherStats / StudentStats 为统计响应。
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

// StudentRanking：学生考勤排行；AbsenceWarning：连续缺勤预警；TeacherStats：教师端统计总包；CalendarDay：学生端日历单日状态；StudentStats：学生端统计。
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

// TeacherStats：教师统计接口返回；totals 为总体计数，donut/trend/ranking/absenceWarnings 对应前端图表。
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

// StudentStats：学生个人统计接口返回；calendar 为某月每日考勤状态列表。
data class StudentStats(
    val classId: Int,
    val totalSessions: Int = 0,
    val endedSessions: Int = 0,
    val counts: StatusCounts = StatusCounts(),
    val attendanceRate: Double = 0.0,
    val rateBasis: String? = null,
    val calendar: List<CalendarDay> = emptyList()
)

// 请求体与列表项字段与后端 LeaveResponse / AppealResponse 对应。
// ===== 请假 / 补签申诉 =====
data class CreateLeaveRequest(
    val classId: Int,
    val type: String,
    val startAt: String,
    val endAt: String,
    val reason: String
)

// LeaveItem：请假单，status 取值 PENDING/APPROVED/REJECTED（撤销待审批请假会直接删除记录，没有 CANCELLED 状态）；reviewComment 为审批意见。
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

// AppealItem：补签申诉单，包含原状态 originalStatus、申请目标 targetStatus 与审批后 correctedStatus。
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

// ReviewRequest：教师审批请假/补签的请求体；approve 是否通过，comment 审批意见，targetStatus 为补签通过后目标状态。
data class ReviewRequest(
    val approve: Boolean,
    val comment: String? = null,
    val targetStatus: String? = null
)

// CreateSessionRequest：教师发起签到场次的请求体，包含班级、日期、起止时间、教师 id 及可选的签到模式/口令/时间窗/补签开关。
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
