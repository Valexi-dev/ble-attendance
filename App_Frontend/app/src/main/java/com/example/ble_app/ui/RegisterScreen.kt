// 文件作用：教师/学生共用的注册页（通过 role 参数区分角色）。
// 关联入口：MainActivity 中 Screen.StudentRegister / Screen.TeacherRegister 渲染；数据来源 Repository.register -> POST api/auth/register。
// 【答辩定位：注册】注册页（教师/学生共用，通过 role 参数区分）。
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

// RegisterScreen：输入邮箱、密码；点击注册先做本地格式校验（RegistrationRules.kt），通过后调用 Repository.register，
// 成功后回调 onRegisterSuccess 回到对应登录页（不会自动登录）；失败显示后端/网络错误文案。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegisterScreen(
    role: String,
    onRegisterSuccess: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
// 页面本地状态：邮箱、密码、错误提示、提交中标记。
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

// 顶部栏标题“注册为 教师/学生”，返回箭头调用 onBack 回到登录页。
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.registerAs.fill(strings.roleName(role))) },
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
            Text(strings.createNewAccount, style = MaterialTheme.typography.headlineMedium)
            Spacer(modifier = Modifier.height(32.dp))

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

            if (error != null) {
                Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (loading) {
                CircularProgressIndicator()
            } else {
// 【答辩定位：注册】注册按钮 onClick：判空 -> 校验邮箱格式 -> 校验密码长度与空白 -> Repository.register(email, password, role) -> 成功回调 onRegisterSuccess；异常显示错误。
                Button(
                    onClick = {
                        if (email.isBlank() || password.isBlank()) {
                            error = strings.emptyCredentials
                            return@Button
                        }
                        if (!isValidRegistrationEmail(email)) {
                            error = strings.invalidEmail
                            return@Button
                        }
                        if (!isValidRegistrationPassword(password)) {
                            error = strings.invalidPassword
                            return@Button
                        }
                        loading = true
                        error = null
                        scope.launch {
                            try {
                                Repository.register(email, password, role)
                                onRegisterSuccess()
                            } catch (e: Exception) {
                                error = e.message ?: strings.registerFailed
                            } finally {
                                loading = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(strings.registerAccount)
                }
            }
        }
    }
}
