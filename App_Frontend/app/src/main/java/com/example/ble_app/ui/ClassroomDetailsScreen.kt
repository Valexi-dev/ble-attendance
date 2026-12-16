package com.example.ble_app.ui

import androidx.compose.foundation.clickable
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
import com.example.ble_app.data.AttendanceSession
import com.example.ble_app.data.CheckInResult
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.Repository
import com.example.ble_app.data.StudentAttendanceHistoryRecord
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.attendanceStatus
import com.example.ble_app.i18n.fill
import com.example.ble_app.i18n.sessionStatus
import kotlinx.coroutines.launch

/** 学生签到请求状态：只有提交中禁用按钮，成功/失败后都允许再次主动点击。 */
private enum class CheckInState { IDLE, SUBMITTING, SUCCESS, NO_SESSION, ERROR }

private val PresentGreen = Color(0xFF2E7D32)
private val StatusOrange = Color(0xFFE65100)
private val ErrorRed = Color(0xFFC62828)

private fun sessionStatusColor(status: String?): Color = when (status) {
    "ACTIVE" -> PresentGreen
    "SCHEDULED" -> StatusOrange
    else -> Color.Gray
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassroomDetailsScreen(
    classroom: Classroom,
    onStartSessionClick: () -> Unit,
    onSessionClick: (Int) -> Unit,
    onClassroomRemoved: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    val user by Repository.currentUser.collectAsState()
    val isTeacher = user?.role == "TEACHER"

    var sessions by remember { mutableStateOf<List<AttendanceSession>>(emptyList()) }
    var studentHistory by remember { mutableStateOf<List<StudentAttendanceHistoryRecord>>(emptyList()) }
    var loadingData by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var requestSequence by remember { mutableStateOf(0) }
    var stopping by remember { mutableStateOf(false) }
    var stopError by remember { mutableStateOf<String?>(null) }
    var checkInState by remember { mutableStateOf(CheckInState.IDLE) }
    var checkInMessage by remember { mutableStateOf<String?>(null) }
    var showRemovalDialog by remember { mutableStateOf(false) }
    var removingClassroom by remember { mutableStateOf(false) }
    var removalError by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    // 只采用最后一次刷新的结果，避免首次加载与签到后的刷新互相覆盖
    fun refreshData() {
        val requestId = requestSequence + 1
        requestSequence = requestId
        loadingData = true
        loadError = null
        scope.launch {
            try {
                if (isTeacher) {
                    val data = Repository.getSessionsForClassroom(classroom.classId)
                    if (requestId == requestSequence) sessions = data
                } else {
                    val data = Repository.getStudentAttendanceHistory(classroom.classId)
                    if (requestId == requestSequence) studentHistory = data
                }
            } catch (e: Exception) {
                if (requestId == requestSequence) loadError = e.message ?: strings.loadRecordsFailed
            } finally {
                if (requestId == requestSequence) loadingData = false
            }
        }
    }

    LaunchedEffect(classroom.classId) {
        refreshData()
    }

    fun checkIn() {
        if (checkInState == CheckInState.SUBMITTING) {
            return
        }
        checkInState = CheckInState.SUBMITTING
        checkInMessage = null
        scope.launch {
            // 只提交班级和当前学生：场次完全由服务端判定，客户端不拼时间、不选 sessionId
            when (val result = Repository.checkIn(classroom.classId)) {
                is CheckInResult.Success -> {
                    checkInState = CheckInState.SUCCESS
                    checkInMessage = strings.statusSuccess
                    refreshData()
                }
                CheckInResult.NoActiveSession -> {
                    checkInState = CheckInState.NO_SESSION
                    checkInMessage = strings.checkInNoSession
                }
                is CheckInResult.Failure -> {
                    checkInState = CheckInState.ERROR
                    checkInMessage = result.message
                }
            }
        }
    }

    fun stopSession(sessionId: Int) {
        if (stopping) {
            return
        }
        stopping = true
        stopError = null
        scope.launch {
            try {
                val stopped = Repository.stopAttendanceSession(sessionId)
                // 先用服务端返回的已结束场次替换本地数据，刷新失败时也不会继续显示“签到进行中”
                sessions = sessions.map { if (it.sessionId == stopped.sessionId) stopped else it }
                refreshData()
            } catch (e: Exception) {
                stopError = e.message ?: strings.stopSessionFailed
            } finally {
                stopping = false
            }
        }
    }

    // 学生退班 / 教师删班：防重复提交，失败时保留对话框并显示可重试的本地化提示
    fun submitRemoval() {
        if (removingClassroom) {
            return
        }
        removingClassroom = true
        removalError = null
        scope.launch {
            try {
                if (isTeacher) {
                    Repository.deleteClassroom(classroom.classId)
                } else {
                    Repository.leaveClassroom(classroom.classId)
                }
                // 服务端已成功且本机列表已移除，立即返回对应工作台
                showRemovalDialog = false
                onClassroomRemoved()
            } catch (e: Exception) {
                removalError = e.message
                    ?: if (isTeacher) strings.deleteClassroomFailed else strings.leaveClassroomFailed
            } finally {
                removingClassroom = false
            }
        }
    }

    // 与学生签到一致：多场重叠时使用 id 最大（最新发起）的有效场次
    val activeSession = sessions.filter { it.status == "ACTIVE" }.maxByOrNull { it.sessionId }
    val initialLoading = loadingData && sessions.isEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(classroom.name) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(strings.classroomCode.fill(classroom.code), style = MaterialTheme.typography.headlineSmall)
                Spacer(modifier = Modifier.height(4.dp))
                Text(strings.classroomIdLine.fill(classroom.classId), style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        removalError = null
                        showRemovalDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed)
                ) {
                    Text(if (isTeacher) strings.deleteClassroom else strings.leaveClassroom)
                }
            }

            if (isTeacher) {
                item {
                    Text(strings.attendanceControl, style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(8.dp))

                    if (initialLoading) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.loading, style = MaterialTheme.typography.bodyMedium)
                        }
                    } else if (loadError != null && sessions.isEmpty()) {
                        // 首次加载失败时不要误显示“没有进行中的签到”，也不要提供发起入口
                        Text(strings.loadRecordsFailed, color = ErrorRed)
                    } else if (activeSession != null) {
                        Text(
                            strings.sessionLive.fill(activeSession.startTime, activeSession.endTime),
                            color = PresentGreen,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { stopSession(activeSession.sessionId) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !stopping,
                            colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                        ) {
                            Text(strings.stopSession)
                        }
                    } else {
                        Text(strings.noActiveSession, style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onStartSessionClick,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.startNewSession)
                        }
                    }

                    stopError?.let {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(it, color = ErrorRed)
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.previousSessions, style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { refreshData() }, enabled = !loadingData) {
                            Text(strings.refresh)
                        }
                    }
                    Text(strings.sessionHint, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (loadingData && sessions.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (loadError != null) {
                    item {
                        Text(loadError!!, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { refreshData() }) {
                            Text(strings.retry)
                        }
                    }
                } else if (sessions.isEmpty()) {
                    item {
                        Text(strings.noSessions, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    items(sessions) { session ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSessionClick(session.sessionId) }
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(strings.dateLine.fill(session.date), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    strings.timeLine.fill(session.startTime, session.endTime),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    strings.sessionMeta.fill(session.sessionId, strings.sessionStatus(session.status)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sessionStatusColor(session.status)
                                )
                            }
                        }
                    }
                }
            } else {
                // Student View
                item {
                    Text(strings.attendanceCheck, style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = { checkIn() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = checkInState != CheckInState.SUBMITTING
                    ) {
                        Text(
                            when (checkInState) {
                                CheckInState.SUBMITTING -> strings.checkInSending
                                CheckInState.ERROR -> strings.retry
                                else -> strings.checkInNow
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    val isSuccess = checkInState == CheckInState.SUCCESS
                    val isError = checkInState == CheckInState.ERROR
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                isSuccess -> Color(0xFFE8F5E9)
                                isError -> Color(0xFFFFEBEE)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                if (isSuccess) strings.recordedHeader else strings.statusHeader,
                                style = MaterialTheme.typography.headlineSmall,
                                color = when {
                                    isSuccess -> PresentGreen
                                    isError -> ErrorRed
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Text(
                                when (checkInState) {
                                    CheckInState.SUCCESS -> checkInMessage ?: strings.statusSuccess
                                    CheckInState.SUBMITTING -> strings.checkInSending
                                    else -> checkInMessage ?: strings.checkInHint
                                },
                                color = when {
                                    isSuccess -> PresentGreen
                                    isError -> ErrorRed
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(strings.myHistory, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (loadingData && studentHistory.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (loadError != null) {
                    item {
                        Text(loadError!!, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { refreshData() }) {
                            Text(strings.retry)
                        }
                    }
                } else if (studentHistory.isEmpty()) {
                    item {
                        Text(strings.noHistory, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    items(studentHistory) { record ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = if (record.status == "PRESENT") Color(0xFFE8F5E9) else Color(0xFFFFEBEE)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .padding(16.dp)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(record.date, style = MaterialTheme.typography.titleMedium)
                                    Text("${record.startTime} - ${record.endTime}", style = MaterialTheme.typography.bodyMedium)
                                }
                                Text(
                                    text = strings.attendanceStatus(record.status),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = if (record.status == "PRESENT") PresentGreen else ErrorRed
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 二次确认：显示班级名与后果，可取消；提交中禁止重复点击和关闭
    if (showRemovalDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!removingClassroom) {
                    showRemovalDialog = false
                }
            },
            title = {
                Text(if (isTeacher) strings.deleteClassroomTitle else strings.leaveClassroomTitle)
            },
            text = {
                Column {
                    Text(
                        if (isTeacher) {
                            strings.deleteClassroomMessage.fill(classroom.name)
                        } else {
                            strings.leaveClassroomMessage.fill(classroom.name)
                        }
                    )
                    removalError?.let {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(it, color = ErrorRed)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { submitRemoval() }, enabled = !removingClassroom) {
                    Text(
                        if (removingClassroom) {
                            strings.submitting
                        } else if (isTeacher) {
                            strings.deleteClassroomConfirm
                        } else {
                            strings.leaveClassroomConfirm
                        },
                        color = ErrorRed
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRemovalDialog = false },
                    enabled = !removingClassroom
                ) {
                    Text(strings.cancel)
                }
            }
        )
    }
}
