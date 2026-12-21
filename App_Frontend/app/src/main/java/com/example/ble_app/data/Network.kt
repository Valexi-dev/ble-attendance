// 文件作用：网络层——用 Retrofit + OkHttp + Gson 定义后端 REST 接口（ApiService）、请求体、内存 Cookie 会话与全局单例 NetworkConfig。
// 关联入口：Repository.kt 通过 NetworkConfig.apiService 调用各接口；后端地址为常量 API_BASE_URL。
package com.example.ble_app.data

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

// ApiService：后端全部接口的 Retrofit 声明。suspend 函数发起异步请求并挂起等待响应（OkHttp 在后台执行网络 IO，Retrofit 回调后恢复协程），调用方需在协程中调用；
// 返回 Response<Unit> 的接口用于需要判断 HTTP 状态码（如 204/错误）的操作，其余直接返回解析后的模型或抛出 HttpException。
interface ApiService {
    // AUTH
// 【答辩定位：注册】POST api/auth/register：邮箱+密码+角色注册，返回 User。
    @POST("api/auth/register")
    suspend fun register(@Body request: RegisterRequest): User

// 【答辩定位：登录】POST api/auth/login：邮箱+密码登录，后端写入会话 Cookie，返回 User。
    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): User

    // PROFILE
// 【答辩定位：个人资料】GET api/users/me 获取当前登录用户资料；PUT api/users/me 修改资料；PUT api/users/me/password 修改密码。
    @GET("api/users/me")
    suspend fun getProfile(): Profile

    @PUT("api/users/me")
    suspend fun updateProfile(@Body request: UpdateProfileRequest): Profile

    @PUT("api/users/me/password")
    suspend fun changePassword(@Body request: ChangePasswordRequest): Response<Unit>

    // CLASSROOM
// 【答辩定位：建班】POST api/classrooms：教师创建班级（body 含 teacherId 与班级名）。
    @POST("api/classrooms")
    suspend fun createClassroom(@Body request: CreateClassRequest): Classroom

// 按教师/学生查询所属班级列表。
    @GET("api/classrooms/teacher/{teacherId}")
    suspend fun getTeacherClasses(@Path("teacherId") teacherId: Int): List<Classroom>

    @GET("api/classrooms/student/{studentId}")
    suspend fun getStudentClasses(@Path("studentId") studentId: Int): List<Classroom>

// 【答辩定位：入班】POST api/classrooms/join：学生凭邀请码加入班级。
    @POST("api/classrooms/join")
    suspend fun joinClassroom(@Body request: JoinClassRequest): Classroom

// 退出班级（学生）/ 删除班级（教师）。
    @DELETE("api/classrooms/{classId}/membership")
    suspend fun leaveClassroom(@Path("classId") classId: Int): Response<Unit>

    @DELETE("api/classrooms/{classId}")
    suspend fun deleteClassroom(@Path("classId") classId: Int): Response<Unit>

// 按班级 id 或邀请码查询班级详情；改名、重置邀请码、修改加入权限（joinOpen）。
    @GET("api/classrooms/{classroomId}")
    suspend fun getClassroomById(@Path("classroomId") classroomId: Int): Classroom

    @GET("api/classrooms/code/{code}")
    suspend fun getClassroomByCode(@Path("code") code: String): Classroom

    @PATCH("api/classrooms/{classId}")
    suspend fun renameClassroom(@Path("classId") classId: Int, @Body request: UpdateClassroomRequest): Classroom

    @POST("api/classrooms/{classId}/reset-code")
    suspend fun resetClassCode(@Path("classId") classId: Int): Classroom

    @PATCH("api/classrooms/{classId}/settings")
    suspend fun updateClassroomSettings(@Path("classId") classId: Int, @Body request: ClassroomSettingsRequest): Classroom

// 【答辩定位：班级成员】成员列表（可按 search 搜索）、移除成员、查看某成员在本班的考勤历史。
    @GET("api/classrooms/{classId}/members")
    suspend fun getMembers(@Path("classId") classId: Int, @Query("search") search: String? = null): List<Member>

    @DELETE("api/classrooms/{classId}/members/{studentId}")
    suspend fun removeMember(@Path("classId") classId: Int, @Path("studentId") studentId: Int): Response<Unit>

    @GET("api/classrooms/{classId}/members/{studentId}/attendance")
    suspend fun getMemberAttendance(@Path("classId") classId: Int, @Path("studentId") studentId: Int): List<StudentAttendanceHistoryRecord>

// 【答辩定位：随机点名】POST api/classrooms/{classId}/random-student：从班级成员中随机抽取一名学生。
    @POST("api/classrooms/{classId}/random-student")
    suspend fun randomStudent(@Path("classId") classId: Int): RandomRollCall

// 【答辩定位：统计】GET .../stats：教师查看班级考勤统计（可按 from/to 日期过滤）。
    @GET("api/classrooms/{classId}/stats")
    suspend fun getTeacherStats(
        @Path("classId") classId: Int,
        @Query("from") from: String?,
        @Query("to") to: String?
    ): TeacherStats

// 【答辩定位：统计】GET .../attendance/me/stats：学生查看本人在该班的考勤统计（按月 month）。
    @GET("api/classrooms/{classId}/attendance/me/stats")
    suspend fun getStudentStats(@Path("classId") classId: Int, @Query("month") month: String?): StudentStats

// 【答辩定位：Excel保存】【答辩定位：Excel分享】GET .../attendance/export：@Streaming 流式下载班级考勤 Excel（服务端只返回同一份 xlsx 字节，保存到手机或分享由手机端按钮决定），按 from/to 过滤。
    @Streaming
    @GET("api/classrooms/{classId}/attendance/export")
    suspend fun exportClassAttendance(
        @Path("classId") classId: Int,
        @Query("from") from: String?,
        @Query("to") to: String?
    ): Response<ResponseBody>

// 【答辩定位：请假】GET .../leaves：教师查看某班级请假单（可按 status 过滤，仅任课教师可访问）。
    @GET("api/classrooms/{classId}/leaves")
    suspend fun getClassLeaves(@Path("classId") classId: Int, @Query("status") status: String? = null): List<LeaveItem>

    // ATTENDANCE
// 【答辩定位：发起签到】POST api/attendance/sessions：教师创建签到场次。
    @POST("api/attendance/sessions")
    suspend fun createAttendanceSession(@Body request: CreateSessionRequest): AttendanceSession

// 查询班级全部签到场次列表。
    @GET("api/classes/{classId}/attendance/sessions")
    suspend fun getSessionsForClassroom(@Path("classId") classId: Int): List<AttendanceSession>

// 查询某场次的全部学生考勤记录（仅教师可访问）；PUT 手工修改某学生考勤状态。
    @GET("api/attendance/sessions/{sessionId}/records")
    suspend fun getAttendanceRecords(@Path("sessionId") sessionId: Int): List<AttendanceRecord>

    @PUT("api/attendance/sessions/{sessionId}/students/{studentId}")
    suspend fun updateAttendanceManually(
        @Path("sessionId") sessionId: Int,
        @Path("studentId") studentId: Int,
        @Body request: UpdateAttendanceRequest
    ): AttendanceRecord

// 查询某学生在某班的考勤历史（学生端班级详情展示）。
    @GET("api/classes/{classId}/attendance/student/{studentId}")
    suspend fun getStudentAttendanceHistory(
        @Path("classId") classId: Int,
        @Path("studentId") studentId: Int
    ): List<StudentAttendanceHistoryRecord>

// 【答辩定位：学生签到】POST api/classes/{classId}/attendance/check-in：学生提交签到，body 可带数字口令 code 或动态二维码令牌 qrToken。
    @POST("api/classes/{classId}/attendance/check-in")
    suspend fun checkIn(
        @Path("classId") classId: Int,
        @Body request: CheckInRequest
    ): CheckInResponse

// 教师结束签到场次（body 带 teacherId 校验任课教师身份）。
    @POST("api/attendance/sessions/{sessionId}/stop")
    suspend fun stopAttendanceSession(
        @Path("sessionId") sessionId: Int,
        @Body request: StopSessionRequest
    ): AttendanceSession

// 【答辩定位：实时看板】查询教师端场次详情（含口令/二维码模式）、实时看板数据与当前动态二维码信息。
    @GET("api/attendance/sessions/{sessionId}/teacher")
    suspend fun getTeacherSession(@Path("sessionId") sessionId: Int): TeacherSession

    @GET("api/attendance/sessions/{sessionId}/live")
    suspend fun getLiveSession(@Path("sessionId") sessionId: Int): LiveSession

    @GET("api/attendance/sessions/{sessionId}/qr")
    suspend fun getQrCode(@Path("sessionId") sessionId: Int): QrInfo

// 【答辩定位：Excel保存】【答辩定位：Excel分享】GET api/attendance/sessions/{sessionId}/export：@Streaming 下载单场次考勤 Excel（服务端只返回 xlsx 字节，保存到手机或分享由手机端按钮决定）。
    @Streaming
    @GET("api/attendance/sessions/{sessionId}/export")
    suspend fun exportSessionAttendance(@Path("sessionId") sessionId: Int): Response<ResponseBody>

// 【答辩定位：请假】提交请假、查询我的请假、撤销请假；教师查询待审批请假并审批。
    // LEAVE
    @POST("api/leaves")
    suspend fun submitLeave(@Body request: CreateLeaveRequest): LeaveItem

    @GET("api/leaves/mine")
    suspend fun getMyLeaves(@Query("classId") classId: Int? = null): List<LeaveItem>

    @DELETE("api/leaves/{leaveId}")
    suspend fun cancelLeave(@Path("leaveId") leaveId: Int): Response<Unit>

    @GET("api/leaves/teacher")
    suspend fun getTeacherLeaves(
        @Query("classId") classId: Int? = null,
        @Query("status") status: String? = null
    ): List<LeaveItem>

    @POST("api/leaves/{leaveId}/review")
    suspend fun reviewLeave(@Path("leaveId") leaveId: Int, @Body request: ReviewRequest): LeaveItem

// 【答辩定位：补签】提交补签申诉、查询我的申诉；教师查询班级申诉并审批（通过时可指定目标状态）。
    // APPEAL
    @POST("api/appeals")
    suspend fun submitAppeal(@Body request: CreateAppealRequest): AppealItem

    @GET("api/appeals/mine")
    suspend fun getMyAppeals(): List<AppealItem>

    @GET("api/appeals/teacher")
    suspend fun getTeacherAppeals(
        @Query("classId") classId: Int? = null,
        @Query("status") status: String? = null
    ): List<AppealItem>

    @POST("api/appeals/{appealId}/review")
    suspend fun reviewAppeal(@Path("appealId") appealId: Int, @Body request: ReviewRequest): AppealItem
}

// 注册请求体：email + password + role（"STUDENT" / "TEACHER"）。
data class RegisterRequest(
    val email: String,
    val password: String,
    val role: String
)

// 登录请求体：email + password。
data class LoginRequest(
    val email: String,
    val password: String
)

// 内存 Cookie 仓库：保存后端 Set-Cookie 下发的会话 Cookie，后续请求自动带上；进程被杀后清空，因此重启应用需重新登录。
// saveFromResponse 会按 name+domain+path 覆盖旧 Cookie 并忽略已过期项；loadForRequest 先清理过期再按 URL 匹配；clear 用于退出登录。
private object InMemorySessionCookies : CookieJar {
    private val saved = mutableListOf<Cookie>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val now = System.currentTimeMillis()
        saved.removeAll { stored ->
            cookies.any { incoming ->
                incoming.name() == stored.name() &&
                    incoming.domain() == stored.domain() &&
                    incoming.path() == stored.path()
            }
        }
        saved.addAll(cookies.filter { it.expiresAt() > now })
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        saved.removeAll { it.expiresAt() <= now }
        return saved.filter { it.matches(url) }
    }

    @Synchronized
    fun clear() {
        saved.clear()
    }
}

// NetworkConfig：网络层单例；API_BASE_URL 为后端服务根地址（OkHttp 要求以 / 结尾），apiService 用 lazy 只创建一次。
// OkHttpClient 挂载 InMemorySessionCookies 以维持登录会话；GsonConverterFactory 负责 JSON 与 Kotlin data class 互转。
object NetworkConfig {
    // Centralized Base URL
    const val API_BASE_URL = "http://180.76.250.209:8080/"

    val apiService: ApiService by lazy {
        val client = OkHttpClient.Builder()
            .cookieJar(InMemorySessionCookies)
            .build()
        Retrofit.Builder()
            .baseUrl(API_BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }

// clearSession：退出登录/切换账号时清空内存 Cookie，防止旧会话串用。
    /** 退出登录或切换账号前清空内存中的登录会话。 */
    fun clearSession() {
        InMemorySessionCookies.clear()
    }
}
