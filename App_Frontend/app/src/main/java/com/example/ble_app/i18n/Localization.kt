// 文件作用：应用内国际化（中/英）文案系统——语言状态管理、CompositionLocal 注入、字符串模板填充、三组文案接口与中英文实现、状态/角色/类型枚举到文案的映射。
// 关联入口：MainActivity.onCreate 调用 LanguageManager.init，并用 LocalStrings provides stringsFor(language) 注入全部 Compose 页面；Repository 用 LanguageManager.strings() 取非界面文案。
package com.example.ble_app.i18n

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// AppLanguage：支持的语言枚举；tag 用于写入 SharedPreferences。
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

// init：应用启动时从 SharedPreferences 读取已保存语言；未保存或非 en 一律回退中文。
    fun init(context: Context) {
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, null)
        _language.value = if (saved == AppLanguage.ENGLISH.tag) AppLanguage.ENGLISH else AppLanguage.CHINESE
    }

// setLanguage：更新 StateFlow 触发界面重组，同时持久化到 SharedPreferences。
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
// LocalStrings：Compose 静态 CompositionLocal，默认中文；MainActivity 根据当前语言提供对应 AppStrings。
val LocalStrings = staticCompositionLocalOf { stringsFor(AppLanguage.CHINESE) }

// stringsFor：按语言返回中/英文文案单例。
fun stringsFor(language: AppLanguage): AppStrings =
    if (language == AppLanguage.ENGLISH) EnglishStrings else ChineseStrings

/** 用 {0}、{1} 占位符填充参数 */
// String.fill：把文案中的 {0}、{1} 等占位符替换为参数；供带动态值的提示使用。
fun String.fill(vararg args: Any?): String {
    var result = this
    args.forEachIndexed { index, arg -> result = result.replace("{$index}", arg.toString()) }
    return result
}

/**
 * 界面文案表。新增文案时同时补充中文和英文两个实例。
 */
// Localized string group 1 (keeps constructor and copy method signatures below JVM limits)
// StringsGroup1：第一组文案键（首页/登录/注册/班级/签到/成员基础等），拆成多个接口是为了规避 JVM 方法签名数量上限。
interface StringsGroup1 {
    val appTitle: String
    val teacherMode: String
    val studentMode: String
    val settings: String
    val language: String
    val languageHint: String
    val back: String
    val cancel: String
    val retry: String
    val refresh: String
    val loading: String
    val submitting: String
    val logout: String
    val teacherLogin: String
    val studentLogin: String
    val appSubtitle: String
    val email: String
    val password: String
    val emptyCredentials: String
    val roleMismatch: String
    val loginFailed: String
    val login: String
    val noAccount: String
    val createNewAccount: String
    val registerAccount: String
    val registerAs: String
    val registerFailed: String
    val registerInvalid: String
    val invalidEmail: String
    val invalidPassword: String
    val teacherDashboard: String
    val studentDashboard: String
    val welcome: String
    val myClasses: String
    val noClassrooms: String
    val noJoinedClassrooms: String
    val defaultTeacher: String
    val defaultStudent: String
    val code: String
    val classroomCode: String
    val classroomIdLine: String
    val memberCount: String
    val attendanceControl: String
    val startNewSession: String
    val stopSession: String
    val sessionLive: String
    val noActiveSession: String
    val stopSessionFailed: String
    val previousSessions: String
    val sessionHint: String
    val noSessions: String
    val dateLine: String
    val timeLine: String
    val sessionMeta: String
    val attendanceCheck: String
    val checkInNow: String
    val checkInSending: String
    val checkInFailed: String
    val checkInNoSession: String
    val checkInHint: String
    val recordedHeader: String
    val statusHeader: String
    val myHistory: String
    val noHistory: String
    val statusSuccess: String
    val leaveClassroom: String
    val leaveClassroomTitle: String
    val leaveClassroomMessage: String
    val leaveClassroomConfirm: String
    val leaveClassroomFailed: String
    val leaveClassroomNotFound: String
    val deleteClassroom: String
    val deleteClassroomTitle: String
    val deleteClassroomMessage: String
    val deleteClassroomConfirm: String
    val deleteClassroomFailed: String
    val classroomNotFound: String
    val createClassroomTitle: String
    val createdSuccess: String
    val nameLine: String
    val shareCode: String
    val goDashboard: String
    val createIntro: String
    val classroomName: String
    val generateClassroom: String
    val createFailed: String
    val joinClassroomTitle: String
    val joinIntro: String
    val classroomCodeLabel: String
    val invalidCode: String
}

// Localized string group 2 (keeps constructor and copy method signatures below JVM limits)
// StringsGroup2：第二组文案键（场次配置/考勤/错误提示/个人资料/成员管理/统计等）。
interface StringsGroup2 {
    val verifyCode: String
    val classroomFound: String
    val confirmJoin: String
    val joinFailed: String
    val startSessionTitle: String
    val configSession: String
    val dateLabel: String
    val startTimeLabel: String
    val endTimeLabel: String
    val timeValidation: String
    val startAttendance: String
    val createSessionFailed: String
    val attendanceTitle: String
    val sessionIdLine: String
    val loadRecordsFailed: String
    val statusLine: String
    val roleTeacher: String
    val roleStudent: String
    val statusPresent: String
    val statusAbsent: String
    val statusScheduled: String
    val statusActive: String
    val statusEnded: String
    val statusInactive: String
    val notLoggedIn: String
    val accountMissing: String
    val invalidCredentials: String
    val emailExists: String
    val serverError: String
    val cannotConnect: String
    val unexpectedError: String
    val sessionExpired: String
    val permissionDenied: String
    val profile: String
    val avatar: String
    val chooseAvatar: String
    val realName: String
    val studentNoLabel: String
    val major: String
    val adminClass: String
    val changePassword: String
    val oldPassword: String
    val newPassword: String
    val confirmPassword: String
    val passwordMismatch: String
    val passwordChanged: String
    val save: String
    val saved: String
    val classCountLine: String
    val profileLoadFailed: String
    val emptyName: String
    val invalidNewPassword: String
    val members: String
    val searchMembers: String
    val searchHint: String
    val removeMember: String
    val removeMemberTitle: String
    val removeMemberMessage: String
    val memberAttendance: String
    val noMembers: String
    val noResults: String
    val classSettings: String
    val renameClassroom: String
    val newName: String
    val resetClassCode: String
    val resetClassCodeTitle: String
    val resetClassCodeMessage: String
    val joinOpenLabel: String
    val joinOpenOn: String
    val joinOpenOff: String
    val classStats: String
    val personalStats: String
    val dateRange: String
    val fromDate: String
    val toDate: String
    val last7Days: String
    val last30Days: String
    val apply: String
    val present: String
    val late: String
    val leave: String
    val absent: String
    val pending: String
    val attendanceRate: String
    val rateBasis: String
    val ranking: String
    val absenceWarnings: String
    val noWarnings: String
    val trend: String
    val calendar: String
}

// Localized string group 3 (keeps constructor and copy method signatures below JVM limits)
// StringsGroup3：第三组文案键（签到阻断/签到模式/动态二维码/实时看板/Excel 导出/请假/补签/随机点名/校验提示等）。
interface StringsGroup3 {
    val checkInBlockedLeave: String
    val checkInBlockedAdjusted: String
    val notCurrentMember: String
    val reviewedBy: String
    val reviewedAt: String
    val month: String
    val prevMonth: String
    val nextMonth: String
    val noStats: String
    val checkInMode: String
    val modeNormal: String
    val modeCode: String
    val modeQr: String
    val allowEarlyMinutes: String
    val lateThresholdMinutes: String
    val allowMakeup: String
    val sessionCode: String
    val sessionCodeHint: String
    val enterCode: String
    val verifyAndCheckIn: String
    val invalidCodeOrQr: String
    val scanQr: String
    val cameraPermissionDenied: String
    val grantCamera: String
    val qrRefreshHint: String
    val showQr: String
    val liveBoard: String
    val liveCountdown: String
    val checkedInList: String
    val notCheckedInList: String
    val latestCheckIns: String
    val noCheckIns: String
    val endedReport: String
    val statusLate: String
    val statusLeave: String
    val statusPending: String
    val liveLoadFailed: String
    val exportExcel: String
    val exportClass: String
    val exportSession: String
    val saving: String
    val savedFile: String
    val share: String
    val exportFailed: String
    val leaveRequest: String
    val leaveType: String
    val leavePersonal: String
    val leaveSick: String
    val leaveOther: String
    val startTime: String
    val endTime: String
    val reason: String
    val submit: String
    val myLeaves: String
    val noLeaves: String
    val cancelLeave: String
    val leavePending: String
    val leaveApproved: String
    val leaveRejected: String
    val approve: String
    val reject: String
    val reviewComment: String
    val reviewLeave: String
    val leaveApproval: String
    val appeal: String
    val submitAppeal: String
    val myAppeals: String
    val noAppeals: String
    val appealReason: String
    val appealCenter: String
    val originalStatus: String
    val correctedStatus: String
    val process: String
    val noPendingAppeals: String
    val selectRecord: String
    val appealHistory: String
    val randomRollCall: String
    val startRoll: String
    val stopRoll: String
    val rollAgain: String
    val emptyClassNoRollCall: String
    val rolling: String
    val fillAllFields: String
    val invalidTimeRange: String
    val actionFailed: String
    val done: String
    val oldPasswordIncorrect: String
}

// AppStrings：通过 Kotlin 接口委托把三组文案合并成一个统一对象，页面里用 strings.xxx 即可访问全部文案。
class AppStrings(
    group1: StringsGroup1,
    group2: StringsGroup2,
    group3: StringsGroup3
) : StringsGroup1 by group1, StringsGroup2 by group2, StringsGroup3 by group3

// StringsGroup1Impl：第一组文案的 data class 实现（仅声明字段，具体值由下方中文/英文实例传入）。
data class StringsGroup1Impl(
    override val appTitle: String,
    override val teacherMode: String,
    override val studentMode: String,
    override val settings: String,
    override val language: String,
    override val languageHint: String,
    override val back: String,
    override val cancel: String,
    override val retry: String,
    override val refresh: String,
    override val loading: String,
    override val submitting: String,
    override val logout: String,
    override val teacherLogin: String,
    override val studentLogin: String,
    override val appSubtitle: String,
    override val email: String,
    override val password: String,
    override val emptyCredentials: String,
    override val roleMismatch: String,
    override val loginFailed: String,
    override val login: String,
    override val noAccount: String,
    override val createNewAccount: String,
    override val registerAccount: String,
    override val registerAs: String,
    override val registerFailed: String,
    override val registerInvalid: String,
    override val invalidEmail: String,
    override val invalidPassword: String,
    override val teacherDashboard: String,
    override val studentDashboard: String,
    override val welcome: String,
    override val myClasses: String,
    override val noClassrooms: String,
    override val noJoinedClassrooms: String,
    override val defaultTeacher: String,
    override val defaultStudent: String,
    override val code: String,
    override val classroomCode: String,
    override val classroomIdLine: String,
    override val memberCount: String,
    override val attendanceControl: String,
    override val startNewSession: String,
    override val stopSession: String,
    override val sessionLive: String,
    override val noActiveSession: String,
    override val stopSessionFailed: String,
    override val previousSessions: String,
    override val sessionHint: String,
    override val noSessions: String,
    override val dateLine: String,
    override val timeLine: String,
    override val sessionMeta: String,
    override val attendanceCheck: String,
    override val checkInNow: String,
    override val checkInSending: String,
    override val checkInFailed: String,
    override val checkInNoSession: String,
    override val checkInHint: String,
    override val recordedHeader: String,
    override val statusHeader: String,
    override val myHistory: String,
    override val noHistory: String,
    override val statusSuccess: String,
    override val leaveClassroom: String,
    override val leaveClassroomTitle: String,
    override val leaveClassroomMessage: String,
    override val leaveClassroomConfirm: String,
    override val leaveClassroomFailed: String,
    override val leaveClassroomNotFound: String,
    override val deleteClassroom: String,
    override val deleteClassroomTitle: String,
    override val deleteClassroomMessage: String,
    override val deleteClassroomConfirm: String,
    override val deleteClassroomFailed: String,
    override val classroomNotFound: String,
    override val createClassroomTitle: String,
    override val createdSuccess: String,
    override val nameLine: String,
    override val shareCode: String,
    override val goDashboard: String,
    override val createIntro: String,
    override val classroomName: String,
    override val generateClassroom: String,
    override val createFailed: String,
    override val joinClassroomTitle: String,
    override val joinIntro: String,
    override val classroomCodeLabel: String,
    override val invalidCode: String,
) : StringsGroup1

// StringsGroup2Impl：第二组文案的 data class 实现。
data class StringsGroup2Impl(
    override val verifyCode: String,
    override val classroomFound: String,
    override val confirmJoin: String,
    override val joinFailed: String,
    override val startSessionTitle: String,
    override val configSession: String,
    override val dateLabel: String,
    override val startTimeLabel: String,
    override val endTimeLabel: String,
    override val timeValidation: String,
    override val startAttendance: String,
    override val createSessionFailed: String,
    override val attendanceTitle: String,
    override val sessionIdLine: String,
    override val loadRecordsFailed: String,
    override val statusLine: String,
    override val roleTeacher: String,
    override val roleStudent: String,
    override val statusPresent: String,
    override val statusAbsent: String,
    override val statusScheduled: String,
    override val statusActive: String,
    override val statusEnded: String,
    override val statusInactive: String,
    override val notLoggedIn: String,
    override val accountMissing: String,
    override val invalidCredentials: String,
    override val emailExists: String,
    override val serverError: String,
    override val cannotConnect: String,
    override val unexpectedError: String,
    override val sessionExpired: String,
    override val permissionDenied: String,
    override val profile: String,
    override val avatar: String,
    override val chooseAvatar: String,
    override val realName: String,
    override val studentNoLabel: String,
    override val major: String,
    override val adminClass: String,
    override val changePassword: String,
    override val oldPassword: String,
    override val newPassword: String,
    override val confirmPassword: String,
    override val passwordMismatch: String,
    override val passwordChanged: String,
    override val save: String,
    override val saved: String,
    override val classCountLine: String,
    override val profileLoadFailed: String,
    override val emptyName: String,
    override val invalidNewPassword: String,
    override val members: String,
    override val searchMembers: String,
    override val searchHint: String,
    override val removeMember: String,
    override val removeMemberTitle: String,
    override val removeMemberMessage: String,
    override val memberAttendance: String,
    override val noMembers: String,
    override val noResults: String,
    override val classSettings: String,
    override val renameClassroom: String,
    override val newName: String,
    override val resetClassCode: String,
    override val resetClassCodeTitle: String,
    override val resetClassCodeMessage: String,
    override val joinOpenLabel: String,
    override val joinOpenOn: String,
    override val joinOpenOff: String,
    override val classStats: String,
    override val personalStats: String,
    override val dateRange: String,
    override val fromDate: String,
    override val toDate: String,
    override val last7Days: String,
    override val last30Days: String,
    override val apply: String,
    override val present: String,
    override val late: String,
    override val leave: String,
    override val absent: String,
    override val pending: String,
    override val attendanceRate: String,
    override val rateBasis: String,
    override val ranking: String,
    override val absenceWarnings: String,
    override val noWarnings: String,
    override val trend: String,
    override val calendar: String,
) : StringsGroup2

// StringsGroup3Impl：第三组文案的 data class 实现。
data class StringsGroup3Impl(
    override val checkInBlockedLeave: String,
    override val checkInBlockedAdjusted: String,
    override val notCurrentMember: String,
    override val reviewedBy: String,
    override val reviewedAt: String,
    override val month: String,
    override val prevMonth: String,
    override val nextMonth: String,
    override val noStats: String,
    override val checkInMode: String,
    override val modeNormal: String,
    override val modeCode: String,
    override val modeQr: String,
    override val allowEarlyMinutes: String,
    override val lateThresholdMinutes: String,
    override val allowMakeup: String,
    override val sessionCode: String,
    override val sessionCodeHint: String,
    override val enterCode: String,
    override val verifyAndCheckIn: String,
    override val invalidCodeOrQr: String,
    override val scanQr: String,
    override val cameraPermissionDenied: String,
    override val grantCamera: String,
    override val qrRefreshHint: String,
    override val showQr: String,
    override val liveBoard: String,
    override val liveCountdown: String,
    override val checkedInList: String,
    override val notCheckedInList: String,
    override val latestCheckIns: String,
    override val noCheckIns: String,
    override val endedReport: String,
    override val statusLate: String,
    override val statusLeave: String,
    override val statusPending: String,
    override val liveLoadFailed: String,
    override val exportExcel: String,
    override val exportClass: String,
    override val exportSession: String,
    override val saving: String,
    override val savedFile: String,
    override val share: String,
    override val exportFailed: String,
    override val leaveRequest: String,
    override val leaveType: String,
    override val leavePersonal: String,
    override val leaveSick: String,
    override val leaveOther: String,
    override val startTime: String,
    override val endTime: String,
    override val reason: String,
    override val submit: String,
    override val myLeaves: String,
    override val noLeaves: String,
    override val cancelLeave: String,
    override val leavePending: String,
    override val leaveApproved: String,
    override val leaveRejected: String,
    override val approve: String,
    override val reject: String,
    override val reviewComment: String,
    override val reviewLeave: String,
    override val leaveApproval: String,
    override val appeal: String,
    override val submitAppeal: String,
    override val myAppeals: String,
    override val noAppeals: String,
    override val appealReason: String,
    override val appealCenter: String,
    override val originalStatus: String,
    override val correctedStatus: String,
    override val process: String,
    override val noPendingAppeals: String,
    override val selectRecord: String,
    override val appealHistory: String,
    override val randomRollCall: String,
    override val startRoll: String,
    override val stopRoll: String,
    override val rollAgain: String,
    override val emptyClassNoRollCall: String,
    override val rolling: String,
    override val fillAllFields: String,
    override val invalidTimeRange: String,
    override val actionFailed: String,
    override val done: String,
    override val oldPasswordIncorrect: String,
) : StringsGroup3

// ChineseGroup1：第一组文案的中文取值；含 {0} 等占位符的文案由调用处 fill 填充。
private val ChineseGroup1 = StringsGroup1Impl(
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
)

// ChineseGroup2：第二组文案的中文取值。
private val ChineseGroup2 = StringsGroup2Impl(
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
    permissionDenied = "你没有权限执行该操作。",
    profile = "个人中心",
    avatar = "头像",
    chooseAvatar = "选择内置头像",
    realName = "真实姓名",
    studentNoLabel = "学号 / 工号",
    major = "专业",
    adminClass = "行政班级",
    changePassword = "修改密码",
    oldPassword = "旧密码",
    newPassword = "新密码（8~120 位）",
    confirmPassword = "确认新密码",
    passwordMismatch = "两次输入的新密码不一致。",
    passwordChanged = "密码修改成功。",
    save = "保存",
    saved = "已保存。",
    classCountLine = "班级数：{0}",
    profileLoadFailed = "加载个人资料失败。",
    emptyName = "真实姓名不能为空。",
    invalidNewPassword = "新密码需为 8~120 位且不能全为空格。",
    members = "班级成员",
    searchMembers = "搜索姓名 / 学号",
    searchHint = "输入姓名或学号搜索",
    removeMember = "移除成员",
    removeMemberTitle = "移除成员？",
    removeMemberMessage = "确定将「{0}」移出本班吗？历史考勤记录会保留，学生可用班级码重新加入。",
    memberAttendance = "个人考勤详情",
    noMembers = "班级暂无成员。",
    noResults = "没有匹配的结果。",
    classSettings = "班级设置",
    renameClassroom = "修改班名",
    newName = "新班级名称",
    resetClassCode = "重置班级码",
    resetClassCodeTitle = "重置班级码？",
    resetClassCodeMessage = "重置后旧班级码立即失效，学生需使用新班级码加入。",
    joinOpenLabel = "允许自由入班",
    joinOpenOn = "已开启：学生可凭班级码自由加入",
    joinOpenOff = "已关闭：新学生无法凭班级码加入",
    classStats = "班级统计",
    personalStats = "个人统计",
    dateRange = "日期范围",
    fromDate = "开始日期（YYYY-MM-DD）",
    toDate = "结束日期（YYYY-MM-DD）",
    last7Days = "近 7 天",
    last30Days = "近 30 天",
    apply = "查询",
    present = "出勤",
    late = "迟到",
    leave = "请假",
    absent = "缺勤",
    pending = "待签到",
    attendanceRate = "到课率",
    rateBasis = "口径说明：{0}",
    ranking = "个人出勤率排行",
    absenceWarnings = "连续缺勤预警",
    noWarnings = "暂无连续缺勤预警。",
    trend = "出勤趋势",
    calendar = "考勤月历",
)

// ChineseGroup3：第三组文案的中文取值。
private val ChineseGroup3 = StringsGroup3Impl(
    checkInBlockedLeave = "已批准请假，签到不会覆盖请假状态，请联系教师",
    checkInBlockedAdjusted = "教师已手工更正该记录，本次签到不会改变状态",
    notCurrentMember = "已退班（历史记录保留）",
    reviewedBy = "审批人",
    reviewedAt = "审批时间",
    month = "月份",
    prevMonth = "上一月",
    nextMonth = "下一月",
    noStats = "暂无统计数据。",
    checkInMode = "签到方式",
    modeNormal = "普通一键签到",
    modeCode = "数字口令",
    modeQr = "动态二维码",
    allowEarlyMinutes = "允许提前（分钟）",
    lateThresholdMinutes = "迟到阈值（分钟，0 表示不判迟到）",
    allowMakeup = "允许补签申诉",
    sessionCode = "本场数字口令：{0}",
    sessionCodeHint = "请向老师获取口令并在下方输入",
    enterCode = "输入口令",
    verifyAndCheckIn = "核验并签到",
    invalidCodeOrQr = "口令或二维码无效/已过期，请重试。",
    scanQr = "扫描老师屏幕上的二维码",
    cameraPermissionDenied = "相机权限被拒绝，无法扫码。可在系统设置中授权后重试。",
    grantCamera = "授权相机",
    qrRefreshHint = "二维码约每 15 秒自动刷新，过期后请扫描最新二维码。",
    showQr = "显示动态二维码",
    liveBoard = "实时看板",
    liveCountdown = "剩余时间：{0} 秒",
    checkedInList = "已签到",
    notCheckedInList = "未签到",
    latestCheckIns = "最新签到",
    noCheckIns = "还没有人签到。",
    endedReport = "本场签到报告",
    statusLate = "迟到",
    statusLeave = "请假",
    statusPending = "待签到",
    liveLoadFailed = "实时数据加载失败，请重试。",
    exportExcel = "导出 Excel",
    exportClass = "导出班级汇总",
    exportSession = "导出本场记录",
    saving = "保存中…",
    savedFile = "已保存到所选位置。",
    share = "分享",
    exportFailed = "导出失败，请重试。",
    leaveRequest = "请假申请",
    leaveType = "请假类型",
    leavePersonal = "事假",
    leaveSick = "病假",
    leaveOther = "其他",
    startTime = "开始时间（YYYY-MM-DDTHH:MM）",
    endTime = "结束时间（YYYY-MM-DDTHH:MM）",
    reason = "原因",
    submit = "提交",
    myLeaves = "我的请假",
    noLeaves = "暂无请假记录。",
    cancelLeave = "撤销申请",
    leavePending = "待审批",
    leaveApproved = "已同意",
    leaveRejected = "已驳回",
    approve = "同意",
    reject = "驳回",
    reviewComment = "审批意见",
    reviewLeave = "请假审批",
    leaveApproval = "请假审批",
    appeal = "补签申诉",
    submitAppeal = "提交申诉",
    myAppeals = "我的申诉",
    noAppeals = "暂无申诉记录。",
    appealReason = "申诉原因",
    appealCenter = "补签审批中心",
    originalStatus = "原始状态",
    correctedStatus = "更正后状态",
    process = "处理",
    noPendingAppeals = "暂无待处理的申诉。",
    selectRecord = "选择已结束的异常记录",
    appealHistory = "申诉历史",
    randomRollCall = "随机点名",
    startRoll = "开始抽取",
    stopRoll = "停止",
    rollAgain = "再抽一次",
    emptyClassNoRollCall = "班级暂无成员，无法随机点名。",
    rolling = "抽取中…",
    fillAllFields = "请填写完整信息。",
    invalidTimeRange = "开始时间必须早于结束时间。",
    actionFailed = "操作失败，请重试。",
    done = "完成",
    oldPasswordIncorrect = "旧密码不正确。",
)

// ChineseStrings：中文文案总对象（默认语言）。
private val ChineseStrings = AppStrings(ChineseGroup1, ChineseGroup2, ChineseGroup3)

// EnglishGroup1：第一组文案的英文取值。
private val EnglishGroup1 = StringsGroup1Impl(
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
)

// EnglishGroup2：第二组文案的英文取值。
private val EnglishGroup2 = StringsGroup2Impl(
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
    permissionDenied = "You do not have permission to perform this action.",
    profile = "Profile",
    avatar = "Avatar",
    chooseAvatar = "Choose built-in avatar",
    realName = "Real Name",
    studentNoLabel = "Student/Staff No.",
    major = "Major",
    adminClass = "Admin Class",
    changePassword = "Change Password",
    oldPassword = "Old Password",
    newPassword = "New Password (8-120 chars)",
    confirmPassword = "Confirm New Password",
    passwordMismatch = "The two new passwords do not match.",
    passwordChanged = "Password changed successfully.",
    save = "Save",
    saved = "Saved.",
    classCountLine = "Classes: {0}",
    profileLoadFailed = "Failed to load profile.",
    emptyName = "Real name cannot be empty.",
    invalidNewPassword = "New password must be 8-120 characters and not only spaces.",
    members = "Class Members",
    searchMembers = "Search name / student no.",
    searchHint = "Enter name or student number",
    removeMember = "Remove Member",
    removeMemberTitle = "Remove member?",
    removeMemberMessage = "Remove \"{0}\" from this class? Attendance history will be kept and the student can rejoin with the class code.",
    memberAttendance = "Member Attendance",
    noMembers = "No members in this class yet.",
    noResults = "No matching results.",
    classSettings = "Class Settings",
    renameClassroom = "Rename Class",
    newName = "New class name",
    resetClassCode = "Reset Class Code",
    resetClassCodeTitle = "Reset class code?",
    resetClassCodeMessage = "The old class code will stop working immediately. Students must use the new code to join.",
    joinOpenLabel = "Allow free join",
    joinOpenOn = "Open: students can join with the class code",
    joinOpenOff = "Closed: new students cannot join with the class code",
    classStats = "Class Statistics",
    personalStats = "My Statistics",
    dateRange = "Date Range",
    fromDate = "From (YYYY-MM-DD)",
    toDate = "To (YYYY-MM-DD)",
    last7Days = "Last 7 Days",
    last30Days = "Last 30 Days",
    apply = "Apply",
    present = "Present",
    late = "Late",
    leave = "Leave",
    absent = "Absent",
    pending = "Pending",
    attendanceRate = "Attendance Rate",
    rateBasis = "Basis: {0}",
    ranking = "Attendance Rate Ranking",
    absenceWarnings = "Consecutive Absence Alerts",
    noWarnings = "No consecutive absence alerts.",
    trend = "Attendance Trend",
    calendar = "Attendance Calendar",
)

// EnglishGroup3：第三组文案的英文取值。
private val EnglishGroup3 = StringsGroup3Impl(
    checkInBlockedLeave = "Approved leave cannot be overwritten by check-in. Please contact your teacher.",
    checkInBlockedAdjusted = "Attendance has been adjusted by the teacher; this check-in will not change it.",
    notCurrentMember = "Left class (history kept)",
    reviewedBy = "Reviewer",
    reviewedAt = "Reviewed at",
    month = "Month",
    prevMonth = "Prev Month",
    nextMonth = "Next Month",
    noStats = "No statistics yet.",
    checkInMode = "Check-in Mode",
    modeNormal = "Normal One-tap",
    modeCode = "Numeric Code",
    modeQr = "Dynamic QR Code",
    allowEarlyMinutes = "Allow Early (minutes)",
    lateThresholdMinutes = "Late Threshold (minutes, 0 = no late)",
    allowMakeup = "Allow Make-up Appeal",
    sessionCode = "Session Code: {0}",
    sessionCodeHint = "Ask your teacher for the code and enter it below",
    enterCode = "Enter code",
    verifyAndCheckIn = "Verify & Check In",
    invalidCodeOrQr = "Invalid or expired code / QR. Please retry.",
    scanQr = "Scan the QR code on the teacher's screen",
    cameraPermissionDenied = "Camera permission denied. Grant it in system settings and retry.",
    grantCamera = "Grant Camera",
    qrRefreshHint = "The QR code refreshes about every 15 seconds. Scan the latest one after expiry.",
    showQr = "Show Dynamic QR",
    liveBoard = "Live Dashboard",
    liveCountdown = "Time left: {0}s",
    checkedInList = "Checked In",
    notCheckedInList = "Not Checked In",
    latestCheckIns = "Latest Check-ins",
    noCheckIns = "No one has checked in yet.",
    endedReport = "Session Report",
    statusLate = "LATE",
    statusLeave = "LEAVE",
    statusPending = "PENDING",
    liveLoadFailed = "Failed to load live data. Please retry.",
    exportExcel = "Export Excel",
    exportClass = "Export Class Summary",
    exportSession = "Export Session Records",
    saving = "Saving...",
    savedFile = "Saved to the selected location.",
    share = "Share",
    exportFailed = "Export failed. Please retry.",
    leaveRequest = "Leave Request",
    leaveType = "Leave Type",
    leavePersonal = "Personal",
    leaveSick = "Sick",
    leaveOther = "Other",
    startTime = "Start (YYYY-MM-DDTHH:MM)",
    endTime = "End (YYYY-MM-DDTHH:MM)",
    reason = "Reason",
    submit = "Submit",
    myLeaves = "My Leave Requests",
    noLeaves = "No leave requests yet.",
    cancelLeave = "Cancel Request",
    leavePending = "Pending",
    leaveApproved = "Approved",
    leaveRejected = "Rejected",
    approve = "Approve",
    reject = "Reject",
    reviewComment = "Review Comment",
    reviewLeave = "Leave Review",
    leaveApproval = "Leave Approval",
    appeal = "Make-up Appeal",
    submitAppeal = "Submit Appeal",
    myAppeals = "My Appeals",
    noAppeals = "No appeals yet.",
    appealReason = "Appeal Reason",
    appealCenter = "Appeal Approval Center",
    originalStatus = "Original Status",
    correctedStatus = "Corrected Status",
    process = "Process",
    noPendingAppeals = "No pending appeals.",
    selectRecord = "Select an ended abnormal record",
    appealHistory = "Appeal History",
    randomRollCall = "Random Roll Call",
    startRoll = "Start",
    stopRoll = "Stop",
    rollAgain = "Roll Again",
    emptyClassNoRollCall = "No members in this class, cannot roll call.",
    rolling = "Rolling...",
    fillAllFields = "Please fill in all fields.",
    invalidTimeRange = "Start time must be before end time.",
    actionFailed = "Action failed. Please retry.",
    done = "Done",
    oldPasswordIncorrect = "Old password is incorrect.",
)

// EnglishStrings：英文文案总对象。
private val EnglishStrings = AppStrings(EnglishGroup1, EnglishGroup2, EnglishGroup3)



/** 角色名本地化 */
// 以下扩展函数把后端返回的角色/考勤状态/请假状态/签到模式/请假类型/场次状态码转换成当前语言的展示文案；未知值回退为原始字符串或通用文案。
fun AppStrings.roleName(role: String): String =
    if (role == "TEACHER") roleTeacher else roleStudent

/** 出勤记录状态本地化（服务端返回 PRESENT / ABSENT / LATE / LEAVE / PENDING） */
fun AppStrings.attendanceStatus(status: String?): String = when (status) {
    "PRESENT" -> statusPresent
    "ABSENT" -> statusAbsent
    "LATE" -> statusLate
    "LEAVE" -> statusLeave
    "PENDING" -> statusPending
    else -> status ?: statusInactive
}

fun AppStrings.leaveStatus(status: String?): String = when (status) {
    "PENDING" -> leavePending
    "APPROVED" -> leaveApproved
    "REJECTED" -> leaveRejected
    else -> status ?: ""
}

fun AppStrings.checkInModeLabel(mode: String?): String = when (mode) {
    "CODE" -> modeCode
    "QR" -> modeQr
    else -> modeNormal
}

fun AppStrings.leaveTypeLabel(type: String?): String = when (type) {
    "PERSONAL", "事假" -> leavePersonal
    "SICK", "病假" -> leaveSick
    "OTHER", "其他" -> leaveOther
    else -> type ?: leaveOther
}

/** 考勤场次有效状态本地化（服务端返回 SCHEDULED / ACTIVE / INACTIVE） */
fun AppStrings.sessionStatus(status: String?): String = when (status) {
    "SCHEDULED" -> statusScheduled
    "ACTIVE" -> statusActive
    "INACTIVE" -> statusEnded
    else -> status ?: statusEnded
}
