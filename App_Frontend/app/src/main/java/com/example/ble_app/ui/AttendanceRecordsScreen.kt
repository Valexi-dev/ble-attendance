// 文件作用：考勤记录页——展示某场次全部学生考勤状态，教师可手工把学生状态改为出勤/迟到/请假/缺勤。
// 关联入口：MainActivity 中 Screen.AttendanceRecords 路由保留；数据来源 Repository.getAttendanceRecords 与 updateAttendanceManually。
// 【答辩定位：实时看板】考勤明细页；【答辩定位：统计】手工更正考勤数据。
package com.example.ble_app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.AttendanceRecord
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.Repository
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.attendanceStatus
import com.example.ble_app.i18n.fill
import kotlinx.coroutines.launch

// AttendanceRecordsScreen：进入或 sessionId 变化时 loadRecords 拉取记录；点击状态按钮调用 correctStatus 修改并刷新列表。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttendanceRecordsScreen(
    sessionId: Int,
    classroom: Classroom,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    var records by remember { mutableStateOf<List<AttendanceRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var updatingStudentId by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()

// loadRecords：GET api/attendance/sessions/{sessionId}/records（仅教师可访问）。
    fun loadRecords() {
        loading = true
        error = null
        scope.launch {
            try {
                records = Repository.getAttendanceRecords(sessionId)
            } catch (e: Exception) {
                error = e.message ?: strings.loadRecordsFailed
            } finally {
                loading = false
            }
        }
    }

// correctStatus：防并发（updatingStudentId 非空直接返回）-> 调 Repository.updateAttendanceManually（PUT .../students/{studentId}）-> 成功后重新加载列表；失败写入 actionError。
    fun correctStatus(studentId: Int, status: String) {
        if (updatingStudentId != null) return
        updatingStudentId = studentId
        actionError = null
        scope.launch {
            try {
                Repository.updateAttendanceManually(sessionId, studentId, status)
                loadRecords()
            } catch (e: Exception) {
                actionError = e.message ?: strings.actionFailed
            } finally {
                updatingStudentId = null
            }
        }
    }

// 场次 id 变化时自动加载记录。
    LaunchedEffect(sessionId) { loadRecords() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.attendanceTitle.fill(classroom.name)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                },
                actions = {
                    TextButton(onClick = { loadRecords() }, enabled = !loading) { Text(strings.refresh) }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).padding(16.dp).fillMaxSize()) {
            Text(strings.sessionIdLine.fill(sessionId), style = MaterialTheme.typography.titleMedium)
            actionError?.let {
                Spacer(modifier = Modifier.height(4.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(modifier = Modifier.height(12.dp))

// 列表状态：加载中 / 失败可重试 / 空记录 / 记录卡片列表。
            if (loading && records.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (error != null && records.isEmpty()) {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                Button(onClick = { loadRecords() }) { Text(strings.retry) }
            } else if (records.isEmpty()) {
                Text(strings.noSessions, style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(records, key = { it.studentId }) { record ->
// 学生记录卡片：姓名、学号邮箱、按状态着色的当前状态文案、首次签到时间；底部四个按钮用于教师手工更正状态。
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            displayName(record.name, record.email),
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                        Text(
                                            "${strings.studentNoLabel}: ${record.studentNo ?: "-"}  ${record.email}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text(
                                            strings.statusLine.fill(strings.attendanceStatus(record.status)),
                                            color = when (record.status) {
                                                "PRESENT" -> Color(0xFF2E7D32)
                                                "LATE" -> Color(0xFFEF6C00)
                                                "LEAVE" -> Color(0xFF1565C0)
                                                "PENDING" -> Color(0xFFF9A825)
                                                else -> Color(0xFFC62828)
                                            }
                                        )
                                        record.firstCheckInAt?.let {
                                            Text("⏱ ${it.substringAfter("T").take(8)}",
                                                style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    listOf("PRESENT" to strings.present, "LATE" to strings.late,
                                        "LEAVE" to strings.leave, "ABSENT" to strings.absent).forEach { (status, label) ->
                                        TextButton(
                                            onClick = { correctStatus(record.studentId, status) },
                                            enabled = updatingStudentId == null,
                                            modifier = Modifier.weight(1f)
                                        ) { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
