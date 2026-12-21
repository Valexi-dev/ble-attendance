// 文件作用：学生加入班级页面——两步流程：先按 6 位邀请码校验并预览班级，再确认加入。
// 关联入口：MainActivity 中 Screen.JoinClassroom 渲染；数据来源 Repository.getClassroomByCode -> GET api/classrooms/code/{code}，
// 以及 Repository.joinClassroom -> POST api/classrooms/join。
// 【答辩定位：入班】学生加入班级页。
package com.example.ble_app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.Repository
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.fill
import kotlinx.coroutines.launch

// JoinClassroomScreen：verifiedClassroom 为 null 时显示邀请码输入步骤；校验成功后显示班级预览卡片与“确认加入”按钮。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinClassroomScreen(
    onJoined: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var verifiedClassroom by remember { mutableStateOf<Classroom?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.joinClassroomTitle) },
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
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (verifiedClassroom == null) {
                Text(strings.joinIntro, style = MaterialTheme.typography.bodyMedium)

                Spacer(modifier = Modifier.height(16.dp))

// 邀请码输入框：最多 6 位并自动转大写；长度满 6 位才启用“校验邀请码”按钮。
                TextField(
                    value = code,
                    onValueChange = { if (it.length <= 6) code = it.uppercase() },
                    label = { Text(strings.classroomCodeLabel) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = error != null,
                    enabled = !loading
                )

                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
                }

                Spacer(modifier = Modifier.height(24.dp))

                if (loading) {
                    CircularProgressIndicator()
                } else {
                    Button(
// 校验按钮 onClick：调 Repository.getClassroomByCode(code) 查询班级，成功存入 verifiedClassroom 进入确认步骤；异常提示邀请码无效。
                        onClick = {
                            loading = true
                            error = null
                            scope.launch {
                                try {
                                    val classroom = Repository.getClassroomByCode(code)
                                    verifiedClassroom = classroom
                                } catch (e: Exception) {
                                    error = e.message ?: strings.invalidCode
                                } finally {
                                    loading = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = code.length == 6
                    ) {
                        Text(strings.verifyCode)
                    }
                }
            } else {
// 确认步骤：蓝色卡片展示已找到的班级名与邀请码。
                // Confirm and join
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD))
                ) {
                    Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(strings.classroomFound, style = MaterialTheme.typography.titleLarge, color = Color(0xFF1E88E5))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(strings.nameLine.fill(verifiedClassroom?.name), style = MaterialTheme.typography.headlineSmall)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(strings.code.fill(verifiedClassroom?.code), style = MaterialTheme.typography.bodyLarge)
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                if (loading) {
                    CircularProgressIndicator()
                } else {
                    Button(
// 【答辩定位：入班】确认加入按钮 onClick：调 Repository.joinClassroom(code)（成功后仓库刷新班级列表），再回调 onJoined 回到学生首页；异常显示失败原因。
                        onClick = {
                            loading = true
                            error = null
                            scope.launch {
                                try {
                                    Repository.joinClassroom(code)
                                    onJoined()
                                } catch (e: Exception) {
                                    error = e.message ?: strings.joinFailed
                                } finally {
                                    loading = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.confirmJoin)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

// 取消按钮：清空 verifiedClassroom 回到输入邀请码步骤。
                    TextButton(onClick = { verifiedClassroom = null }) {
                        Text(strings.cancel)
                    }
                }

                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}
