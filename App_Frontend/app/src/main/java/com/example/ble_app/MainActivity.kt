// 文件作用：Android 端唯一 Activity，也是 Compose 单 Activity 架构的根容器。
// 关联入口：AndroidManifest.xml 中声明为 LAUNCHER 启动页；应用启动后先进入 Screen.RoleSelection（角色选择/首页）。
// 导航方式：不依赖 Navigation 组件，而是用 sealed class Screen + mutableStateOf 手动切换页面；登录态由 Repository.currentUser 提供。
// 【答辩定位：Activity】四大组件之一：MainActivity 继承 ComponentActivity，负责承载全部 Compose 界面与页面跳转。
package com.example.ble_app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.Repository
import com.example.ble_app.i18n.LanguageManager
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.stringsFor
import com.example.ble_app.ui.*
import com.example.ble_app.ui.theme.BLE_APPTheme

// 应用内全部页面路由：object 表示无参页面，data class 表示需要携带班级/场次等参数的页面。
// 所有页面切换都在下方 onCreate 的 when(screen) 中完成，返回键逻辑由各页面的 onBack 回调回到上一级。
sealed class Screen {
    object RoleSelection : Screen()
    object StudentLogin : Screen()
    object TeacherLogin : Screen()
    object StudentRegister : Screen()
    object TeacherRegister : Screen()
    object TeacherDashboard : Screen()
    object StudentDashboard : Screen()
    object CreateClassroom : Screen()
    object JoinClassroom : Screen()
    object Settings : Screen()
    object Profile : Screen()
    data class ClassroomDetails(val classroom: Classroom) : Screen()
    data class AttendanceSessionConfig(val classroom: Classroom) : Screen()
    data class AttendanceRecords(val sessionId: Int, val classroom: Classroom) : Screen()
    data class LiveSession(val sessionId: Int, val classroom: Classroom) : Screen()
    data class Members(val classroom: Classroom) : Screen()
    data class TeacherStats(val classroom: Classroom) : Screen()
    data class StudentStats(val classroom: Classroom) : Screen()
    data class Leave(val classroom: Classroom) : Screen()
    data class Appeals(val classroom: Classroom) : Screen()
    data class RandomRollCall(val classroom: Classroom) : Screen()
}

// 【答辩定位：Activity】四大组件之一：MainActivity 是应用入口 Activity，继承 ComponentActivity 并调用 setContent 挂载 Compose UI。
// 生命周期：onCreate 在每次 Activity 实例创建时调用（配置变更或系统重建 Activity 也会再次触发），并非每个进程只调用一次；语言状态、当前页面状态都由 Compose 的 remember/State 管理。
class MainActivity : ComponentActivity() {

// onCreate：初始化沉浸式边到边显示、读取本地语言偏好，然后通过 setContent 构建整个 Compose 页面树。
// 注意：这里没有使用传统 XML 布局 + setContentView，全部界面由 Kotlin Compose 函数绘制。
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
// 初始化语言管理器：从 SharedPreferences 读取上次选择的语言；从未保存过时默认中文，不跟随系统语言。
        LanguageManager.init(applicationContext)

// setContent：创建 Compose 组合树；LanguageManager.language 是 StateFlow，切换语言后整个界面自动重组。
        setContent {
            val language by LanguageManager.language.collectAsState()
// 通过 CompositionLocal 把当前语言对应的字符串表 LocalStrings 注入整棵界面树，各页面用 strings.xxx 取文案。
            CompositionLocalProvider(LocalStrings provides stringsFor(language)) {
                BLE_APPTheme {
// currentScreen：当前显示的页面路由；settingsReturnScreen / profileReturnScreen 记录进入设置/个人资料前的页面，用于返回。
// user：从 Repository.currentUser 收集当前登录用户（未登录为 null），用于判断 TEACHER / STUDENT 角色。
                    var currentScreen by remember { mutableStateOf<Screen>(Screen.RoleSelection) }
                    var settingsReturnScreen by remember { mutableStateOf<Screen>(Screen.RoleSelection) }
                    var profileReturnScreen by remember { mutableStateOf<Screen>(Screen.RoleSelection) }
                    val user by Repository.currentUser.collectAsState()

// openSettings：记录来源页面后跳转设置页，设置页返回时回到来源页面。
                    fun openSettings() {
                        settingsReturnScreen = currentScreen
                        currentScreen = Screen.Settings
                    }

// openProfile：记录来源页面后跳转个人资料页（【答辩定位：个人资料】入口）。
                    fun openProfile() {
                        profileReturnScreen = currentScreen
                        currentScreen = Screen.Profile
                    }

// dashboardScreen：按当前登录角色返回对应首页（教师首页 / 学生首页），用于从子页面返回时回到正确首页。
                    fun dashboardScreen(): Screen =
                        if (user?.role == "TEACHER") Screen.TeacherDashboard else Screen.StudentDashboard

// Scaffold + Box：统一处理系统栏内边距；when 根据当前 Screen 路由渲染对应页面并传入回调。
                    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                        Box(modifier = Modifier.padding(innerPadding)) {
                            when (val screen = currentScreen) {
// 角色选择首页：教师模式 -> 教师登录；学生模式 -> 学生登录；右上角设置 -> openSettings。
                                is Screen.RoleSelection -> HomeScreen(
                                    onTeacherModeClick = { currentScreen = Screen.TeacherLogin },
                                    onStudentModeClick = { currentScreen = Screen.StudentLogin },
                                    onSettingsClick = { openSettings() }
                                )
// 学生登录页：登录成功进入学生首页；可跳转学生注册；返回角色选择。【答辩定位：登录】
                                is Screen.StudentLogin -> LoginScreen(
                                    role = "STUDENT",
                                    onLoginSuccess = { currentScreen = Screen.StudentDashboard },
                                    onNavigateToRegister = { currentScreen = Screen.StudentRegister },
                                    onBack = { currentScreen = Screen.RoleSelection }
                                )
// 教师登录页：登录成功进入教师首页；可跳转教师注册；返回角色选择。【答辩定位：登录】
                                is Screen.TeacherLogin -> LoginScreen(
                                    role = "TEACHER",
                                    onLoginSuccess = { currentScreen = Screen.TeacherDashboard },
                                    onNavigateToRegister = { currentScreen = Screen.TeacherRegister },
                                    onBack = { currentScreen = Screen.RoleSelection }
                                )
// 学生注册页：注册成功回到学生登录页，由用户再登录。【答辩定位：注册】
                                is Screen.StudentRegister -> RegisterScreen(
                                    role = "STUDENT",
                                    onRegisterSuccess = { currentScreen = Screen.StudentLogin },
                                    onBack = { currentScreen = Screen.StudentLogin }
                                )
// 教师注册页：注册成功回到教师登录页。【答辩定位：注册】
                                is Screen.TeacherRegister -> RegisterScreen(
                                    role = "TEACHER",
                                    onRegisterSuccess = { currentScreen = Screen.TeacherLogin },
                                    onBack = { currentScreen = Screen.TeacherLogin }
                                )
// 教师首页：点击班级进入班级详情；新建班级；设置；个人资料；退出登录会调用 Repository.logout 清会话并回到角色选择。
                                is Screen.TeacherDashboard -> TeacherDashboard(
                                    onClassroomClick = { currentScreen = Screen.ClassroomDetails(it) },
                                    onCreateClassroom = { currentScreen = Screen.CreateClassroom },
                                    onSettingsClick = { openSettings() },
                                    onProfileClick = { openProfile() },
                                    onLogout = {
                                        Repository.logout()
                                        currentScreen = Screen.RoleSelection
                                    }
                                )
// 学生首页：点击班级进入班级详情；加入班级（输入邀请码）；设置；个人资料；退出登录清会话并回到角色选择。
                                is Screen.StudentDashboard -> StudentDashboard(
                                    onClassroomClick = { currentScreen = Screen.ClassroomDetails(it) },
                                    onJoinClassroom = { currentScreen = Screen.JoinClassroom },
                                    onSettingsClick = { openSettings() },
                                    onProfileClick = { openProfile() },
                                    onLogout = {
                                        Repository.logout()
                                        currentScreen = Screen.RoleSelection
                                    }
                                )
// 新建班级页：创建成功或返回都回到教师首页。【答辩定位：建班】
                                is Screen.CreateClassroom -> CreateClassroomScreen(
                                    onClassroomCreated = { currentScreen = Screen.TeacherDashboard },
                                    onBack = { currentScreen = Screen.TeacherDashboard }
                                )
// 加入班级页：加入成功或返回都回到学生首页。【答辩定位：入班】
                                is Screen.JoinClassroom -> JoinClassroomScreen(
                                    onJoined = { currentScreen = Screen.StudentDashboard },
                                    onBack = { currentScreen = Screen.StudentDashboard }
                                )
// 班级详情页：按角色提供发起签到、成员、统计、请假、补签、随机点名等入口；
                                is Screen.ClassroomDetails -> ClassroomDetailsScreen(
                                    classroom = screen.classroom,
// 教师点击“发起签到”进入签到配置页；点击历史场次时仅教师可进入实时看板（学生看自己的历史记录）。
                                    onStartSessionClick = { currentScreen = Screen.AttendanceSessionConfig(screen.classroom) },
                                    onSessionClick = { sessionId ->
                                        // 全班考勤明细接口仅任课教师可访问；学生本人记录在班级详情的学生历史中展示
// 角色判断：只有 TEACHER 才跳转实时看板，因为全班考勤明细接口仅教师可访问。
                                        if (user?.role == "TEACHER") {
                                            currentScreen = Screen.LiveSession(sessionId, screen.classroom)
                                        }
                                    },
// 其余入口：成员管理、教师/学生统计、请假、补签申诉、随机点名；班级被移除或返回时回到角色对应首页。
                                    onOpenMembers = { currentScreen = Screen.Members(screen.classroom) },
                                    onOpenTeacherStats = { currentScreen = Screen.TeacherStats(screen.classroom) },
                                    onOpenStudentStats = { currentScreen = Screen.StudentStats(screen.classroom) },
                                    onOpenLeave = { currentScreen = Screen.Leave(screen.classroom) },
                                    onOpenAppeal = { currentScreen = Screen.Appeals(screen.classroom) },
                                    onOpenRollCall = { currentScreen = Screen.RandomRollCall(screen.classroom) },
                                    onClassroomRemoved = { currentScreen = dashboardScreen() },
                                    onBack = { currentScreen = dashboardScreen() }
                                )
// 发起签到配置页：创建场次成功或返回都回到班级详情。【答辩定位：发起签到】
                                is Screen.AttendanceSessionConfig -> AttendanceSessionConfigScreen(
                                    classroom = screen.classroom,
                                    onSessionCreated = { currentScreen = Screen.ClassroomDetails(screen.classroom) },
                                    onBack = { currentScreen = Screen.ClassroomDetails(screen.classroom) }
                                )
// 考勤记录页（保留路由，当前由 LiveSession / 班级详情展示记录）。
                                is Screen.AttendanceRecords -> AttendanceRecordsScreen(
                                    sessionId = screen.sessionId,
                                    classroom = screen.classroom,
                                    onBack = { currentScreen = Screen.ClassroomDetails(screen.classroom) }
                                )
// 实时看板页：教师查看某场签到的二维码、已签到/未签到名单与动态刷新。【答辩定位：实时看板】
                                is Screen.LiveSession -> LiveSessionScreen(
                                    sessionId = screen.sessionId,
                                    classroom = screen.classroom,
                                    onBack = { currentScreen = Screen.ClassroomDetails(screen.classroom) }
                                )
// 班级成员页：查看成员列表、移除成员等。【答辩定位：班级成员】
                                is Screen.Members -> MembersScreen(
                                    classroom = screen.classroom,
                                    onBack = { currentScreen = Screen.ClassroomDetails(screen.classroom) }
                                )
// 教师统计页：isTeacher=true，查看全班考勤统计与导出 Excel。【答辩定位：统计】
                                is Screen.TeacherStats -> StatsScreen(
                                    classroom = screen.classroom,
                                    isTeacher = true,
                                    onBack = { currentScreen = Screen.ClassroomDetails(screen.classroom) }
                                )
// 学生统计页：isTeacher=false，查看本人考勤统计。
                                is Screen.StudentStats -> StatsScreen(
                                    classroom = screen.classroom,
                                    isTeacher = false,
                                    onBack = { currentScreen = Screen.ClassroomDetails(screen.classroom) }
                                )
// 请假页：教师审核请假/学生提交请假，按 user.role 传 isTeacher。【答辩定位：请假】
                                is Screen.Leave -> LeaveScreen(
                                    classroom = screen.classroom,
                                    isTeacher = user?.role == "TEACHER",
                                    onBack = { currentScreen = Screen.ClassroomDetails(screen.classroom) }
                                )
// 补签页：教师审核补签申诉/学生提交补签，按 user.role 传 isTeacher。【答辩定位：补签】
                                is Screen.Appeals -> AppealScreen(
                                    classroom = screen.classroom,
                                    isTeacher = user?.role == "TEACHER",
                                    onBack = { currentScreen = Screen.ClassroomDetails(screen.classroom) }
                                )
// 随机点名页：教师随机抽取学生。【答辩定位：随机点名】
                                is Screen.RandomRollCall -> RandomRollCallScreen(
                                    classroom = screen.classroom,
                                    onBack = { currentScreen = Screen.ClassroomDetails(screen.classroom) }
                                )
// 设置页：返回来源页面；已登录时显示个人资料入口。
                                is Screen.Settings -> SettingsScreen(
                                    onBack = { currentScreen = settingsReturnScreen },
                                    onProfileClick = user?.let { { openProfile() } }
                                )
// 个人资料页：查看/修改昵称等资料并返回来源页面。【答辩定位：个人资料】
                                is Screen.Profile -> ProfileScreen(
                                    onBack = { currentScreen = profileReturnScreen }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
