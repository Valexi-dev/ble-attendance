// 文件作用：教师/学生共用的登录页（通过 role 参数区分 "TEACHER" / "STUDENT"）。
// 关联入口：MainActivity 中 Screen.StudentLogin / Screen.TeacherLogin 渲染；数据来源 Repository.login -> POST api/auth/login。
// 【答辩定位：登录】登录页（教师/学生共用，通过 role 参数区分）。
package com.example.ble_app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.Repository
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.fill
import com.example.ble_app.i18n.roleName
import kotlinx.coroutines.launch

// LoginScreen：输入邮箱、密码，点击登录后调用 Repository.login；
// 成功后校验返回用户角色是否与入口角色一致（不一致会 logout 并提示角色不匹配），一致则预拉班级列表并回调 onLoginSuccess。
// 错误提示显示在输入框下方；loading 时禁用输入框并显示进度圈，防止重复提交。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    role: String,
    onLoginSuccess: () -> Unit,
    onNavigateToRegister: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
// 页面本地状态：邮箱/密码输入值、错误文案、是否正在登录。
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

// 顶部栏：标题按角色显示“教师登录/学生登录”，返回箭头调用 onBack 回到角色选择。
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (role == "TEACHER") strings.teacherLogin else strings.studentLogin) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(strings.appSubtitle, style = MaterialTheme.typography.headlineMedium)
            Spacer(modifier = Modifier.height(32.dp))

// 邮箱输入框与密码输入框（密码用 PasswordVisualTransformation 隐藏明文）；登录中禁用输入。
            TextField(
                value = email,
                onValueChange = { email = it },
                label = { Text(strings.email) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !loading
            )

            Spacer(modifier = Modifier.height(8.dp))

            TextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(strings.password) },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                enabled = !loading
            )

// 错误文案区：非空时以主题错误色显示。
            if (error != null) {
                Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }

            Spacer(modifier = Modifier.height(24.dp))

// 登录中显示进度圈；否则显示登录按钮和“没有账号？去注册”文字按钮。
            if (loading) {
                CircularProgressIndicator()
            } else {
                Button(
// 【答辩定位：登录】登录按钮 onClick：本地判空 -> 调 Repository.login（后端 POST api/auth/login 并写入内存 Cookie）->
// 角色不匹配：提示并 Repository.logout；匹配：Repository.fetchClassrooms 预加载班级后 onLoginSuccess 进入对应首页；异常显示 e.message。
                    onClick = {
                        if (email.isBlank() || password.isBlank()) {
                            error = strings.emptyCredentials
                            return@Button
                        }
                        loading = true
                        error = null
                        scope.launch {
                            try {
                                val user = Repository.login(email, password)
                                if (user.role != role) {
                                    error = strings.roleMismatch.fill(
                                        strings.roleName(user.role),
                                        strings.roleName(role)
                                    )
                                    Repository.logout()
                                } else {
                                    Repository.fetchClassrooms()
                                    onLoginSuccess()
                                }
                            } catch (e: Exception) {
                                error = e.message ?: strings.loginFailed
                            } finally {
                                loading = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(strings.login)
                }

                Spacer(modifier = Modifier.height(16.dp))

// 去注册文字按钮：调用 onNavigateToRegister 切到对应角色的注册页。
                TextButton(onClick = onNavigateToRegister) {
                    Text(strings.noAccount)
                }
            }
        }
    }
}
