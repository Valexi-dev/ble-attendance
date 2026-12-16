package com.example.ble_app.data

import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

interface ApiService {
    // AUTH
    @POST("api/auth/register")
    suspend fun register(@Body request: RegisterRequest): User

    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): User

    // CLASSROOM
    @POST("api/classrooms")
    suspend fun createClassroom(@Body request: CreateClassRequest): Classroom

    @GET("api/classrooms/teacher/{teacherId}")
    suspend fun getTeacherClasses(@Path("teacherId") teacherId: Int): List<Classroom>

    @GET("api/classrooms/student/{studentId}")
    suspend fun getStudentClasses(@Path("studentId") studentId: Int): List<Classroom>

    @POST("api/classrooms/join")
    suspend fun joinClassroom(@Body request: JoinClassRequest): Classroom

    /** 学生退出班级：服务端从登录会话识别学生身份，只删除本人成员关系。 */
    @DELETE("api/classrooms/{classId}/membership")
    suspend fun leaveClassroom(@Path("classId") classId: Int): Response<Unit>

    /** 教师删除自己创建的班级：服务端校验登录身份与班级归属。 */
    @DELETE("api/classrooms/{classId}")
    suspend fun deleteClassroom(@Path("classId") classId: Int): Response<Unit>

    @GET("api/classrooms/{classroomId}")
    suspend fun getClassroomById(@Path("classroomId") classroomId: Int): Classroom

    @GET("api/classrooms/code/{code}")
    suspend fun getClassroomByCode(@Path("code") code: String): Classroom

    // ATTENDANCE
    @POST("api/attendance/sessions")
    suspend fun createAttendanceSession(@Body request: CreateSessionRequest): AttendanceSession

    @GET("api/classes/{classId}/attendance/sessions")
    suspend fun getSessionsForClassroom(@Path("classId") classId: Int): List<AttendanceSession>

    @GET("api/attendance/sessions/{sessionId}/records")
    suspend fun getAttendanceRecords(@Path("sessionId") sessionId: Int): List<AttendanceRecord>

    @PUT("api/attendance/sessions/{sessionId}/students/{studentId}")
    suspend fun updateAttendanceManually(
        @Path("sessionId") sessionId: Int,
        @Path("studentId") studentId: Int,
        @Body request: UpdateAttendanceRequest
    ): AttendanceRecord

    @GET("api/classes/{classId}/attendance/student/{studentId}")
    suspend fun getStudentAttendanceHistory(
        @Path("classId") classId: Int,
        @Path("studentId") studentId: Int
    ): List<StudentAttendanceHistoryRecord>

    /** 学生签到：服务端按班级挑选已发起且进行中的场次，客户端不提交 sessionId 或时间。 */
    @POST("api/classes/{classId}/attendance/check-in")
    suspend fun checkIn(
        @Path("classId") classId: Int,
        @Body request: CheckInRequest
    ): CheckInResponse

    /** 教师结束签到：仅本班任课教师可操作。 */
    @POST("api/attendance/sessions/{sessionId}/stop")
    suspend fun stopAttendanceSession(
        @Path("sessionId") sessionId: Int,
        @Body request: StopSessionRequest
    ): AttendanceSession
}

data class RegisterRequest(
    val email: String,
    val password: String,
    val role: String
)

data class LoginRequest(
    val email: String,
    val password: String
)

data class CreateSessionRequest(
    val classId: Int,
    val date: String,
    val startTime: String,
    val endTime: String,
    val teacherId: Int
)

/**
 * 登录会话 Cookie 只保存在内存中。登录成功后服务端返回的 JSESSIONID 会自动随请求发送，
 * 退出登录或切换账号时清空，避免把上一个账号的会话带给下一个账号。
 */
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

    /** 退出登录或切换账号前清空内存中的登录会话。 */
    fun clearSession() {
        InMemorySessionCookies.clear()
    }
}
