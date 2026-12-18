package com.example.ble_app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ble_app.data.AttendanceSession
import com.example.ble_app.data.CheckInResult
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.Repository
import com.example.ble_app.data.StudentAttendanceHistoryRecord
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.attendanceStatus
import com.example.ble_app.i18n.checkInModeLabel
import com.example.ble_app.i18n.fill
import com.example.ble_app.i18n.sessionStatus
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch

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
    onOpenMembers: () -> Unit,
    onOpenTeacherStats: () -> Unit,
    onOpenStudentStats: () -> Unit,
    onOpenLeave: () -> Unit,
    onOpenAppeal: () -> Unit,
    onOpenRollCall: () -> Unit,
    onClassroomRemoved: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val user by Repository.currentUser.collectAsState()
    val classrooms by Repository.classrooms.collectAsState()
    val currentClassroom = classrooms.firstOrNull { it.classId == classroom.classId } ?: classroom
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
    var codeInput by remember { mutableStateOf("") }
    var cameraDenied by remember { mutableStateOf(false) }
    var showRemovalDialog by remember { mutableStateOf(false) }
    var removingClassroom by remember { mutableStateOf(false) }
    var removalError by remember { mutableStateOf<String?>(null) }

    // 班级设置
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf(currentClassroom.name) }
    var showResetCodeDialog by remember { mutableStateOf(false) }
    var settingsBusy by remember { mutableStateOf(false) }
    var settingsError by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    fun refreshData() {
        val requestId = requestSequence + 1
        requestSequence = requestId
        loadingData = true
        loadError = null
        scope.launch {
            try {
                val data = Repository.getSessionsForClassroom(currentClassroom.classId)
                if (requestId == requestSequence) sessions = data
                if (!isTeacher) {
                    val history = Repository.getStudentAttendanceHistory(currentClassroom.classId)
                    if (requestId == requestSequence) studentHistory = history
                }
            } catch (e: Exception) {
                if (requestId == requestSequence) loadError = e.message ?: strings.loadRecordsFailed
            } finally {
                if (requestId == requestSequence) loadingData = false
            }
        }
    }

    fun submitCheckIn(code: String? = null, qrToken: String? = null, mode: String = "NORMAL") {
        if (checkInState == CheckInState.SUBMITTING) return
        checkInState = CheckInState.SUBMITTING
        checkInMessage = null
        scope.launch {
            when (val result = Repository.checkIn(currentClassroom.classId, code, qrToken)) {
                is CheckInResult.Success -> {
                    checkInState = CheckInState.SUCCESS
                    checkInMessage = "${strings.statusSuccess} ${strings.attendanceStatus(result.record.status)}"
                    codeInput = ""
                    refreshData()
                }
                CheckInResult.NoActiveSession -> {
                    checkInState = CheckInState.NO_SESSION
                    checkInMessage = strings.checkInNoSession
                }
                is CheckInResult.InvalidCredential -> {
                    checkInState = CheckInState.ERROR
                    checkInMessage = strings.invalidCodeOrQr
                }
                is CheckInResult.Failure -> {
                    checkInState = CheckInState.ERROR
                    checkInMessage = result.message
                }
                is CheckInResult.Blocked -> {
                    checkInState = CheckInState.ERROR
                    checkInMessage = if (result.reason == "LEAVE") strings.checkInBlockedLeave else strings.checkInBlockedAdjusted
                    refreshData()
                }
            }
        }
    }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            val token = if (contents.contains(":")) contents.substringAfterLast(":") else contents
            submitCheckIn(qrToken = token, mode = "QR")
        }
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraDenied = false
            val options = ScanOptions().apply {
                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                setBeepEnabled(false)
                setOrientationLocked(true)
                setPrompt(strings.scanQr)
            }
            scanLauncher.launch(options)
        } else {
            cameraDenied = true
        }
    }

    val isForeground = rememberIsForeground()
    LaunchedEffect(currentClassroom.classId, isForeground) {
        if (isForeground) refreshData()
    }

    fun stopSession(sessionId: Int) {
        if (stopping) return
        stopping = true
        stopError = null
        scope.launch {
            try {
                val stopped = Repository.stopAttendanceSession(sessionId)
                sessions = sessions.map { if (it.sessionId == stopped.sessionId) stopped else it }
                refreshData()
            } catch (e: Exception) {
                stopError = e.message ?: strings.stopSessionFailed
            } finally {
                stopping = false
            }
        }
    }

    fun submitRemoval() {
        if (removingClassroom) return
        removingClassroom = true
        removalError = null
        scope.launch {
            try {
                if (isTeacher) Repository.deleteClassroom(currentClassroom.classId)
                else Repository.leaveClassroom(currentClassroom.classId)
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
    val initialLoading = loadingData && sessions.isEmpty() && studentHistory.isEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(currentClassroom.name) },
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
                Text(strings.classroomCode.fill(currentClassroom.code), style = MaterialTheme.typography.headlineSmall)
                Spacer(modifier = Modifier.height(4.dp))
                Text(strings.classroomIdLine.fill(currentClassroom.classId), style = MaterialTheme.typography.bodyMedium)
                Text(strings.memberCount.fill(currentClassroom.memberCount ?: 0), style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    if (currentClassroom.joinOpen == false) strings.joinOpenOff else strings.joinOpenOn,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (currentClassroom.joinOpen == false) ErrorRed else PresentGreen
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))
                if (isTeacher) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { renameInput = currentClassroom.name; settingsError = null; showRenameDialog = true },
                            modifier = Modifier.weight(1f)
                        ) { Text(strings.renameClassroom) }
                        OutlinedButton(
                            onClick = { settingsError = null; showResetCodeDialog = true },
                            modifier = Modifier.weight(1f)
                        ) { Text(strings.resetClassCode) }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.joinOpenLabel, style = MaterialTheme.typography.bodyMedium)
                            Text(strings.classSettings, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = currentClassroom.joinOpen != false,
                            enabled = !settingsBusy,
                            onCheckedChange = { open ->
                                if (!settingsBusy) {
                                    settingsBusy = true
                                    settingsError = null
                                    scope.launch {
                                        try {
                                            Repository.updateJoinOpen(currentClassroom.classId, open)
                                        } catch (e: Exception) {
                                            settingsError = e.message ?: strings.actionFailed
                                        } finally {
                                            settingsBusy = false
                                        }
                                    }
                                }
                            }
                        )
                    }
                    settingsError?.let { Text(it, color = ErrorRed, style = MaterialTheme.typography.bodySmall) }
                } else {
                    OutlinedButton(
                        onClick = {
                            removalError = null
                            showRemovalDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed)
                    ) { Text(strings.leaveClassroom) }
                }
            }

            if (isTeacher) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onOpenMembers, modifier = Modifier.weight(1f)) { Text(strings.members) }
                        OutlinedButton(onClick = onOpenTeacherStats, modifier = Modifier.weight(1f)) { Text(strings.classStats) }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onOpenLeave, modifier = Modifier.weight(1f)) { Text(strings.leaveApproval) }
                        OutlinedButton(onClick = onOpenAppeal, modifier = Modifier.weight(1f)) { Text(strings.appealCenter) }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenRollCall, modifier = Modifier.fillMaxWidth()) {
                        Text(strings.randomRollCall)
                    }
                }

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
                        Text(strings.loadRecordsFailed, color = ErrorRed)
                        TextButton(onClick = { refreshData() }) { Text(strings.retry) }
                    } else if (activeSession != null) {
                        Text(
                            strings.sessionLive.fill(activeSession.startTime, activeSession.endTime),
                            color = PresentGreen,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "${strings.checkInMode}: ${strings.checkInModeLabel(activeSession.checkInMode)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { stopSession(activeSession.sessionId) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !stopping,
                            colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                        ) { Text(strings.stopSession) }
                    } else {
                        Text(strings.noActiveSession, style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(onClick = onStartSessionClick, modifier = Modifier.fillMaxWidth()) {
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
                        TextButton(onClick = { refreshData() }, enabled = !loadingData) { Text(strings.refresh) }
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
                        TextButton(onClick = { refreshData() }) { Text(strings.retry) }
                    }
                } else if (sessions.isEmpty()) {
                    item { Text(strings.noSessions, style = MaterialTheme.typography.bodyMedium) }
                } else {
                    items(sessions, key = { it.sessionId }) { session ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isTeacher) Modifier.clickable { onSessionClick(session.sessionId) }
                                    else Modifier
                                )
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(strings.dateLine.fill(session.date), style = MaterialTheme.typography.titleMedium)
                                Text(strings.timeLine.fill(session.startTime, session.endTime), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${strings.checkInModeLabel(session.checkInMode)} | ${strings.sessionStatus(session.status)}" +
                                        if (isTeacher) " | ${strings.classStats} →" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sessionStatusColor(session.status)
                                )
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            removalError = null
                            showRemovalDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed)
                    ) { Text(strings.deleteClassroom) }
                }
            } else {
                // ===== 学生视图 =====
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onOpenStudentStats, modifier = Modifier.weight(1f)) {
                            Text(strings.personalStats)
                        }
                        OutlinedButton(onClick = onOpenLeave, modifier = Modifier.weight(1f)) {
                            Text(strings.leaveRequest)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenAppeal, modifier = Modifier.fillMaxWidth()) {
                        Text(strings.appeal)
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.attendanceCheck, style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { refreshData() }, enabled = !loadingData) { Text(strings.refresh) }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val session = activeSession
                    if (session == null) {
                        Text(strings.noActiveSession, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(
                            "${strings.sessionLive.fill(session.startTime, session.endTime)}",
                            color = PresentGreen,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text("${strings.checkInMode}: ${strings.checkInModeLabel(session.checkInMode)}",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(modifier = Modifier.height(8.dp))
                        when (session.checkInMode) {
                            "CODE" -> {
                                Text(strings.sessionCodeHint, style = MaterialTheme.typography.bodySmall)
                                OutlinedTextField(
                                    value = codeInput,
                                    onValueChange = { codeInput = it.filter { c -> c.isDigit() }.take(6) },
                                    label = { Text(strings.enterCode) },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = checkInState != CheckInState.SUBMITTING,
                                    singleLine = true
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = { submitCheckIn(code = codeInput.trim(), mode = "CODE") },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = checkInState != CheckInState.SUBMITTING && codeInput.isNotBlank()
                                ) {
                                    Text(if (checkInState == CheckInState.SUBMITTING) strings.checkInSending else strings.verifyAndCheckIn)
                                }
                            }
                            "QR" -> {
                                Button(
                                    onClick = {
                                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                                            == PackageManager.PERMISSION_GRANTED
                                        ) {
                                            cameraDenied = false
                                            val options = ScanOptions().apply {
                                                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                                setBeepEnabled(false)
                                                setOrientationLocked(true)
                                                setPrompt(strings.scanQr)
                                            }
                                            scanLauncher.launch(options)
                                        } else {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = checkInState != CheckInState.SUBMITTING
                                ) {
                                    Text(if (checkInState == CheckInState.SUBMITTING) strings.checkInSending else strings.scanQr)
                                }
                                if (cameraDenied) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(strings.cameraPermissionDenied, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }) {
                                        Text(strings.grantCamera)
                                    }
                                }
                            }
                            else -> {
                                Button(
                                    onClick = { submitCheckIn() },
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
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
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
                        TextButton(onClick = { refreshData() }) { Text(strings.retry) }
                    }
                } else if (studentHistory.isEmpty()) {
                    item { Text(strings.noHistory, style = MaterialTheme.typography.bodyMedium) }
                } else {
                    items(studentHistory, key = { it.sessionId }) { record ->
                        val bg = when (record.status) {
                            "PRESENT" -> Color(0xFFE8F5E9)
                            "LATE" -> Color(0xFFFFF3E0)
                            "LEAVE" -> Color(0xFFE3F2FD)
                            "PENDING" -> Color(0xFFFFF8E1)
                            else -> Color(0xFFFFEBEE)
                        }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = bg)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(record.date, style = MaterialTheme.typography.titleMedium)
                                    Text("${record.startTime} - ${record.endTime}", style = MaterialTheme.typography.bodyMedium)
                                }
                                Text(
                                    text = strings.attendanceStatus(record.status),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = when (record.status) {
                                        "PRESENT" -> PresentGreen
                                        "LATE" -> StatusOrange
                                        "LEAVE" -> Color(0xFF1565C0)
                                        "PENDING" -> StatusOrange
                                        else -> ErrorRed
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRemovalDialog) {
        AlertDialog(
            onDismissRequest = { if (!removingClassroom) showRemovalDialog = false },
            title = { Text(if (isTeacher) strings.deleteClassroomTitle else strings.leaveClassroomTitle) },
            text = {
                Column {
                    Text(
                        if (isTeacher) strings.deleteClassroomMessage.fill(currentClassroom.name)
                        else strings.leaveClassroomMessage.fill(currentClassroom.name)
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
                        if (removingClassroom) strings.submitting
                        else if (isTeacher) strings.deleteClassroomConfirm else strings.leaveClassroomConfirm,
                        color = ErrorRed
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemovalDialog = false }, enabled = !removingClassroom) {
                    Text(strings.cancel)
                }
            }
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { if (!settingsBusy) showRenameDialog = false },
            title = { Text(strings.renameClassroom) },
            text = {
                Column {
                    OutlinedTextField(
                        value = renameInput,
                        onValueChange = { renameInput = it },
                        label = { Text(strings.newName) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    settingsError?.let { Text(it, color = ErrorRed) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !settingsBusy,
                    onClick = {
                        if (renameInput.isBlank()) {
                            settingsError = strings.emptyName
                            return@TextButton
                        }
                        settingsBusy = true
                        settingsError = null
                        scope.launch {
                            try {
                                Repository.renameClassroom(currentClassroom.classId, renameInput.trim())
                                showRenameDialog = false
                                Repository.fetchClassrooms()
                            } catch (e: Exception) {
                                settingsError = e.message ?: strings.actionFailed
                            } finally {
                                settingsBusy = false
                            }
                        }
                    }
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }, enabled = !settingsBusy) { Text(strings.cancel) }
            }
        )
    }

    if (showResetCodeDialog) {
        AlertDialog(
            onDismissRequest = { if (!settingsBusy) showResetCodeDialog = false },
            title = { Text(strings.resetClassCodeTitle) },
            text = {
                Column {
                    Text(strings.resetClassCodeMessage)
                    settingsError?.let { Text(it, color = ErrorRed) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !settingsBusy,
                    onClick = {
                        settingsBusy = true
                        settingsError = null
                        scope.launch {
                            try {
                                Repository.resetClassCode(currentClassroom.classId)
                                showResetCodeDialog = false
                                Repository.fetchClassrooms()
                            } catch (e: Exception) {
                                settingsError = e.message ?: strings.actionFailed
                            } finally {
                                settingsBusy = false
                            }
                        }
                    }
                ) { Text(strings.resetClassCode, color = ErrorRed) }
            },
            dismissButton = {
                TextButton(onClick = { showResetCodeDialog = false }, enabled = !settingsBusy) { Text(strings.cancel) }
            }
        )
    }
}
