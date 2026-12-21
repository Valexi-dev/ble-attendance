// 文件作用：请假与补签申诉两个页面（共用同一文件）：LeaveScreen 学生提交/撤销请假、教师审批请假；AppealScreen 学生选择异常场次提交补签、教师审批补签。
// 关联入口：MainActivity 中 Screen.Leave / Screen.Appeals 渲染，isTeacher 由当前登录用户角色决定；数据来源 Repository 的请假/补签接口。
package com.example.ble_app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.AppealItem
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.CreateLeaveRequest
import com.example.ble_app.data.LeaveItem
import com.example.ble_app.data.Repository
import com.example.ble_app.data.StudentAttendanceHistoryRecord
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.attendanceStatus
import com.example.ble_app.i18n.fill
import com.example.ble_app.i18n.leaveStatus
import com.example.ble_app.i18n.leaveTypeLabel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// 【答辩定位：请假】LeaveScreen：isTeacher=true 为教师审批视图（列出本班请假单，可审批 PENDING 项）；
// isTeacher=false 为学生视图（顶部请假表单：类型/起止时间/原因，下方为我的请假列表，可撤销待审批项）。
// 数据加载：教师 getTeacherLeaves(classId) / 学生 getMyLeaves(classId)；提交 submitLeave -> POST api/leaves；审批 reviewLeave -> POST api/leaves/{id}/review；撤销 cancelLeave。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaveScreen(classroom: Classroom, isTeacher: Boolean, onBack: () -> Unit) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<LeaveItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    // Student form state
    var leaveType by remember { mutableStateOf("PERSONAL") }
    var startAt by remember { mutableStateOf(LocalDate.now().toString() + "T08:00") }
    var endAt by remember { mutableStateOf(LocalDate.now().toString() + "T18:00") }
    var reason by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }

    // Teacher review dialog
    var reviewTarget by remember { mutableStateOf<LeaveItem?>(null) }
    var reviewComment by remember { mutableStateOf("") }
    var reviewBusy by remember { mutableStateOf(false) }

// load：按角色拉取请假列表；reload 自增用于提交/审批/撤销后刷新。
    fun load() {
        loading = true
        error = null
        scope.launch {
            try {
                items = if (isTeacher) {
                    Repository.getTeacherLeaves(classroom.classId, null)
                } else {
                    Repository.getMyLeaves(classroom.classId)
                }
            } catch (e: Exception) {
                error = e.message ?: strings.actionFailed
            } finally {
                loading = false
            }
        }
    }

// reload 变化时重新加载列表。
    LaunchedEffect(reload) { load() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isTeacher) strings.leaveApproval else strings.leaveRequest) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(classroom.name, style = MaterialTheme.typography.titleMedium)
// 学生请假表单：类型三选一（PERSONAL 事假 / SICK 病假 / OTHER 其他）、开始时间、结束时间（ISO 本地日期时间字符串，默认今天 08:00~18:00）、原因输入框。
            if (!isTeacher) {
                Text(strings.leaveType, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("PERSONAL" to strings.leavePersonal, "SICK" to strings.leaveSick,
                        "OTHER" to strings.leaveOther).forEach { (value, label) ->
                        val selected = leaveType == value
                        if (selected) {
                            Button(onClick = { leaveType = value }) { Text(label) }
                        } else {
                            OutlinedButton(onClick = { leaveType = value }) { Text(label) }
                        }
                    }
                }
                OutlinedTextField(
                    value = startAt, onValueChange = { startAt = it },
                    label = { Text(strings.startTime) }, modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                OutlinedTextField(
                    value = endAt, onValueChange = { endAt = it },
                    label = { Text(strings.endTime) }, modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                OutlinedTextField(
                    value = reason, onValueChange = { reason = it },
                    label = { Text(strings.reason) }, modifier = Modifier.fillMaxWidth()
                )
                actionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
// 【答辩定位：请假】提交请假按钮 onClick：防重复 -> 校验必填与开始早于结束 -> Repository.submitLeave（POST api/leaves）-> 清空原因并 reload++ 刷新列表；失败显示 actionError。
                Button(
                    onClick = {
                        if (submitting) return@Button
                        actionError = null
                        if (startAt.isBlank() || endAt.isBlank() || reason.isBlank()) {
                            actionError = strings.fillAllFields
                            return@Button
                        }
                        if (startAt >= endAt) {
                            actionError = strings.invalidTimeRange
                            return@Button
                        }
                        submitting = true
                        scope.launch {
                            try {
                                Repository.submitLeave(CreateLeaveRequest(classroom.classId, leaveType, startAt, endAt, reason.trim()))
                                reason = ""
                                reload++
                            } catch (e: Exception) {
                                actionError = e.message ?: strings.actionFailed
                            } finally {
                                submitting = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(), enabled = !submitting
                ) { Text(if (submitting) strings.submitting else strings.submit) }
                HorizontalDivider()
                Text(strings.myLeaves, style = MaterialTheme.typography.titleMedium)
            } else {
                Text(strings.leaveApproval, style = MaterialTheme.typography.titleMedium)
            }

// 列表区：加载中 / 失败可重试 / 空列表 / 请假卡片列表。
            when {
                loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                error != null -> {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { reload++ }) { Text(strings.retry) }
                }
                items.isEmpty() -> Text(if (isTeacher) strings.noLeaves else strings.noLeaves)
                else -> items.forEach { item ->
// 请假卡片：教师端额外显示学生姓名学号；展示类型、起止时间、原因、状态、审批意见与审批人/时间；
// 教师对 PENDING 项显示“处理”按钮打开审批弹窗；学生对 PENDING 项显示红色“取消请假”按钮调用 Repository.cancelLeave 后刷新。
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (isTeacher) {
                                Text("${displayName(item.studentName, item.email ?: "")} (${item.studentNo ?: "-"})",
                                    style = MaterialTheme.typography.titleMedium)
                            }
                            Text("${strings.leaveType}: ${strings.leaveTypeLabel(item.type)}", style = MaterialTheme.typography.bodyMedium)
                            Text("${item.startAt ?: ""} ~ ${item.endAt ?: ""}", style = MaterialTheme.typography.bodySmall)
                            Text("${strings.reason}: ${item.reason ?: ""}", style = MaterialTheme.typography.bodyMedium)
                            Text("${strings.statusHeader}: ${strings.leaveStatus(item.status)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary)
                            item.reviewComment?.takeIf { it.isNotBlank() }?.let {
                                Text("${strings.reviewComment}: $it", style = MaterialTheme.typography.bodySmall)
                            }
                            item.reviewedBy?.let {
                                Text("${strings.reviewedBy}: $it", style = MaterialTheme.typography.bodySmall)
                            }
                            item.reviewedAt?.takeIf { it.isNotBlank() }?.let {
                                Text("${strings.reviewedAt}: $it", style = MaterialTheme.typography.bodySmall)
                            }
                            if (isTeacher && item.status == "PENDING") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { reviewComment = ""; reviewTarget = item }) { Text(strings.process) }
                                }
                            }
                            if (!isTeacher && item.status == "PENDING") {
                                OutlinedButton(onClick = {
                                    actionError = null
                                    scope.launch {
                                        try {
                                            Repository.cancelLeave(item.id)
                                            reload++
                                        } catch (e: Exception) {
                                            actionError = e.message ?: strings.actionFailed
                                        }
                                    }
                                }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                                    Text(strings.cancelLeave)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

// 请假审批弹窗：填写审批意见后点“同意”调用 Repository.reviewLeave(id, true, comment)，点“驳回”调用 reviewLeave(id, false, comment)；成功后关闭并 reload++。
    reviewTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!reviewBusy) reviewTarget = null },
            title = { Text(strings.reviewLeave) },
            text = {
                Column {
                    Text("${displayName(target.studentName, target.email ?: "")} · ${strings.leaveTypeLabel(target.type)}")
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = reviewComment,
                        onValueChange = { reviewComment = it },
                        label = { Text(strings.reviewComment) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    actionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                Row {
                    Button(
                        enabled = !reviewBusy,
                        onClick = {
                            reviewBusy = true
                            actionError = null
                            scope.launch {
                                try {
                                    Repository.reviewLeave(target.id, true, reviewComment.trim().ifBlank { null })
                                    reviewTarget = null
                                    reload++
                                } catch (e: Exception) {
                                    actionError = e.message ?: strings.actionFailed
                                } finally {
                                    reviewBusy = false
                                }
                            }
                        }
                    ) { Text(strings.approve) }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        enabled = !reviewBusy,
                        onClick = {
                            reviewBusy = true
                            actionError = null
                            scope.launch {
                                try {
                                    Repository.reviewLeave(target.id, false, reviewComment.trim().ifBlank { null })
                                    reviewTarget = null
                                    reload++
                                } catch (e: Exception) {
                                    actionError = e.message ?: strings.actionFailed
                                } finally {
                                    reviewBusy = false
                                }
                            }
                        }
                    ) { Text(strings.reject, color = MaterialTheme.colorScheme.error) }
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewTarget = null }, enabled = !reviewBusy) { Text(strings.cancel) }
            }
        )
    }
}

// 【答辩定位：补签】AppealScreen：isTeacher=true 为教师补签审批中心（列出本班申诉，通过时可选更正为 PRESENT/LATE）；
// isTeacher=false 为学生补签页（从已结束、允许补签且状态为 ABSENT/LATE 的异常场次中选择一条，填写原因提交申诉）。
// 数据加载：教师 getTeacherAppeals(classId) / 学生 getMyAppeals 按 classId 过滤 + getStudentAttendanceHistory；提交 submitAppeal；审批 reviewAppeal。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppealScreen(classroom: Classroom, isTeacher: Boolean, onBack: () -> Unit) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var appeals by remember { mutableStateOf<List<AppealItem>>(emptyList()) }
    var history by remember { mutableStateOf<List<StudentAttendanceHistoryRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var selectedSessionId by remember { mutableStateOf<Int?>(null) }
    var reason by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }

    var reviewTarget by remember { mutableStateOf<AppealItem?>(null) }
    var reviewComment by remember { mutableStateOf("") }
    var targetStatus by remember { mutableStateOf("PRESENT") }
    var reviewBusy by remember { mutableStateOf(false) }

// load：按角色拉取申诉列表；学生端同时拉取本人考勤历史用于筛选可补签场次。
    fun load() {
        loading = true
        error = null
        scope.launch {
            try {
                if (isTeacher) {
                    appeals = Repository.getTeacherAppeals(classroom.classId, null)
                } else {
                    appeals = Repository.getMyAppeals().filter { it.classId == classroom.classId }
                    history = Repository.getStudentAttendanceHistory(classroom.classId)
                }
            } catch (e: Exception) {
                error = e.message ?: strings.actionFailed
            } finally {
                loading = false
            }
        }
    }

// reload 变化时重新加载。
    LaunchedEffect(reload) { load() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isTeacher) strings.appealCenter else strings.appeal) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(classroom.name, style = MaterialTheme.typography.titleMedium)
// 学生补签表单：筛选可申诉记录（状态 ABSENT/LATE 且 ended=true 且 allowMakeup=true），点击卡片选中场次，填写申诉原因后提交。
            if (!isTeacher) {
                Text(strings.selectRecord, style = MaterialTheme.typography.titleMedium)
                val abnormal = history.filter {
                    (it.status == "ABSENT" || it.status == "LATE") && it.ended && it.allowMakeup
                }
                if (abnormal.isEmpty()) {
                    Text(strings.noHistory, style = MaterialTheme.typography.bodySmall)
                } else {
                    abnormal.forEach { record ->
                        val selected = selectedSessionId == record.sessionId
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { selectedSessionId = record.sessionId },
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("${record.date} ${record.startTime}-${record.endTime}", style = MaterialTheme.typography.bodyMedium)
                                Text("${strings.statusHeader}: ${strings.attendanceStatus(record.status)}",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = reason, onValueChange = { reason = it },
                    label = { Text(strings.appealReason) }, modifier = Modifier.fillMaxWidth()
                )
                actionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
// 【答辩定位：补签】提交申诉按钮 onClick：校验已选场次且原因非空 -> Repository.submitAppeal(sessionId, reason)（POST api/appeals）-> 清空表单并 reload++ 刷新；失败显示 actionError。
                Button(
                    onClick = {
                        if (submitting) return@Button
                        actionError = null
                        val sessionId = selectedSessionId
                        if (sessionId == null || reason.isBlank()) {
                            actionError = strings.fillAllFields
                            return@Button
                        }
                        submitting = true
                        scope.launch {
                            try {
                                Repository.submitAppeal(sessionId, reason.trim())
                                reason = ""
                                selectedSessionId = null
                                reload++
                            } catch (e: Exception) {
                                actionError = e.message ?: strings.actionFailed
                            } finally {
                                submitting = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(), enabled = !submitting
                ) { Text(if (submitting) strings.submitting else strings.submitAppeal) }
                HorizontalDivider()
                Text(strings.myAppeals, style = MaterialTheme.typography.titleMedium)
            } else {
                Text(strings.appealCenter, style = MaterialTheme.typography.titleMedium)
            }

// 申诉列表区：加载中 / 失败可重试 / 空列表 / 申诉卡片列表。
            when {
                loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                error != null -> {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { reload++ }) { Text(strings.retry) }
                }
                appeals.isEmpty() -> Text(if (isTeacher) strings.noPendingAppeals else strings.noAppeals)
                else -> appeals.forEach { item ->
// 申诉卡片：展示场次时间、原因、原状态、审批状态、更正后状态与审批信息；教师对 PENDING 项显示“处理”按钮打开审批弹窗。
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (isTeacher) {
                                Text("${displayName(item.studentName, item.email ?: "")} (${item.studentNo ?: "-"})",
                                    style = MaterialTheme.typography.titleMedium)
                            }
                            Text("${item.date ?: ""} ${item.startTime ?: ""}-${item.endTime ?: ""}",
                                style = MaterialTheme.typography.bodyMedium)
                            Text("${strings.reason}: ${item.reason ?: ""}", style = MaterialTheme.typography.bodyMedium)
                            Text("${strings.originalStatus}: ${strings.attendanceStatus(item.originalStatus)}",
                                style = MaterialTheme.typography.bodySmall)
                            Text("${strings.statusHeader}: ${strings.leaveStatus(item.status)}",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                            item.correctedStatus?.let {
                                Text("${strings.correctedStatus}: ${strings.attendanceStatus(it)}",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            item.reviewComment?.takeIf { it.isNotBlank() }?.let {
                                Text("${strings.reviewComment}: $it", style = MaterialTheme.typography.bodySmall)
                            }
                            item.reviewedBy?.let {
                                Text("${strings.reviewedBy}: $it", style = MaterialTheme.typography.bodySmall)
                            }
                            item.reviewedAt?.takeIf { it.isNotBlank() }?.let {
                                Text("${strings.reviewedAt}: $it", style = MaterialTheme.typography.bodySmall)
                            }
                            if (isTeacher && item.status == "PENDING") {
                                Button(onClick = {
                                    reviewTarget = item
                                    reviewComment = ""
                                    targetStatus = "PRESENT"
                                }) { Text(strings.process) }
                            }
                        }
                    }
                }
            }
        }
    }

// 补签审批弹窗：选择更正后的目标状态（PRESENT 出勤 / LATE 迟到）并填写审批意见；
// “同意”调用 Repository.reviewAppeal(id, true, comment, targetStatus)，“驳回”调用 reviewAppeal(id, false, comment, null)；成功后关闭并 reload++。
    reviewTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!reviewBusy) reviewTarget = null },
            title = { Text(strings.appealCenter) },
            text = {
                Column {
                    Text("${displayName(target.studentName, target.email ?: "")} · ${target.date ?: ""}")
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("PRESENT" to strings.present, "LATE" to strings.late).forEach { (value, label) ->
                            if (targetStatus == value) {
                                Button(onClick = { targetStatus = value }) { Text(label) }
                            } else {
                                OutlinedButton(onClick = { targetStatus = value }) { Text(label) }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = reviewComment, onValueChange = { reviewComment = it },
                        label = { Text(strings.reviewComment) }, modifier = Modifier.fillMaxWidth()
                    )
                    actionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                Row {
                    Button(
                        enabled = !reviewBusy,
                        onClick = {
                            reviewBusy = true
                            actionError = null
                            scope.launch {
                                try {
                                    Repository.reviewAppeal(target.id, true, reviewComment.trim().ifBlank { null }, targetStatus)
                                    reviewTarget = null
                                    reload++
                                } catch (e: Exception) {
                                    actionError = e.message ?: strings.actionFailed
                                } finally {
                                    reviewBusy = false
                                }
                            }
                        }
                    ) { Text(strings.approve) }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        enabled = !reviewBusy,
                        onClick = {
                            reviewBusy = true
                            actionError = null
                            scope.launch {
                                try {
                                    Repository.reviewAppeal(target.id, false, reviewComment.trim().ifBlank { null }, null)
                                    reviewTarget = null
                                    reload++
                                } catch (e: Exception) {
                                    actionError = e.message ?: strings.actionFailed
                                } finally {
                                    reviewBusy = false
                                }
                            }
                        }
                    ) { Text(strings.reject, color = MaterialTheme.colorScheme.error) }
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewTarget = null }, enabled = !reviewBusy) { Text(strings.cancel) }
            }
        )
    }
}
