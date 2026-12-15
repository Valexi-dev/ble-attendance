package com.example.ble_app.data

enum class UserRole {
    TEACHER, STUDENT
}

data class User(
    val userId: Int,
    val email: String,
    val role: String
)

data class Classroom(
    val classId: Int,
    val name: String,
    val code: String,
    val teacherId: Int,
    val memberCount: Int? = 0,
    val createdAt: String? = null
)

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
    // 服务端有效状态：SCHEDULED 未开始 / ACTIVE 可签到 / INACTIVE 已结束
    val status: String? = "INACTIVE"
)

data class AttendanceRecord(
    val studentId: Int,
    val email: String,
    val status: String
)

data class UpdateAttendanceRequest(
    val status: String
)

data class StudentAttendanceHistoryRecord(
    val sessionId: Int,
    val date: String,
    val startTime: String,
    val endTime: String,
    val status: String
)

/** 学生按班级签到：场次由服务端决定，客户端只提交学生 ID。 */
data class CheckInRequest(
    val studentId: Int
)

data class CheckInResponse(
    val sessionId: Int,
    val classId: Int,
    val studentId: Int,
    val date: String,
    val startTime: String,
    val endTime: String,
    val status: String
)

/** 教师结束签到：只有本班任课教师可以操作。 */
data class StopSessionRequest(
    val teacherId: Int
)

/** 学生签到结果：区分“本班没有进行中的签到”，避免把英文服务器消息直接显示在中文界面。 */
sealed interface CheckInResult {
    data class Success(val record: CheckInResponse) : CheckInResult
    object NoActiveSession : CheckInResult
    data class Failure(val message: String) : CheckInResult
}
