// 文件作用：教师新建班级页面——输入班级名，调用后端生成班级与 6 位邀请码，并在页面上展示结果。
// 关联入口：MainActivity 中 Screen.CreateClassroom 渲染；数据来源 Repository.createClassroom -> POST api/classrooms。
// 【答辩定位：建班】新建班级页。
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

// CreateClassroomScreen：createdClassroom 为 null 时显示输入表单；创建成功后切换为成功卡片（显示班级名与邀请码），
// 此时隐藏返回箭头，只能点“返回首页”回调 onClassroomCreated 回到教师首页。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateClassroomScreen(
    onClassroomCreated: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var createdClassroom by remember { mutableStateOf<Classroom?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.createClassroomTitle) },
                navigationIcon = {
                    if (createdClassroom == null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                        }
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
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
// 创建成功视图：绿色卡片展示班级名称、邀请码 code 与分享提示，底部按钮回到教师首页。
            if (createdClassroom != null) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9))
                ) {
                    Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(strings.createdSuccess, style = MaterialTheme.typography.titleLarge, color = Color(0xFF2E7D32))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(strings.nameLine.fill(createdClassroom?.name), style = MaterialTheme.typography.bodyLarge)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(strings.classroomCodeLabel, style = MaterialTheme.typography.bodyMedium)
                        Text("${createdClassroom?.code}", style = MaterialTheme.typography.headlineLarge, color = Color(0xFF1B5E20))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(strings.shareCode, style = MaterialTheme.typography.bodySmall)
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = onClassroomCreated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(strings.goDashboard)
                }
// 创建表单视图：班级名输入框 + 创建按钮（名称为空时禁用）；错误提示显示在输入框下方。
            } else {
                Text(strings.createIntro, style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(16.dp))

                TextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.classroomName) },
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
                    Button(
// 【答辩定位：建班】创建按钮 onClick：名称非空时调 Repository.createClassroom(name)（成功后仓库会刷新班级列表），把返回的班级存入 createdClassroom 切换到成功视图；异常显示错误。
                        onClick = {
                            if (name.isNotBlank()) {
                                loading = true
                                error = null
                                scope.launch {
                                    try {
                                        val classroom = Repository.createClassroom(name)
                                        createdClassroom = classroom
                                    } catch (e: Exception) {
                                        error = e.message ?: strings.createFailed
                                    } finally {
                                        loading = false
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = name.isNotBlank()
                    ) {
                        Text(strings.generateClassroom)
                    }
                }
            }
        }
    }
}
