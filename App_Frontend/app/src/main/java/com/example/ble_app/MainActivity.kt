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
    data class ClassroomDetails(val classroom: Classroom) : Screen()
    data class AttendanceSessionConfig(val classroom: Classroom) : Screen()
    data class AttendanceRecords(val sessionId: Int, val classroom: Classroom) : Screen()
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        LanguageManager.init(applicationContext)

        setContent {
            val language by LanguageManager.language.collectAsState()
            CompositionLocalProvider(LocalStrings provides stringsFor(language)) {
                BLE_APPTheme {
                    var currentScreen by remember { mutableStateOf<Screen>(Screen.RoleSelection) }
                    var settingsReturnScreen by remember { mutableStateOf<Screen>(Screen.RoleSelection) }
                    val user by Repository.currentUser.collectAsState()

                    fun openSettings() {
                        settingsReturnScreen = currentScreen
                        currentScreen = Screen.Settings
                    }

                    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                        Box(modifier = Modifier.padding(innerPadding)) {
                            when (val screen = currentScreen) {
                                is Screen.RoleSelection -> HomeScreen(
                                    onTeacherModeClick = { currentScreen = Screen.TeacherLogin },
                                    onStudentModeClick = { currentScreen = Screen.StudentLogin },
                                    onSettingsClick = { openSettings() }
                                )
                                is Screen.StudentLogin -> LoginScreen(
                                    role = "STUDENT",
                                    onLoginSuccess = { currentScreen = Screen.StudentDashboard },
                                    onNavigateToRegister = { currentScreen = Screen.StudentRegister },
                                    onBack = { currentScreen = Screen.RoleSelection }
                                )
                                is Screen.TeacherLogin -> LoginScreen(
                                    role = "TEACHER",
                                    onLoginSuccess = { currentScreen = Screen.TeacherDashboard },
                                    onNavigateToRegister = { currentScreen = Screen.TeacherRegister },
                                    onBack = { currentScreen = Screen.RoleSelection }
                                )
                                is Screen.StudentRegister -> RegisterScreen(
                                    role = "STUDENT",
                                    onRegisterSuccess = { currentScreen = Screen.StudentLogin },
                                    onBack = { currentScreen = Screen.StudentLogin }
                                )
                                is Screen.TeacherRegister -> RegisterScreen(
                                    role = "TEACHER",
                                    onRegisterSuccess = { currentScreen = Screen.TeacherLogin },
                                    onBack = { currentScreen = Screen.TeacherLogin }
                                )
                                is Screen.TeacherDashboard -> TeacherDashboard(
                                    onClassroomClick = { currentScreen = Screen.ClassroomDetails(it) },
                                    onCreateClassroom = { currentScreen = Screen.CreateClassroom },
                                    onSettingsClick = { openSettings() },
                                    onLogout = {
                                        Repository.logout()
                                        currentScreen = Screen.RoleSelection
                                    }
                                )
                                is Screen.StudentDashboard -> StudentDashboard(
                                    onClassroomClick = { currentScreen = Screen.ClassroomDetails(it) },
                                    onJoinClassroom = { currentScreen = Screen.JoinClassroom },
                                    onSettingsClick = { openSettings() },
                                    onLogout = {
                                        Repository.logout()
                                        currentScreen = Screen.RoleSelection
                                    }
                                )
                                is Screen.CreateClassroom -> CreateClassroomScreen(
                                    onClassroomCreated = { currentScreen = Screen.TeacherDashboard },
                                    onBack = { currentScreen = Screen.TeacherDashboard }
                                )
                                is Screen.JoinClassroom -> JoinClassroomScreen(
                                    onJoined = { currentScreen = Screen.StudentDashboard },
                                    onBack = { currentScreen = Screen.StudentDashboard }
                                )
                                is Screen.ClassroomDetails -> ClassroomDetailsScreen(
                                    classroom = screen.classroom,
                                    onStartSessionClick = { currentScreen = Screen.AttendanceSessionConfig(screen.classroom) },
                                    onSessionClick = { sessionId -> currentScreen = Screen.AttendanceRecords(sessionId, screen.classroom) },
                                    onClassroomRemoved = {
                                        currentScreen = if (user?.role == "TEACHER") {
                                            Screen.TeacherDashboard
                                        } else {
                                            Screen.StudentDashboard
                                        }
                                    },
                                    onBack = {
                                        currentScreen = if (user?.role == "TEACHER") {
                                            Screen.TeacherDashboard
                                        } else {
                                            Screen.StudentDashboard
                                        }
                                    }
                                )
                                is Screen.AttendanceSessionConfig -> AttendanceSessionConfigScreen(
                                    classroom = screen.classroom,
                                    onSessionCreated = {
                                        currentScreen = Screen.ClassroomDetails(screen.classroom)
                                    },
                                    onBack = { currentScreen = Screen.ClassroomDetails(screen.classroom) }
                                )
                                is Screen.AttendanceRecords -> AttendanceRecordsScreen(
                                    sessionId = screen.sessionId,
                                    classroom = screen.classroom,
                                    onBack = { currentScreen = Screen.ClassroomDetails(screen.classroom) }
                                )
                                is Screen.Settings -> SettingsScreen(
                                    onBack = { currentScreen = settingsReturnScreen }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
