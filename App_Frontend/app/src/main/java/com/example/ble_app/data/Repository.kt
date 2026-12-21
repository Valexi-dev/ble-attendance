// 文件作用：仓库层（Repository）——页面与网络之间的唯一数据入口，负责登录态与班级列表状态流、调用 ApiService、统一把异常翻译成当前语言的提示文案。
// 关联入口：MainActivity 监听 Repository.currentUser 判断登录态；各 Screen 页面调用本对象的 suspend 方法（通常放在 rememberCoroutineScope().launch 中）。
// 约定：业务方法失败时统一 throw Exception(本地化消息)，由页面 catch 后显示；checkIn 例外，用 CheckInResult 区分多种结果。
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

// Repository：进程内单例（Kotlin object），保存全局登录用户与班级列表两个 StateFlow，供 Compose 界面自动订阅刷新。
object Repository {
// _currentUser 私有可变，currentUser 对外只读；值为 null 表示未登录。
    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser

// 当前用户的班级列表缓存；登录后由 fetchClassrooms 拉取，建班/入班/退班/删班后同步更新。
    private val _classrooms = MutableStateFlow<List<Classroom>>(emptyList())
    val classrooms: StateFlow<List<Classroom>> = _classrooms

// 设置当前登录用户（登录成功或退出时使用）。
    fun setCurrentUser(user: User?) {
        _currentUser.value = user
    }

// updateCurrentUser：个人资料修改成功后，用最新 Profile 字段同步内存中的 currentUser，保持界面昵称/头像即时更新。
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

// parseError：把所有异常翻译为用户可读的本地化文案。
// IOException -> 无法连接服务器；HttpException 按状态码：401 会话过期、403 无权限、404 资源不存在、400 参数/凭证错误、409 冲突，优先使用后端返回 JSON 的 message 字段。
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

// 【答辩定位：登录】login：先清空旧 Cookie，再调用登录接口；成功后把返回的 User 写入 _currentUser 作为全局登录态，失败抛出本地化异常。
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

// 【答辩定位：注册】register：去除邮箱首尾空格后提交；409 邮箱已存在，400 注册信息不合法，其余走通用错误解析。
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

// logout：清空当前用户、班级缓存和内存 Cookie，回到未登录状态。
    fun logout() {
        _currentUser.value = null
        _classrooms.value = emptyList()
        NetworkConfig.clearSession()
    }

// fetchClassrooms：按当前角色调用教师/学生班级列表接口并更新缓存；失败只打日志不弹错（首页静默刷新）。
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

// 【答辩定位：建班】createClassroom：以当前用户 id 作为 teacherId 创建班级，成功后立即刷新班级列表。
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

// 按邀请码查询班级信息（加入前预览/校验邀请码）。
    suspend fun getClassroomByCode(code: String): Classroom {
        try {
            return NetworkConfig.apiService.getClassroomByCode(code)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

// 【答辩定位：入班】joinClassroom：以当前学生 id + 邀请码加入班级，成功后刷新班级列表。
    suspend fun joinClassroom(code: String) {
        val user = _currentUser.value ?: throw Exception(LanguageManager.strings().notLoggedIn)
        try {
            NetworkConfig.apiService.joinClassroom(JoinClassRequest(user.userId, code))
            fetchClassrooms()
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

// 学生退出班级：DELETE membership；成功后从本地缓存列表移除该班级；404 使用专门提示。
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

// 教师删除班级：DELETE classroom；成功后从本地缓存列表移除。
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

// 本地缓存维护：removeClassroomLocally 移除指定班级；replacementClassroom 用更新后的班级替换同 id 项；
// removalError 把退班/删班失败的状态码映射为本地化消息。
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

// 【答辩定位：个人资料】getProfile 查询资料；updateProfile 修改后同步 currentUser；changePassword 改密，400 视为旧密码不正确。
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

// 成员查询/移除/查看成员考勤、班级改名、重置邀请码、开关加入权限、随机点名。
    // ===== 成员管理与班级设置 =====
// 【答辩定位：班级成员】getMembers：查询成员列表，空白搜索词转为 null 表示不过滤。
    suspend fun getMembers(classId: Int, search: String? = null): List<Member> {
        try {
            return NetworkConfig.apiService.getMembers(classId, search?.takeIf { it.isNotBlank() })
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

// 【答辩定位：班级成员】removeMember：把指定学生移出班级。
    suspend fun removeMember(classId: Int, studentId: Int) {
        try {
            val response = NetworkConfig.apiService.removeMember(classId, studentId)
            if (!response.isSuccessful) throw HttpException(response)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

// 【答辩定位：班级成员】getMemberAttendance：教师查看某成员在本班的全部考勤历史。
    suspend fun getMemberAttendance(classId: Int, studentId: Int): List<StudentAttendanceHistoryRecord> {
        try {
            return NetworkConfig.apiService.getMemberAttendance(classId, studentId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

// 班级改名、重置邀请码、修改是否允许加入（joinOpen）；成功后都用返回的 Classroom 替换本地缓存。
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

// 【答辩定位：随机点名】randomStudent：请求随机学生；404 表示班级没有可点名学生。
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

// 【答辩定位：统计】getTeacherStats 教师按日期范围看班级统计；getStudentStats 学生按月看个人统计。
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

// 场次创建、场次列表、考勤记录、手工改状态、学生历史、签到、结束场次、实时看板、动态二维码。
    // ===== 考勤 =====
// 【答辩定位：发起签到】createAttendanceSession：以当前登录教师 id 作为 teacherId，提交日期/起止时间/签到模式（NORMAL 普通 / CODE 数字口令 / QR 动态二维码）/口令（仅 CODE 使用）/提前与迟到分钟数/是否允许补签。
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

// getSessionsForClassroom：查询某班级全部签到场次（班级详情页展示历史与进行中场次）。
    suspend fun getSessionsForClassroom(classId: Int): List<AttendanceSession> {
        try {
            return NetworkConfig.apiService.getSessionsForClassroom(classId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

// getAttendanceRecords：查询某场次全部学生考勤记录（教师端考勤明细）。
    suspend fun getAttendanceRecords(sessionId: Int): List<AttendanceRecord> {
        try {
            return NetworkConfig.apiService.getAttendanceRecords(sessionId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

// updateAttendanceManually：教师手工修改某学生在某场次的状态（如改为 PRESENT/ABSENT/LEAVE）。
    suspend fun updateAttendanceManually(sessionId: Int, studentId: Int, status: String) {
        try {
            NetworkConfig.apiService.updateAttendanceManually(sessionId, studentId, UpdateAttendanceRequest(status))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

// getStudentAttendanceHistory：以当前登录学生 id 查询本人在某班的历史考勤；未登录返回空列表。
    suspend fun getStudentAttendanceHistory(classId: Int): List<StudentAttendanceHistoryRecord> {
        val user = _currentUser.value ?: return emptyList()
        try {
            return NetworkConfig.apiService.getStudentAttendanceHistory(classId, user.userId)
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

// serverMessage：安全解析 HTTP 错误响应体 JSON 中的 message 字段，解析失败返回 null。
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

// 【答辩定位：学生签到】checkIn：提交签到（数字口令 code 或动态二维码 qrToken 二选一）。
// 结果映射：409 时根据后端 message 区分请假覆盖（Blocked LEAVE）、人工更正（Blocked ADJUSTED）或无进行中场次（NoActiveSession）；
// 400 且带口令 -> InvalidCredential(CODE)；400 且带二维码令牌 -> InvalidCredential(QR)；401/403/其他分别给出会话过期、无权限或签到失败提示。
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

// 教师结束签到：body 携带当前教师 id 供后端校验任课教师身份。
    suspend fun stopAttendanceSession(sessionId: Int): AttendanceSession {
        val user = _currentUser.value ?: throw Exception(LanguageManager.strings().notLoggedIn)
        try {
            return NetworkConfig.apiService.stopAttendanceSession(sessionId, StopSessionRequest(user.userId))
        } catch (e: Throwable) {
            throw Exception(parseError(e))
        }
    }

// 【答辩定位：实时看板】教师端场次详情、实时看板数据、动态二维码信息（均供 LiveSessionScreen 轮询使用）。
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

// 【答辩定位：Excel保存】【答辩定位：Excel分享】downloadSessionExport / downloadClassExport 都在 Dispatchers.IO 读取 @Streaming 响应体并 close，返回（客户端建议文件名, xlsx 字节数组）；服务端只返回同一份 xlsx 字节，保存到手机还是分享由 QrUtils.ExcelExportControls 的按钮决定。
// downloadSessionExport：下载单场次 Excel，客户端文件名 attendance-session-<id>.xlsx；
// downloadClassExport：下载班级区间 Excel（from/to 可为 null），客户端文件名 attendance-class-<id>.xlsx；空响应体或 0 字节视为导出失败。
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

// 【答辩定位：请假】提交请假、查询我的请假、撤销请假、教师查询请假列表、教师审批请假（approve + comment）。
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

// 【答辩定位：补签】提交补签（场次 id + 原因）、查询我的申诉、教师查询申诉、教师审批（可指定 targetStatus 目标考勤状态）。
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
