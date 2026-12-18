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

interface ApiService {
    // AUTH
    @POST("api/auth/register")
    suspend fun register(@Body request: RegisterRequest): User

    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): User

    // PROFILE
    @GET("api/users/me")
    suspend fun getProfile(): Profile

    @PUT("api/users/me")
    suspend fun updateProfile(@Body request: UpdateProfileRequest): Profile

    @PUT("api/users/me/password")
    suspend fun changePassword(@Body request: ChangePasswordRequest): Response<Unit>

    // CLASSROOM
    @POST("api/classrooms")
    suspend fun createClassroom(@Body request: CreateClassRequest): Classroom

    @GET("api/classrooms/teacher/{teacherId}")
    suspend fun getTeacherClasses(@Path("teacherId") teacherId: Int): List<Classroom>

    @GET("api/classrooms/student/{studentId}")
    suspend fun getStudentClasses(@Path("studentId") studentId: Int): List<Classroom>

    @POST("api/classrooms/join")
    suspend fun joinClassroom(@Body request: JoinClassRequest): Classroom

    @DELETE("api/classrooms/{classId}/membership")
    suspend fun leaveClassroom(@Path("classId") classId: Int): Response<Unit>

    @DELETE("api/classrooms/{classId}")
    suspend fun deleteClassroom(@Path("classId") classId: Int): Response<Unit>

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

    @GET("api/classrooms/{classId}/members")
    suspend fun getMembers(@Path("classId") classId: Int, @Query("search") search: String? = null): List<Member>

    @DELETE("api/classrooms/{classId}/members/{studentId}")
    suspend fun removeMember(@Path("classId") classId: Int, @Path("studentId") studentId: Int): Response<Unit>

    @GET("api/classrooms/{classId}/members/{studentId}/attendance")
    suspend fun getMemberAttendance(@Path("classId") classId: Int, @Path("studentId") studentId: Int): List<StudentAttendanceHistoryRecord>

    @POST("api/classrooms/{classId}/random-student")
    suspend fun randomStudent(@Path("classId") classId: Int): RandomRollCall

    @GET("api/classrooms/{classId}/stats")
    suspend fun getTeacherStats(
        @Path("classId") classId: Int,
        @Query("from") from: String?,
        @Query("to") to: String?
    ): TeacherStats

    @GET("api/classrooms/{classId}/attendance/me/stats")
    suspend fun getStudentStats(@Path("classId") classId: Int, @Query("month") month: String?): StudentStats

    @Streaming
    @GET("api/classrooms/{classId}/attendance/export")
    suspend fun exportClassAttendance(
        @Path("classId") classId: Int,
        @Query("from") from: String?,
        @Query("to") to: String?
    ): Response<ResponseBody>

    @GET("api/classrooms/{classId}/leaves")
    suspend fun getClassLeaves(@Path("classId") classId: Int, @Query("status") status: String? = null): List<LeaveItem>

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

    @POST("api/classes/{classId}/attendance/check-in")
    suspend fun checkIn(
        @Path("classId") classId: Int,
        @Body request: CheckInRequest
    ): CheckInResponse

    @POST("api/attendance/sessions/{sessionId}/stop")
    suspend fun stopAttendanceSession(
        @Path("sessionId") sessionId: Int,
        @Body request: StopSessionRequest
    ): AttendanceSession

    @GET("api/attendance/sessions/{sessionId}/teacher")
    suspend fun getTeacherSession(@Path("sessionId") sessionId: Int): TeacherSession

    @GET("api/attendance/sessions/{sessionId}/live")
    suspend fun getLiveSession(@Path("sessionId") sessionId: Int): LiveSession

    @GET("api/attendance/sessions/{sessionId}/qr")
    suspend fun getQrCode(@Path("sessionId") sessionId: Int): QrInfo

    @Streaming
    @GET("api/attendance/sessions/{sessionId}/export")
    suspend fun exportSessionAttendance(@Path("sessionId") sessionId: Int): Response<ResponseBody>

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

data class RegisterRequest(
    val email: String,
    val password: String,
    val role: String
)

data class LoginRequest(
    val email: String,
    val password: String
)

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
