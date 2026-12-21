// 文件作用：班级成员管理页（教师端）——按关键词搜索成员、查看某成员考勤历史、确认后移除成员。
// 关联入口：MainActivity 中 Screen.Members 渲染；数据来源 Repository.getMembers / getMemberAttendance / removeMember。
// 【答辩定位：班级成员】班级成员管理页（教师端）。
package com.example.ble_app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.Member
import com.example.ble_app.data.Repository
import com.example.ble_app.data.StudentAttendanceHistoryRecord
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.attendanceStatus
import com.example.ble_app.i18n.fill
import kotlinx.coroutines.launch

// MembersScreen：搜索框内容变化或 reloadToken 变化都会重新拉取成员列表；
// 点击“成员考勤”打开历史弹窗并加载该生记录；点击“移除成员”弹出确认对话框，确认后调用移除接口并刷新列表。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MembersScreen(classroom: Classroom, onBack: () -> Unit) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var members by remember { mutableStateOf<List<Member>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingRemove by remember { mutableStateOf<Member?>(null) }
    var removing by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var selectedMember by remember { mutableStateOf<Member?>(null) }
    var memberHistory by remember { mutableStateOf<List<StudentAttendanceHistoryRecord>>(emptyList()) }
    var historyLoading by remember { mutableStateOf(false) }
    var historyError by remember { mutableStateOf<String?>(null) }
    var reloadToken by remember { mutableStateOf(0) }

// 【答辩定位：班级成员】load：调用 Repository.getMembers(classId, search)（GET api/classrooms/{id}/members?search=）刷新成员列表。
    fun load() {
        loading = true
        error = null
        scope.launch {
            try {
                members = Repository.getMembers(classroom.classId, search)
            } catch (e: Exception) {
                error = e.message ?: strings.actionFailed
            } finally {
                loading = false
            }
        }
    }

// reloadToken 用于移除成功后强制刷新；search 变化时实时按关键词查询。
    LaunchedEffect(reloadToken, search) { load() }

// selectedMember 变化时拉取该成员的考勤历史（GET api/classrooms/{classId}/members/{studentId}/attendance）。
    LaunchedEffect(selectedMember?.studentId) {
        val member = selectedMember ?: return@LaunchedEffect
        historyLoading = true
        historyError = null
        try {
            memberHistory = Repository.getMemberAttendance(classroom.classId, member.studentId)
        } catch (e: Exception) {
            historyError = e.message ?: strings.actionFailed
        } finally {
            historyLoading = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.members) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).padding(16.dp).fillMaxSize()) {
            Text(classroom.name, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text(strings.searchMembers) },
                placeholder = { Text(strings.searchHint) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            actionError?.let {
                Spacer(modifier = Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(modifier = Modifier.height(12.dp))
// 列表状态：加载中 / 加载失败可重试 / 空列表（区分无成员与搜索无结果）/ 成员卡片列表。
            when {
                loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                error != null -> Column {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { load() }) { Text(strings.retry) }
                }
                members.isEmpty() -> Text(if (search.isBlank()) strings.noMembers else strings.noResults)
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(members, key = { it.studentId }) { member ->
// 成员卡片：头像、展示名、学号与邮箱、专业；按钮行包含“成员考勤”和红色“移除成员”。
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        avatarEmoji(member.avatar),
                                        style = MaterialTheme.typography.headlineSmall
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(displayName(member.name, member.email), style = MaterialTheme.typography.titleMedium)
                                        val no = member.studentNo?.takeIf { it.isNotBlank() } ?: "-"
                                        Text("${strings.studentNoLabel}: $no  |  ${member.email}", style = MaterialTheme.typography.bodySmall)
                                        member.major?.takeIf { it.isNotBlank() }?.let {
                                            Text("${strings.major}: $it", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { selectedMember = member }) {
                                        Text(strings.memberAttendance)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            actionError = null
                                            pendingRemove = member
                                        },
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MaterialTheme.colorScheme.error
                                        )
                                    ) {
                                        Text(strings.removeMember)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

// 移除确认弹窗：确认后调 Repository.removeMember(classId, studentId)（DELETE api/classrooms/{id}/members/{studentId}），
// 成功关闭弹窗并 reloadToken++ 刷新列表；失败把错误写入 actionError。
    pendingRemove?.let { member ->
        AlertDialog(
            onDismissRequest = { if (!removing) pendingRemove = null },
            title = { Text(strings.removeMemberTitle) },
            text = { Text(strings.removeMemberMessage.fill(displayName(member.name, member.email))) },
            confirmButton = {
                TextButton(
                    enabled = !removing,
                    onClick = {
                        removing = true
                        actionError = null
                        scope.launch {
                            try {
                                Repository.removeMember(classroom.classId, member.studentId)
                                pendingRemove = null
                                reloadToken++
                            } catch (e: Exception) {
                                actionError = e.message ?: strings.actionFailed
                                pendingRemove = null
                            } finally {
                                removing = false
                            }
                        }
                    }
                ) {
                    Text(if (removing) strings.submitting else strings.removeMember,
                        color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }, enabled = !removing) { Text(strings.cancel) }
            }
        )
    }

// 成员考勤历史弹窗：按 historyLoading / historyError / 空 / 记录列表展示日期、时间段与本地化考勤状态。
    selectedMember?.let { member ->
        AlertDialog(
            onDismissRequest = { selectedMember = null },
            title = { Text("${strings.memberAttendance} · ${displayName(member.name, member.email)}") },
            text = {
                Column(modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    when {
                        historyLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.loading)
                        }
                        historyError != null -> Text(historyError!!, color = MaterialTheme.colorScheme.error)
                        memberHistory.isEmpty() -> Text(strings.noHistory)
                        else -> memberHistory.forEach { record ->
                            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                Text("${record.date} ${record.startTime}-${record.endTime}",
                                    style = MaterialTheme.typography.bodyMedium)
                                Text(strings.attendanceStatus(record.status),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedMember = null }) { Text(strings.cancel) }
            }
        )
    }
}
