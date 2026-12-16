package com.example.ble_app.i18n

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class AppLanguage(val tag: String) {
    CHINESE("zh"),
    ENGLISH("en")
}

/**
 * 全局语言状态：默认中文，用户选择后写入 SharedPreferences 持久化。
 */
object LanguageManager {
    private const val PREFS_NAME = "ble_attendance_settings"
    private const val KEY_LANGUAGE = "app_language"

    private val _language = MutableStateFlow(AppLanguage.CHINESE)
    val language: StateFlow<AppLanguage> = _language

    fun init(context: Context) {
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, null)
        _language.value = if (saved == AppLanguage.ENGLISH.tag) AppLanguage.ENGLISH else AppLanguage.CHINESE
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        _language.value = language
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, language.tag)
            .apply()
    }

    /** 供非 Composable 代码（如 Repository）取当前语言的文案 */
    fun strings(): AppStrings = stringsFor(_language.value)
}

/** 供 UI 读取文案，语言切换后自动重组 */
val LocalStrings = staticCompositionLocalOf { stringsFor(AppLanguage.CHINESE) }

fun stringsFor(language: AppLanguage): AppStrings =
    if (language == AppLanguage.ENGLISH) EnglishStrings else ChineseStrings

/** 用 {0}、{1} 占位符填充参数 */
fun String.fill(vararg args: Any?): String {
    var result = this
    args.forEachIndexed { index, arg -> result = result.replace("{$index}", arg.toString()) }
    return result
}

/**
 * 界面文案表。新增文案时同时补充中文和英文两个实例。
 */
class AppStrings(
    // 通用
    val appTitle: String,
    val teacherMode: String,
    val studentMode: String,
    val settings: String,
    val language: String,
    val languageHint: String,
    val back: String,
    val cancel: String,
    val retry: String,
    val refresh: String,
    val loading: String,
    val submitting: String,
    val logout: String,

    // 登录 / 注册
    val teacherLogin: String,
    val studentLogin: String,
    val appSubtitle: String,
    val email: String,
    val password: String,
    val emptyCredentials: String,
    val roleMismatch: String,
    val loginFailed: String,
    val login: String,
    val noAccount: String,
    val createNewAccount: String,
    val registerAccount: String,
    val registerAs: String,
    val registerFailed: String,
    val registerInvalid: String,
    val invalidEmail: String,
    val invalidPassword: String,

    // 工作台
    val teacherDashboard: String,
    val studentDashboard: String,
    val welcome: String,
    val myClasses: String,
    val noClassrooms: String,
    val noJoinedClassrooms: String,
    val defaultTeacher: String,
    val defaultStudent: String,
    val code: String,

    // 班级详情 / 考勤
    val classroomCode: String,
    val classroomIdLine: String,
    val memberCount: String,
    val attendanceControl: String,
    val startNewSession: String,
    val stopSession: String,
    val sessionLive: String,
    val noActiveSession: String,
    val stopSessionFailed: String,
    val previousSessions: String,
    val sessionHint: String,
    val noSessions: String,
    val dateLine: String,
    val timeLine: String,
    val sessionMeta: String,
    val attendanceCheck: String,
    val checkInNow: String,
    val checkInSending: String,
    val checkInFailed: String,
    val checkInNoSession: String,
    val checkInHint: String,
    val recordedHeader: String,
    val statusHeader: String,
    val myHistory: String,
    val noHistory: String,
    val statusSuccess: String,

    // 退出 / 删除班级
    val leaveClassroom: String,
    val leaveClassroomTitle: String,
    val leaveClassroomMessage: String,
    val leaveClassroomConfirm: String,
    val leaveClassroomFailed: String,
    val leaveClassroomNotFound: String,
    val deleteClassroom: String,
    val deleteClassroomTitle: String,
    val deleteClassroomMessage: String,
    val deleteClassroomConfirm: String,
    val deleteClassroomFailed: String,
    val classroomNotFound: String,

    // 创建 / 加入班级
    val createClassroomTitle: String,
    val createdSuccess: String,
    val nameLine: String,
    val shareCode: String,
    val goDashboard: String,
    val createIntro: String,
    val classroomName: String,
    val generateClassroom: String,
    val createFailed: String,
    val joinClassroomTitle: String,
    val joinIntro: String,
    val classroomCodeLabel: String,
    val invalidCode: String,
    val verifyCode: String,
    val classroomFound: String,
    val confirmJoin: String,
    val joinFailed: String,

    // 考勤会话
    val startSessionTitle: String,
    val configSession: String,
    val dateLabel: String,
    val startTimeLabel: String,
    val endTimeLabel: String,
    val timeValidation: String,
    val startAttendance: String,
    val createSessionFailed: String,

    // 考勤记录
    val attendanceTitle: String,
    val sessionIdLine: String,
    val loadRecordsFailed: String,
    val statusLine: String,

    // 状态 / 角色名称
    val roleTeacher: String,
    val roleStudent: String,
    val statusPresent: String,
    val statusAbsent: String,
    val statusScheduled: String,
    val statusActive: String,
    val statusEnded: String,
    val statusInactive: String,

    // 网络 / 系统提示
    val notLoggedIn: String,
    val accountMissing: String,
    val invalidCredentials: String,
    val emailExists: String,
    val serverError: String,
    val cannotConnect: String,
    val unexpectedError: String,
    val sessionExpired: String,
    val permissionDenied: String
)

private val ChineseStrings = AppStrings(
    appTitle = "课堂考勤系统",
    teacherMode = "教师模式",
    studentMode = "学生模式",
    settings = "设置",
    language = "语言 / Language",
    languageHint = "选择应用界面语言",
    back = "返回",
    cancel = "取消",
    retry = "重试",
    refresh = "刷新",
    loading = "加载中…",
    submitting = "提交中…",
    logout = "退出登录",

    teacherLogin = "教师登录",
    studentLogin = "学生登录",
    appSubtitle = "课堂考勤",
    email = "邮箱",
    password = "密码",
    emptyCredentials = "邮箱和密码不能为空",
    roleMismatch = "该账号注册身份为 {0}，而不是 {1}。",
    loginFailed = "登录失败，请检查服务器或账号密码。",
    login = "登录",
    noAccount = "还没有账号？注册 / 创建账号",
    createNewAccount = "创建新账号",
    registerAccount = "注册账号",
    registerAs = "注册为{0}",
    registerFailed = "注册失败，该账号可能已存在。",
    registerInvalid = "注册信息不符合要求，请检查邮箱格式与密码（8~120 位）。",
    invalidEmail = "邮箱格式不正确，请填写完整邮箱地址，例如 name@example.com。",
    invalidPassword = "密码需为 8~120 位字符，且不能只包含空格。",

    teacherDashboard = "教师工作台",
    studentDashboard = "学生工作台",
    welcome = "欢迎，{0}",
    myClasses = "我的班级",
    noClassrooms = "还没有创建任何班级。",
    noJoinedClassrooms = "你还没有加入任何班级。",
    defaultTeacher = "老师",
    defaultStudent = "同学",
    code = "班级码：{0}",

    classroomCode = "班级码：{0}",
    classroomIdLine = "班级 ID：{0}",
    memberCount = "成员数：{0}",
    attendanceControl = "考勤控制",
    startNewSession = "发起签到",
    stopSession = "结束签到",
    sessionLive = "签到进行中：{0} - {1}",
    noActiveSession = "当前没有进行中的签到，学生暂时无法签到。",
    stopSessionFailed = "结束签到失败，请重试。",
    previousSessions = "历史考勤",
    sessionHint = "点击某次考勤可查看或修改学生出勤",
    noSessions = "该班级还没有考勤记录。",
    dateLine = "日期：{0}",
    timeLine = "时间：{0} - {1}",
    sessionMeta = "考勤 ID：{0} | 状态：{1}",
    attendanceCheck = "考勤签到",
    checkInNow = "立即签到",
    checkInSending = "正在提交签到…",
    checkInFailed = "签到失败，请重试。",
    checkInNoSession = "本班当前没有进行中的签到，请等老师发起后再试。",
    checkInHint = "老师发起签到后，点击“立即签到”即可完成考勤。",
    recordedHeader = "✓ 已记录考勤",
    statusHeader = "签到状态",
    myHistory = "我的考勤历史",
    noHistory = "该班级暂无你的考勤记录。",
    statusSuccess = "签到成功。",

    leaveClassroom = "退出班级",
    leaveClassroomTitle = "退出班级？",
    leaveClassroomMessage = "确定要退出「{0}」吗？退出后将无法在该班签到或查看个人考勤历史；你可以用班级码重新加入，历史考勤记录会保留。",
    leaveClassroomConfirm = "确认退出",
    leaveClassroomFailed = "退出班级失败，请重试。",
    leaveClassroomNotFound = "班级不存在，或你已不在该班。",
    deleteClassroom = "删除班级",
    deleteClassroomTitle = "永久删除班级？",
    deleteClassroomMessage = "确定要永久删除「{0}」吗？该班级的全部成员关系、所有签到场次及考勤记录都会被永久删除，班级码立即失效。你的账号和其他班级不受影响，此操作无法撤销。",
    deleteClassroomConfirm = "永久删除",
    deleteClassroomFailed = "删除班级失败，请重试。",
    classroomNotFound = "班级不存在，可能已被删除。",

    createClassroomTitle = "创建班级",
    createdSuccess = "班级创建成功！",
    nameLine = "名称：{0}",
    shareCode = "把这个班级码发给学生，他们就能加入。",
    goDashboard = "返回工作台",
    createIntro = "输入新班级的名称，系统会自动生成一个供学生加入的班级码。",
    classroomName = "班级名称",
    generateClassroom = "生成班级和班级码",
    createFailed = "创建班级失败。",
    joinClassroomTitle = "加入班级",
    joinIntro = "输入老师提供的 6 位班级码。",
    classroomCodeLabel = "班级码",
    invalidCode = "班级码无效或网络异常。",
    verifyCode = "验证班级码",
    classroomFound = "已找到班级！",
    confirmJoin = "确认加入班级",
    joinFailed = "加入班级失败。",

    startSessionTitle = "发起签到：{0}",
    configSession = "配置签到时间",
    dateLabel = "日期",
    startTimeLabel = "开始时间",
    endTimeLabel = "结束时间",
    timeValidation = "校验失败：开始时间必须早于结束时间。",
    startAttendance = "发起签到",
    createSessionFailed = "发起签到失败",

    attendanceTitle = "考勤记录：{0}",
    sessionIdLine = "考勤 ID：{0}",
    loadRecordsFailed = "加载考勤记录失败",
    statusLine = "状态：{0}",

    roleTeacher = "教师",
    roleStudent = "学生",
    statusPresent = "出勤",
    statusAbsent = "缺勤",
    statusScheduled = "未开始",
    statusActive = "进行中",
    statusEnded = "已结束",
    statusInactive = "未开启",

    notLoggedIn = "未登录",
    accountMissing = "账号不存在，请先注册。",
    invalidCredentials = "邮箱或密码错误。",
    emailExists = "该邮箱已被注册。",
    serverError = "服务器错误（{0}），请重试。",
    cannotConnect = "无法连接服务器，请确认后端已启动。详情：{0}",
    unexpectedError = "发生未知错误。",
    sessionExpired = "登录已失效，请重新登录。",
    permissionDenied = "你没有权限执行该操作。"
)

private val EnglishStrings = AppStrings(
    appTitle = "Classroom Attendance",
    teacherMode = "Teacher Mode",
    studentMode = "Student Mode",
    settings = "Settings",
    language = "Language / 语言",
    languageHint = "Choose the display language",
    back = "Back",
    cancel = "Cancel",
    retry = "Retry",
    refresh = "Refresh",
    loading = "Loading...",
    submitting = "Submitting...",
    logout = "Logout",

    teacherLogin = "Teacher Login",
    studentLogin = "Student Login",
    appSubtitle = "Classroom Attendance",
    email = "Email",
    password = "Password",
    emptyCredentials = "Email and Password cannot be empty",
    roleMismatch = "This account is registered as {0}, not {1}.",
    loginFailed = "Login failed. Check server/credentials.",
    login = "Login",
    noAccount = "Don't have an account? Register / Create Account",
    createNewAccount = "Create New Account",
    registerAccount = "Register Account",
    registerAs = "Register as {0}",
    registerFailed = "Registration failed. Account might already exist.",
    registerInvalid = "Registration details are invalid. Check the email format and password (8-120 characters).",
    invalidEmail = "Enter a valid email address, for example name@example.com.",
    invalidPassword = "Password must be 8-120 characters and cannot be only spaces.",

    teacherDashboard = "Teacher Dashboard",
    studentDashboard = "Student Dashboard",
    welcome = "Welcome, {0}",
    myClasses = "My Classes",
    noClassrooms = "No classrooms created yet.",
    noJoinedClassrooms = "You haven't joined any classrooms yet.",
    defaultTeacher = "Teacher",
    defaultStudent = "Student",
    code = "Code: {0}",

    classroomCode = "Classroom Code: {0}",
    classroomIdLine = "Classroom ID: {0}",
    memberCount = "Members: {0}",
    attendanceControl = "Attendance Control",
    startNewSession = "START ATTENDANCE",
    stopSession = "END ATTENDANCE",
    sessionLive = "Attendance open: {0} - {1}",
    noActiveSession = "No attendance session is open, so students cannot check in yet.",
    stopSessionFailed = "Failed to end the attendance session. Please retry.",
    previousSessions = "Previous Attendance Sessions",
    sessionHint = "Click on a session to view/edit student attendance records",
    noSessions = "No attendance sessions created yet for this class.",
    dateLine = "Date: {0}",
    timeLine = "Time: {0} - {1}",
    sessionMeta = "Session ID: {0} | Status: {1}",
    attendanceCheck = "Attendance Check",
    checkInNow = "CHECK IN NOW",
    checkInSending = "Submitting check-in...",
    checkInFailed = "Check-in failed. Please retry.",
    checkInNoSession = "No attendance session is currently open in this class. Please wait for your teacher to start one.",
    checkInHint = "After the teacher starts attendance, tap CHECK IN NOW.",
    recordedHeader = "✓ ATTENDANCE RECORDED",
    statusHeader = "Check-in status",
    myHistory = "My Attendance History",
    noHistory = "No attendance history found for you in this class.",
    statusSuccess = "Attendance marked successfully.",

    leaveClassroom = "LEAVE CLASS",
    leaveClassroomTitle = "Leave this class?",
    leaveClassroomMessage = "Leave \"{0}\"? You will no longer be able to check in or view your attendance history in this class. You can rejoin later with the class code, and your attendance history will be kept.",
    leaveClassroomConfirm = "Leave Class",
    leaveClassroomFailed = "Failed to leave the class. Please retry.",
    leaveClassroomNotFound = "This class does not exist, or you are no longer a member.",
    deleteClassroom = "DELETE CLASS",
    deleteClassroomTitle = "Permanently delete this class?",
    deleteClassroomMessage = "Permanently delete \"{0}\"? All memberships, attendance sessions and attendance records of this class will be deleted forever, and the class code will stop working. Your account and other classes are not affected. This cannot be undone.",
    deleteClassroomConfirm = "Delete Permanently",
    deleteClassroomFailed = "Failed to delete the class. Please retry.",
    classroomNotFound = "This class does not exist. It may have been deleted.",

    createClassroomTitle = "Create Classroom",
    createdSuccess = "Classroom Created Successfully!",
    nameLine = "Name: {0}",
    shareCode = "Share this code with your students so they can join.",
    goDashboard = "Go to Dashboard",
    createIntro = "Enter the name of the new classroom. The system will automatically generate a unique entry code for students.",
    classroomName = "Classroom Name",
    generateClassroom = "Generate Classroom & Code",
    createFailed = "Failed to create classroom.",
    joinClassroomTitle = "Join Classroom",
    joinIntro = "Enter the 6-digit classroom code provided by your teacher.",
    classroomCodeLabel = "Classroom Code",
    invalidCode = "Invalid classroom code or connection error.",
    verifyCode = "Verify Code",
    classroomFound = "Classroom Found!",
    confirmJoin = "Confirm & Join Classroom",
    joinFailed = "Failed to join classroom.",

    startSessionTitle = "Start Attendance: {0}",
    configSession = "Configure Attendance Window",
    dateLabel = "Date",
    startTimeLabel = "Start Time",
    endTimeLabel = "End Time",
    timeValidation = "Validation error: Start time must be before end time.",
    startAttendance = "Start Attendance",
    createSessionFailed = "Failed to start attendance",

    attendanceTitle = "Attendance: {0}",
    sessionIdLine = "Session ID: {0}",
    loadRecordsFailed = "Failed to load records",
    statusLine = "Status: {0}",

    roleTeacher = "Teacher",
    roleStudent = "Student",
    statusPresent = "PRESENT",
    statusAbsent = "ABSENT",
    statusScheduled = "SCHEDULED",
    statusActive = "ACTIVE",
    statusEnded = "ENDED",
    statusInactive = "INACTIVE",

    notLoggedIn = "Not logged in",
    accountMissing = "Account does not exist. Create an account first.",
    invalidCredentials = "Invalid email or password.",
    emailExists = "An account with this email already exists.",
    serverError = "Server error ({0}). Please try again.",
    cannotConnect = "Cannot connect to server. Make sure the backend is running. Details: {0}",
    unexpectedError = "An unexpected error occurred.",
    sessionExpired = "Your login has expired. Please log in again.",
    permissionDenied = "You do not have permission to perform this action."
)

/** 角色名本地化 */
fun AppStrings.roleName(role: String): String =
    if (role == "TEACHER") roleTeacher else roleStudent

/** 出勤记录状态本地化（服务端返回 PRESENT / ABSENT） */
fun AppStrings.attendanceStatus(status: String?): String = when (status) {
    "PRESENT" -> statusPresent
    "ABSENT" -> statusAbsent
    else -> status ?: statusInactive
}

/** 考勤场次有效状态本地化（服务端返回 SCHEDULED / ACTIVE / INACTIVE） */
fun AppStrings.sessionStatus(status: String?): String = when (status) {
    "SCHEDULED" -> statusScheduled
    "ACTIVE" -> statusActive
    "INACTIVE" -> statusEnded
    else -> status ?: statusEnded
}
