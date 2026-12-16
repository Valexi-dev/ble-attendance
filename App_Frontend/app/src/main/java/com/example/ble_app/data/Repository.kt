package com.example.ble_app.data

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import retrofit2.HttpException
import org.json.JSONObject
import java.io.IOException
import com.example.ble_app.i18n.LanguageManager
import com.example.ble_app.i18n.fill

object Repository {
    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser

    private val _classrooms = MutableStateFlow<List<Classroom>>(emptyList())
    val classrooms: StateFlow<List<Classroom>> = _classrooms

    fun setCurrentUser(user: User?) {
        _currentUser.value = user
    }

    fun parseError(e: Throwable): String {
        // Print the full stack trace to Logcat for debug visibility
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
            // 切换账号时先丢弃上一个账号的会话 Cookie，再建立新的登录会话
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
            // 邮箱去首尾空格后提交，密码保持用户输入原样
            return NetworkConfig.apiService.register(RegisterRequest(email.trim(), password, role))
        } catch (e: HttpException) {
            // 注册页使用注册场景的提示，避免把登录失败文案显示出来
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

    /**
     * 学生退出班级。服务端成功后立即从本机列表移除，随后由工作台进入时重新拉取；
     * 后续刷新失败也不会反过来报“退出失败”。
     */
    suspend fun leaveClassroom(classId: Int) {
        if (_currentUser.value == null) {
            throw Exception(LanguageManager.strings().notLoggedIn)
        }
        try {
            val response = NetworkConfig.apiService.leaveClassroom(classId)
            if (!response.isSuccessful) {
                throw HttpException(response)
            }
        } catch (e: HttpException) {
            throw Exception(removalError(e, LanguageManager.strings().leaveClassroomNotFound))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
        removeClassroomLocally(classId)
    }

    /**
     * 教师删除自己的班级。服务端成功后立即从本机列表移除，随后由工作台进入时重新拉取；
     * 后续刷新失败也不会反过来报“删除失败”。
     */
    suspend fun deleteClassroom(classId: Int) {
        if (_currentUser.value == null) {
            throw Exception(LanguageManager.strings().notLoggedIn)
        }
        try {
            val response = NetworkConfig.apiService.deleteClassroom(classId)
            if (!response.isSuccessful) {
                throw HttpException(response)
            }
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

    /** 把破坏性操作的 401/403/404 转换成当前语言的提示，避免直接显示服务器英文消息。 */
    private fun removalError(e: HttpException, notFoundMessage: String): String {
        val strings = LanguageManager.strings()
        return when (e.code()) {
            401 -> strings.sessionExpired
            403 -> strings.permissionDenied
            404 -> notFoundMessage
            else -> strings.serverError.fill(e.code())
        }
    }

    suspend fun createAttendanceSession(classId: Int, date: String, startTime: String, endTime: String): AttendanceSession {
        val user = _currentUser.value ?: throw Exception(LanguageManager.strings().notLoggedIn)
        try {
            return NetworkConfig.apiService.createAttendanceSession(
                CreateSessionRequest(classId, date, startTime, endTime, user.userId)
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

    suspend fun checkIn(classId: Int): CheckInResult {
        val user = _currentUser.value ?: return CheckInResult.Failure(LanguageManager.strings().notLoggedIn)
        return try {
            CheckInResult.Success(NetworkConfig.apiService.checkIn(classId, CheckInRequest(user.userId)))
        } catch (e: HttpException) {
            // 409 表示本班当前没有进行中的签到，交给界面用本地化文案展示
            if (e.code() == 409) CheckInResult.NoActiveSession
            else CheckInResult.Failure(LanguageManager.strings().checkInFailed)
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
}
