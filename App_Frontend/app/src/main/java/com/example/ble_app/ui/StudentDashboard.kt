// 文件作用：学生首页——展示欢迎语、已加入的班级列表，提供加入班级、刷新、个人资料、设置、退出登录入口。
// 关联入口：MainActivity 中 Screen.StudentDashboard 渲染；数据来源 Repository.currentUser 与 Repository.classrooms，
// 列表通过 Repository.fetchClassrooms -> GET api/classrooms/student/{studentId} 拉取。
package com.example.ble_app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.Repository
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.fill

// StudentDashboard：LaunchedEffect(reload) 在首次进入和点击刷新/重试时拉取已加入班级；
// 界面按 loading / 加载失败且列表为空 / 空列表 / 有数据四种状态展示；点击班级卡片回调 onClassroomClick 进入班级详情。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentDashboard(
    onClassroomClick: (Classroom) -> Unit,
    onJoinClassroom: () -> Unit,
    onSettingsClick: () -> Unit,
    onProfileClick: () -> Unit,
    onLogout: () -> Unit
) {
    val strings = LocalStrings.current
    val user by Repository.currentUser.collectAsState()
    val classrooms by Repository.classrooms.collectAsState()
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

// 进入页面及每次 reload 变化时刷新班级列表；loading 控制进度圈，异常写入 loadError。
    LaunchedEffect(reload) {
        loading = true
        loadError = null
        try {
            Repository.fetchClassrooms()
        } catch (e: Exception) {
            loadError = e.message ?: strings.actionFailed
        } finally {
            loading = false
        }
    }

// 【答辩定位：入班】顶部栏：标题、个人资料/设置/退出登录三个文字按钮；右下角 FAB 点击进入加入班级页。
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.studentDashboard) },
                actions = {
                    TextButton(onClick = onProfileClick) { Text(strings.profile) }
                    TextButton(onClick = onSettingsClick) { Text(strings.settings) }
                    TextButton(onClick = onLogout) { Text(strings.logout) }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onJoinClassroom) {
                Icon(Icons.Default.Add, contentDescription = strings.joinClassroomTitle)
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).padding(16.dp).fillMaxSize()) {
            Text(
                strings.welcome.fill(displayName(user?.name, user?.email ?: strings.defaultStudent)),
                style = MaterialTheme.typography.headlineSmall
            )
            user?.studentNo?.takeIf { it.isNotBlank() }?.let {
                Text("${strings.studentNoLabel}: $it", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.myClasses, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { reload++ }) { Text(strings.refresh) }
            }
            Spacer(modifier = Modifier.height(8.dp))

// 列表状态区：加载中显示进度圈；失败且无缓存时显示错误与重试；无班级时提示尚未加入班级；否则 LazyColumn 渲染班级卡片（名称/邀请码/成员数）。
            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (loadError != null && classrooms.isEmpty()) {
                Column {
                    Text(loadError!!, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { reload++ }) { Text(strings.retry) }
                }
            } else if (classrooms.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(strings.noJoinedClassrooms)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(classrooms, key = { it.classId }) { classroom ->
                        Card(
                            onClick = { onClassroomClick(classroom) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(classroom.name, style = MaterialTheme.typography.titleLarge)
                                Text(strings.code.fill(classroom.code), style = MaterialTheme.typography.bodyMedium)
                                Text(strings.memberCount.fill(classroom.memberCount ?: 0), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
