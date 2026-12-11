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
    val stopAdvertising: String,
    val startNewSession: String,
    val bleActive: String,
    val bleInactive: String,
    val payload: String,
    val previousSessions: String,
    val sessionHint: String,
    val noSessions: String,
    val dateLine: String,
    val timeLine: String,
    val sessionMeta: String,
    val attendanceCheck: String,
    val stopScanning: String,
    val scanForAttendance: String,
    val recordedHeader: String,
    val statusHeader: String,
    val myHistory: String,
    val noHistory: String,
    val statusInitial: String,
    val statusScanning: String,
    val statusBeacon: String,
    val statusSuccess: String,
    val statusFailed: String,
    val debugInfo: String,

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
    val statusActive: String,
    val statusInactive: String,

    // 网络 / 系统提示
    val notLoggedIn: String,
    val accountMissing: String,
    val invalidCredentials: String,
    val emailExists: String,
    val serverError: String,
    val cannotConnect: String,
    val unexpectedError: String,
    val permissionsDenied: String,
    val bluetoothUnsupported: String,
    val bluetoothEnableFailed: String
)

private val ChineseStrings = AppStrings(
    appTitle = "BLE 蓝牙考勤系统",
    teacherMode = "教师模式",
    studentMode = "学生模式",
    settings = "设置",
    language = "语言 / Language",
    languageHint = "选择应用界面语言",
    back = "返回",
    cancel = "取消",
    retry = "重试",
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
    stopAdvertising = "停止广播信标",
    startNewSession = "开始新的考勤",
    bleActive = "蓝牙状态：正在广播",
    bleInactive = "蓝牙状态：未开启",
    payload = "广播内容：{0}",
    previousSessions = "历史考勤",
    sessionHint = "点击某次考勤可查看或修改学生出勤",
    noSessions = "该班级还没有考勤记录。",
    dateLine = "日期：{0}",
    timeLine = "时间：{0} - {1}",
    sessionMeta = "考勤 ID：{0} | 状态：{1}",
    attendanceCheck = "考勤签到",
    stopScanning = "停止扫描",
    scanForAttendance = "扫描签到",
    recordedHeader = "✓ 已记录考勤",
    statusHeader = "✕ 状态",
    myHistory = "我的考勤历史",
    noHistory = "该班级暂无你的考勤记录。",
    statusInitial = "点击按钮扫描本次班级考勤。",
    statusScanning = "正在搜索老师的设备…",
    statusBeacon = "已检测到老师设备，正在核验…",
    statusSuccess = "签到成功。",
    statusFailed = "服务器记录考勤失败。",
    debugInfo = "调试信息：{0}",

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

    startSessionTitle = "开始考勤：{0}",
    configSession = "配置考勤",
    dateLabel = "日期",
    startTimeLabel = "开始时间",
    endTimeLabel = "结束时间",
    timeValidation = "校验失败：开始时间必须早于结束时间。",
    startAttendance = "开始考勤",
    createSessionFailed = "创建考勤失败",

    attendanceTitle = "考勤记录：{0}",
    sessionIdLine = "考勤 ID：{0}",
    loadRecordsFailed = "加载考勤记录失败",
    statusLine = "状态：{0}",

    roleTeacher = "教师",
    roleStudent = "学生",
    statusPresent = "出勤",
    statusAbsent = "缺勤",
    statusActive = "进行中",
    statusInactive = "未开启",

    notLoggedIn = "未登录",
    accountMissing = "账号不存在，请先注册。",
    invalidCredentials = "邮箱或密码错误。",
    emailExists = "该邮箱已被注册。",
    serverError = "服务器错误（{0}），请重试。",
    cannotConnect = "无法连接服务器，请确认后端已启动。详情：{0}",
    unexpectedError = "发生未知错误。",
    permissionsDenied = "权限被拒绝，蓝牙功能可能无法使用。",
    bluetoothUnsupported = "此设备不支持蓝牙",
    bluetoothEnableFailed = "无法请求开启蓝牙"
)

private val EnglishStrings = AppStrings(
    appTitle = "BLE Attendance System",
    teacherMode = "Teacher Mode",
    studentMode = "Student Mode",
    settings = "Settings",
    language = "Language / 语言",
    languageHint = "Choose the display language",
    back = "Back",
    cancel = "Cancel",
    retry = "Retry",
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
    stopAdvertising = "STOP ADVERTISING BEACON",
    startNewSession = "START NEW ATTENDANCE SESSION",
    bleActive = "Session BLE Status: BROADCASTING ACTIVE",
    bleInactive = "Session BLE Status: INACTIVE",
    payload = "Payload: {0}",
    previousSessions = "Previous Attendance Sessions",
    sessionHint = "Click on a session to view/edit student attendance records",
    noSessions = "No attendance sessions created yet for this class.",
    dateLine = "Date: {0}",
    timeLine = "Time: {0} - {1}",
    sessionMeta = "Session ID: {0} | Status: {1}",
    attendanceCheck = "Attendance Check",
    stopScanning = "STOP SCANNING",
    scanForAttendance = "SCAN FOR ATTENDANCE",
    recordedHeader = "✓ ATTENDANCE RECORDED",
    statusHeader = "✕ STATUS",
    myHistory = "My Attendance History",
    noHistory = "No attendance history found for you in this class.",
    statusInitial = "Click the button to scan for the classroom session.",
    statusScanning = "Searching for teacher's device...",
    statusBeacon = "Teacher beacon detected. Verifying attendance...",
    statusSuccess = "Attendance marked successfully.",
    statusFailed = "Failed to mark attendance on the server.",
    debugInfo = "Debug Info: {0}",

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

    startSessionTitle = "Start Session: {0}",
    configSession = "Configure Attendance Session",
    dateLabel = "Date",
    startTimeLabel = "Start Time",
    endTimeLabel = "End Time",
    timeValidation = "Validation error: Start time must be before end time.",
    startAttendance = "Start Attendance",
    createSessionFailed = "Failed to create session",

    attendanceTitle = "Attendance: {0}",
    sessionIdLine = "Session ID: {0}",
    loadRecordsFailed = "Failed to load records",
    statusLine = "Status: {0}",

    roleTeacher = "Teacher",
    roleStudent = "Student",
    statusPresent = "PRESENT",
    statusAbsent = "ABSENT",
    statusActive = "ACTIVE",
    statusInactive = "INACTIVE",

    notLoggedIn = "Not logged in",
    accountMissing = "Account does not exist. Create an account first.",
    invalidCredentials = "Invalid email or password.",
    emailExists = "An account with this email already exists.",
    serverError = "Server error ({0}). Please try again.",
    cannotConnect = "Cannot connect to server. Make sure the backend is running. Details: {0}",
    unexpectedError = "An unexpected error occurred.",
    permissionsDenied = "Permissions denied. BLE functionality may not work.",
    bluetoothUnsupported = "Bluetooth not supported on this device",
    bluetoothEnableFailed = "Could not request Bluetooth enable"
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

/** 考勤会话状态本地化（服务端返回 ACTIVE / INACTIVE） */
fun AppStrings.sessionStatus(status: String?): String = when (status) {
    "ACTIVE" -> statusActive
    "INACTIVE", null -> statusInactive
    else -> status
}
