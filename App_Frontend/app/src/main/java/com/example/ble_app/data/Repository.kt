package com.example.ble_app.data

import android.util.Log
import com.example.ble_app.i18n.LanguageManager
import com.example.ble_app.i18n.fill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import retrofit2.HttpException
import java.io.IOException

object Repository {
    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser

    private val _classrooms = MutableStateFlow<List<Classroom>>(emptyList())
    val classrooms: StateFlow<List<Classroom>> = _classrooms

    fun setCurrentUser(user: User?) {
        _currentUser.value = user
    }

    fun updateCurrentUser(profile: Profile) {
        val existing = _currentUser.value ?: return
        _currentUser.value = existing.copy(
            email = profile.email,
            role = profile.role,
            name = profile.name,
            avatar = profile.avatar,
            studentNo = profile.studentNo,
            major = profile.major,
            adminClass = profile.adminClass
        )
    }

    fun parseError(e: Throwable): String {
        Log.e("RepositoryNetworkError", "Actual network exception: ${e.javaClass.simpleName} - ${e.message}", e)
        val strings = LanguageManager.strings()
        return when (e) {
            is IOException -> strings.cannotConnect.fill(e.localizedMessage)
            is HttpException -> {
                val code = e.code()
                val errorBody = e.response()?.errorBody()?.string()
                val serverMsg = try {
                    if (!errorBody.isNullOrEmpty()) {
                        val json = JSONObject(errorBody)
                        if (json.has("message")) json.getString("message") else null
                    } else null
                } catch (ex: Exception) {
                    null
                }
                when (code) {
                    401 -> strings.sessionExpired
                    403 -> strings.permissionDenied
                    404 -> serverMsg ?: strings.accountMissing
                    400 -> serverMsg ?: strings.invalidCredentials
                    409 -> serverMsg ?: strings.emailExists
                    else -> serverMsg ?: strings.serverError.fill(code)
                }
            }
            else -> e.message ?: strings.unexpectedError
        }
    }

    suspend fun login(email: String, password: String): User {
        try {
            NetworkConfig.clearSession()
            val user = NetworkConfig.apiService.login(LoginRequest(email, password))
            _currentUser.value = user
            return user
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun register(email: String, password: String, role: String): User {
        try {
            return NetworkConfig.apiService.register(RegisterRequest(email.trim(), password, role))
        } catch (e: HttpException) {
            val message = when (e.code()) {
                409 -> LanguageManager.strings().emailExists
                400 -> LanguageManager.strings().registerInvalid
                else -> parseError(e)
            }
            throw Exception(message)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    fun logout() {
        _currentUser.value = null
        _classrooms.value = emptyList()
        NetworkConfig.clearSession()
    }

    suspend fun fetchClassrooms() {
        val user = _currentUser.value ?: return
        try {
            val list = if (user.role == "TEACHER") {
                NetworkConfig.apiService.getTeacherClasses(user.userId)
            } else {
                NetworkConfig.apiService.getStudentClasses(user.userId)
            }
            _classrooms.value = list
        } catch (e: Throwable) {
            Log.e("Repository", "Failed to fetch classrooms", e)
        }
    }

    suspend fun createClassroom(name: String): Classroom {
        val user = _currentUser.value ?: throw Exception(LanguageManager.strings().notLoggedIn)
        try {
            val classroom = NetworkConfig.apiService.createClassroom(CreateClassRequest(user.userId, name))
            fetchClassrooms()
            return classroom
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getClassroomByCode(code: String): Classroom {
        try {
            return NetworkConfig.apiService.getClassroomByCode(code)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun joinClassroom(code: String) {
        val user = _currentUser.value ?: throw Exception(LanguageManager.strings().notLoggedIn)
        try {
            NetworkConfig.apiService.joinClassroom(JoinClassRequest(user.userId, code))
            fetchClassrooms()
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun leaveClassroom(classId: Int) {
        if (_currentUser.value == null) throw Exception(LanguageManager.strings().notLoggedIn)
        try {
            val response = NetworkConfig.apiService.leaveClassroom(classId)
            if (!response.isSuccessful) throw HttpException(response)
        } catch (e: HttpException) {
            throw Exception(removalError(e, LanguageManager.strings().leaveClassroomNotFound))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
        removeClassroomLocally(classId)
    }

    suspend fun deleteClassroom(classId: Int) {
        if (_currentUser.value == null) throw Exception(LanguageManager.strings().notLoggedIn)
        try {
            val response = NetworkConfig.apiService.deleteClassroom(classId)
            if (!response.isSuccessful) throw HttpException(response)
        } catch (e: HttpException) {
            throw Exception(removalError(e, LanguageManager.strings().classroomNotFound))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
        removeClassroomLocally(classId)
    }

    private fun removeClassroomLocally(classId: Int) {
        _classrooms.value = _classrooms.value.filterNot { it.classId == classId }
    }

    private fun replacementClassroom(classroom: Classroom) {
        _classrooms.value = _classrooms.value.map { if (it.classId == classroom.classId) classroom else it }
    }

    private fun removalError(e: HttpException, notFoundMessage: String): String {
        val strings = LanguageManager.strings()
        return when (e.code()) {
            401 -> strings.sessionExpired
            403 -> strings.permissionDenied
            404 -> notFoundMessage
            else -> strings.serverError.fill(e.code())
        }
    }

    // ===== 个人中心 =====
    suspend fun getProfile(): Profile {
        try {
            return NetworkConfig.apiService.getProfile()
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun updateProfile(request: UpdateProfileRequest): Profile {
        try {
            val profile = NetworkConfig.apiService.updateProfile(request)
            updateCurrentUser(profile)
            return profile
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun changePassword(oldPassword: String, newPassword: String) {
        try {
            val response = NetworkConfig.apiService.changePassword(ChangePasswordRequest(oldPassword, newPassword))
            if (!response.isSuccessful) throw HttpException(response)
        } catch (e: HttpException) {
            if (e.code() == 400) throw Exception(LanguageManager.strings().oldPasswordIncorrect)
            throw Exception(parseError(e))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    // ===== 成员管理与班级设置 =====
    suspend fun getMembers(classId: Int, search: String? = null): List<Member> {
        try {
            return NetworkConfig.apiService.getMembers(classId, search?.takeIf { it.isNotBlank() })
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun removeMember(classId: Int, studentId: Int) {
        try {
            val response = NetworkConfig.apiService.removeMember(classId, studentId)
            if (!response.isSuccessful) throw HttpException(response)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getMemberAttendance(classId: Int, studentId: Int): List<StudentAttendanceHistoryRecord> {
        try {
            return NetworkConfig.apiService.getMemberAttendance(classId, studentId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun renameClassroom(classId: Int, name: String): Classroom {
        try {
            val updated = NetworkConfig.apiService.renameClassroom(classId, UpdateClassroomRequest(name))
            replacementClassroom(updated)
            return updated
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun resetClassCode(classId: Int): Classroom {
        try {
            val updated = NetworkConfig.apiService.resetClassCode(classId)
            replacementClassroom(updated)
            return updated
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun updateJoinOpen(classId: Int, open: Boolean): Classroom {
        try {
            val updated = NetworkConfig.apiService.updateClassroomSettings(classId, ClassroomSettingsRequest(open))
            replacementClassroom(updated)
            return updated
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun randomStudent(classId: Int): RandomRollCall {
        try {
            return NetworkConfig.apiService.randomStudent(classId)
        } catch (e: HttpException) {
            if (e.code() == 404) throw Exception(LanguageManager.strings().emptyClassNoRollCall)
            throw Exception(parseError(e))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    // ===== 统计 =====
    suspend fun getTeacherStats(classId: Int, from: String?, to: String?): TeacherStats {
        try {
            return NetworkConfig.apiService.getTeacherStats(classId, from, to)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getStudentStats(classId: Int, month: String?): StudentStats {
        try {
            return NetworkConfig.apiService.getStudentStats(classId, month)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    // ===== 考勤 =====
    suspend fun createAttendanceSession(
        classId: Int,
        date: String,
        startTime: String,
        endTime: String,
        mode: String = "NORMAL",
        code: String? = null,
        allowEarlyMinutes: Int = 0,
        lateThresholdMinutes: Int = 0,
        allowMakeup: Boolean = true
    ): AttendanceSession {
        val user = _currentUser.value ?: throw Exception(LanguageManager.strings().notLoggedIn)
        try {
            return NetworkConfig.apiService.createAttendanceSession(
                CreateSessionRequest(
                    classId, date, startTime, endTime, user.userId,
                    mode, code, allowEarlyMinutes, lateThresholdMinutes, allowMakeup
                )
            )
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getSessionsForClassroom(classId: Int): List<AttendanceSession> {
        try {
            return NetworkConfig.apiService.getSessionsForClassroom(classId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getAttendanceRecords(sessionId: Int): List<AttendanceRecord> {
        try {
            return NetworkConfig.apiService.getAttendanceRecords(sessionId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun updateAttendanceManually(sessionId: Int, studentId: Int, status: String) {
        try {
            NetworkConfig.apiService.updateAttendanceManually(sessionId, studentId, UpdateAttendanceRequest(status))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getStudentAttendanceHistory(classId: Int): List<StudentAttendanceHistoryRecord> {
        val user = _currentUser.value ?: return emptyList()
        try {
            return NetworkConfig.apiService.getStudentAttendanceHistory(classId, user.userId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    private fun serverMessage(e: HttpException): String? {
        return try {
            val errorBody = e.response()?.errorBody()?.string()
            if (!errorBody.isNullOrEmpty()) {
                val json = JSONObject(errorBody)
                if (json.has("message")) json.getString("message") else null
            } else null
        } catch (ex: Exception) {
            null
        }
    }

    suspend fun checkIn(classId: Int, code: String? = null, qrToken: String? = null): CheckInResult {
        val user = _currentUser.value ?: return CheckInResult.Failure(LanguageManager.strings().notLoggedIn)
        return try {
            CheckInResult.Success(NetworkConfig.apiService.checkIn(classId, CheckInRequest(user.userId, code, qrToken)))
        } catch (e: HttpException) {
            when {
                e.code() == 409 -> {
                    val message = serverMessage(e)?.lowercase() ?: ""
                    when {
                        message.contains("leave") -> CheckInResult.Blocked("LEAVE")
                        message.contains("adjusted") -> CheckInResult.Blocked("ADJUSTED")
                        else -> CheckInResult.NoActiveSession
                    }
                }
                e.code() == 400 && !code.isNullOrBlank() -> CheckInResult.InvalidCredential("CODE")
                e.code() == 400 && !qrToken.isNullOrBlank() -> CheckInResult.InvalidCredential("QR")
                e.code() == 401 -> CheckInResult.Failure(LanguageManager.strings().sessionExpired)
                e.code() == 403 -> CheckInResult.Failure(LanguageManager.strings().permissionDenied)
                e.code() == 400 -> CheckInResult.Failure(parseError(e))
                else -> CheckInResult.Failure(LanguageManager.strings().checkInFailed)
            }
        } catch (e: Throwable) {
            CheckInResult.Failure(parseError(e))
        }
    }

    suspend fun stopAttendanceSession(sessionId: Int): AttendanceSession {
        val user = _currentUser.value ?: throw Exception(LanguageManager.strings().notLoggedIn)
        try {
            return NetworkConfig.apiService.stopAttendanceSession(sessionId, StopSessionRequest(user.userId))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getTeacherSession(sessionId: Int): TeacherSession {
        try {
            return NetworkConfig.apiService.getTeacherSession(sessionId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getLiveSession(sessionId: Int): LiveSession {
        try {
            return NetworkConfig.apiService.getLiveSession(sessionId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getQrCode(sessionId: Int): QrInfo {
        try {
            return NetworkConfig.apiService.getQrCode(sessionId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    // ===== 导出 =====
    // @Streaming 响应必须在 Dispatchers.IO 读取并显式关闭流；空响应体/空文件提示导出失败
    suspend fun downloadSessionExport(sessionId: Int): Pair<String, ByteArray> = withContext(Dispatchers.IO) {
        try {
            val response = NetworkConfig.apiService.exportSessionAttendance(sessionId)
            if (!response.isSuccessful) throw HttpException(response)
            val body = response.body() ?: throw Exception(LanguageManager.strings().exportFailed)
            val bytes = body.use { it.bytes() }
            if (bytes.isEmpty()) throw Exception(LanguageManager.strings().exportFailed)
            "attendance-session-$sessionId.xlsx" to bytes
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun downloadClassExport(classId: Int, from: String?, to: String?): Pair<String, ByteArray> =
        withContext(Dispatchers.IO) {
            try {
                val response = NetworkConfig.apiService.exportClassAttendance(classId, from, to)
                if (!response.isSuccessful) throw HttpException(response)
                val body = response.body() ?: throw Exception(LanguageManager.strings().exportFailed)
                val bytes = body.use { it.bytes() }
                if (bytes.isEmpty()) throw Exception(LanguageManager.strings().exportFailed)
                "attendance-class-$classId.xlsx" to bytes
            } catch (e: Throwable) {
                throw Exception(parseError(e))
            }
        }

    // ===== 请假 =====
    suspend fun submitLeave(request: CreateLeaveRequest): LeaveItem {
        try {
            return NetworkConfig.apiService.submitLeave(request)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getMyLeaves(classId: Int? = null): List<LeaveItem> {
        try {
            return NetworkConfig.apiService.getMyLeaves(classId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun cancelLeave(leaveId: Int) {
        try {
            val response = NetworkConfig.apiService.cancelLeave(leaveId)
            if (!response.isSuccessful) throw HttpException(response)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getTeacherLeaves(classId: Int? = null, status: String? = null): List<LeaveItem> {
        try {
            return NetworkConfig.apiService.getTeacherLeaves(classId, status)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun reviewLeave(leaveId: Int, approve: Boolean, comment: String?): LeaveItem {
        try {
            return NetworkConfig.apiService.reviewLeave(leaveId, ReviewRequest(approve, comment))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    // ===== 补签申诉 =====
    suspend fun submitAppeal(sessionId: Int, reason: String): AppealItem {
        try {
            return NetworkConfig.apiService.submitAppeal(CreateAppealRequest(sessionId, reason))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getMyAppeals(): List<AppealItem> {
        try {
            return NetworkConfig.apiService.getMyAppeals()
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun getTeacherAppeals(classId: Int? = null, status: String? = null): List<AppealItem> {
        try {
            return NetworkConfig.apiService.getTeacherAppeals(classId, status)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

    suspend fun reviewAppeal(appealId: Int, approve: Boolean, comment: String?, targetStatus: String? = null): AppealItem {
        try {
            return NetworkConfig.apiService.reviewAppeal(appealId, ReviewRequest(approve, comment, targetStatus))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }
}
