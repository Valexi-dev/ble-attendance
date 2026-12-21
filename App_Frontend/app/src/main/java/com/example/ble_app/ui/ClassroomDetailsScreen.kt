// 文件作用：班级详情页——教师端可管理班级（改名/重置邀请码/开关加入/删除）、发起或结束签到、进入成员/统计/请假/补签/随机点名/实时看板；
// 学生端可查看进行中场次并按 NORMAL/CODE/QR 三种模式签到、查看本人考勤历史、申请请假/补签、进入个人统计、退出班级。
// 关联入口：MainActivity 中 Screen.ClassroomDetails 渲染；数据来源 Repository.getSessionsForClassroom / getStudentAttendanceHistory / checkIn / stopAttendanceSession / 班级设置接口。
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

// 学生签到页面状态：IDLE 未提交、SUBMITTING 提交中、SUCCESS 成功、NO_SESSION 当前无进行中场次、ERROR 失败。
private enum class CheckInState { IDLE, SUBMITTING, SUCCESS, NO_SESSION, ERROR }

// 状态颜色与场次状态着色函数（ACTIVE 绿、SCHEDULED 橙、其余灰）。
private val PresentGreen = Color(0xFF2E7D32)
private val StatusOrange = Color(0xFFE65100)
private val ErrorRed = Color(0xFFC62828)

private fun sessionStatusColor(status: String?): Color = when (status) {
    "ACTIVE" -> PresentGreen
    "SCHEDULED" -> StatusOrange
    else -> Color.Gray
}

// ClassroomDetailsScreen：根据 Repository.currentUser.role 区分教师/学生视图；currentClassroom 优先取 Repository.classrooms 中的最新数据（改名/成员数变化后自动更新）。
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

// 页面状态：场次列表、学生本人历史、加载/错误、requestSequence（防旧请求覆盖新结果）、结束签到状态、签到状态与口令输入、相机权限提示、移除班级弹窗状态。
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

// 班级设置状态：改名弹窗与输入、重置邀请码弹窗、设置请求中与错误。
    // 班级设置
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf(currentClassroom.name) }
    var showResetCodeDialog by remember { mutableStateOf(false) }
    var settingsBusy by remember { mutableStateOf(false) }
    var settingsError by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

// refreshData：拉取班级全部场次；学生额外拉取本人考勤历史。用 requestSequence 丢弃过期响应，避免快速刷新时旧结果覆盖新结果。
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

// 【答辩定位：学生签到】submitCheckIn：学生签到核心方法。调 Repository.checkIn（POST api/classes/{classId}/attendance/check-in），按 CheckInResult 分支：
// Success -> 显示成功并清空口令、刷新历史；NoActiveSession -> 提示无进行中场次；InvalidCredential -> 提示口令/二维码无效；
// Failure -> 显示失败消息；Blocked -> 区分请假覆盖 LEAVE 与人工更正 ADJUSTED 并刷新数据。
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

// 【答辩定位：学生签到】扫码结果回调：教师端二维码 payload 由 AttendanceService.issueQr 生成，格式为 "BLEATT:sessionId:token"；用 substringAfterLast(":") 取最后一个冒号后的 token 调用 submitCheckIn(qrToken=...)。
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            val token = if (contents.contains(":")) contents.substringAfterLast(":") else contents
            submitCheckIn(qrToken = token, mode = "QR")
        }
    }
// 相机权限回调：授权后打开 ZXing 扫码页（仅 QR_CODE、锁定方向），拒绝则显示权限提示。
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

// 页面回到前台（或班级变化）时刷新场次与历史，保证签到状态及时更新。
    val isForeground = rememberIsForeground()
    LaunchedEffect(currentClassroom.classId, isForeground) {
        if (isForeground) refreshData()
    }

// stopSession：教师结束指定场次（Repository.stopAttendanceSession），本地替换该场次并重新刷新数据。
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

// submitRemoval：教师删除班级（Repository.deleteClassroom）/ 学生退出班级（Repository.leaveClassroom）；成功后关闭弹窗并回调 onClassroomRemoved 回到首页。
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

// activeSession：多场重叠时取 sessionId 最大（最新发起）的 ACTIVE 场次，与后端学生签到规则保持一致。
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
// 班级头部信息：邀请码、班级 id、成员数、是否开放加入（关闭时红色提示）；下方按角色显示管理按钮或退出班级按钮。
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
// 教师班级设置：改名、重置邀请码两个按钮打开对应弹窗；“允许加入”开关直接调用 Repository.updateJoinOpen（PATCH .../settings）更新。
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
// 学生视图的“退出班级”按钮：打开确认弹窗（红色）。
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

// 教师功能入口：成员管理、班级统计、请假审批、补签审批中心、随机点名（分别回调 MainActivity 对应路由）。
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

// 教师签到控制区：加载中显示进度；加载失败且无缓存显示重试；有进行中场次时显示时间与模式并提供红色“结束签到”按钮；
// 无进行中场次时显示提示与“发起签到”按钮（回调 onStartSessionClick 进入配置页）。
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

// 历史场次标题与刷新按钮。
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

// 历史场次列表状态：加载中 / 失败可重试 / 空列表 / 场次卡片；教师点击卡片进入实时看板（onSessionClick），学生卡片不可点。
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

// 教师视图底部的“删除班级”按钮：打开危险操作确认弹窗。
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
// ===== 学生视图 ===== 顶部入口：个人统计、请假、补签。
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

// 学生签到区：无进行中场次时提示等待教师发起；有场次时按 checkInMode 渲染对应签到方式。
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
// 【答辩定位：学生签到】按签到模式渲染：CODE 为数字口令输入框（最多 6 位数字）+ 校验并签到按钮；
// QR 为扫码按钮（先检查/申请相机权限再启动扫码）；其他（NORMAL）为“立即签到”按钮。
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

// 签到结果卡片：成功显示绿色“已记录”与状态，失败显示红色错误，其他显示当前提示；submitting 时显示提交中文案。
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

// 学生本人考勤历史：按状态着色卡片展示每场日期、时间段与本地化状态。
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

// 移除班级确认弹窗（教师为永久删除、学生为退出班级）：确认调用 submitRemoval；失败在弹窗内显示 removalError。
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

// 改名弹窗：输入新名称保存，调 Repository.renameClassroom（PATCH api/classrooms/{id}）并 fetchClassrooms 刷新全局缓存。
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

// 重置邀请码弹窗：确认后调 Repository.resetClassCode（POST .../reset-code）并 fetchClassrooms 刷新。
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
