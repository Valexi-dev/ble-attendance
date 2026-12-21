// 文件作用：教师端实时看板页——轮询场次数据展示倒计时、签到进度、各状态人数、已签到/未签到名单、动态二维码与结束签到，并可手工更正状态、导出分享本场 Excel。
// 关联入口：MainActivity 中 Screen.LiveSession 渲染（仅教师可进入）；数据来源 Repository.getLiveSession / getQrCode / stopAttendanceSession / updateAttendanceManually / downloadSessionExport。
package com.example.ble_app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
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
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.LiveSession
import com.example.ble_app.data.LiveStudentEntry
import com.example.ble_app.data.QrInfo
import com.example.ble_app.data.Repository
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.attendanceStatus
import com.example.ble_app.i18n.checkInModeLabel
import com.example.ble_app.i18n.fill
import com.example.ble_app.i18n.sessionStatus
// sessionStatus 扩展函数用于本地化场次有效状态
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// 【答辩定位：实时看板】LiveSessionScreen：三类轮询协程——
// 1) 场次数据：前台且未结束时每 3 秒拉一次实时看板；
// 2) 本地倒计时：每秒把 localRemaining 减 1（基于服务端 remainingSeconds，避免本机时间误差）；
// 3) 动态二维码：仅 QR 模式且场次 ACTIVE 时按服务端 refreshAfterSeconds 周期刷新 token，后台或结束即停止。
// 另可展开学生条目手工改状态，底部复用 ExcelExportControls 导出/分享本场 Excel。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveSessionScreen(
    sessionId: Int,
    classroom: Classroom,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    val isForeground = rememberIsForeground()
    var live by remember { mutableStateOf<LiveSession?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var showChecked by remember { mutableStateOf(true) }
    var stopping by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var expandedStudentId by remember { mutableStateOf<Int?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var qr by remember { mutableStateOf<QrInfo?>(null) }
    var qrError by remember { mutableStateOf<String?>(null) }
    var qrSeconds by remember { mutableStateOf(15) }

// refreshOnce：手动刷新一次实时看板数据（顶部刷新按钮/重试/结束签到后调用）。
    fun refreshOnce() {
        scope.launch {
            try {
                live = Repository.getLiveSession(sessionId)
                error = null
                loading = false
            } catch (e: Exception) {
                error = e.message ?: strings.liveLoadFailed
                loading = false
            }
        }
    }

// sessionEnded：status 为 INACTIVE 视为场次已结束，停止轮询与倒计时。
    val sessionEnded = live?.status == "INACTIVE"
    // 约 3 秒轮询：仅在前台且场次未结束时请求；切后台/锁屏停止，返回前台恢复，离开页面或结束自动取消
    LaunchedEffect(sessionId, isForeground, sessionEnded) {
        if (!isForeground || sessionEnded) return@LaunchedEffect
        while (isActive) {
            try {
                live = Repository.getLiveSession(sessionId)
                error = null
                loading = false
            } catch (e: Exception) {
                if (live == null) error = e.message ?: strings.liveLoadFailed
                loading = false
            }
            if (live?.status == "INACTIVE") return@LaunchedEffect
            delay(3000)
        }
    }

// 本地倒计时：服务端每次返回 remainingSeconds 时重置，前台每秒递减到 0。
    var localRemaining by remember { mutableStateOf(0L) }
    LaunchedEffect(live?.remainingSeconds, live?.sessionId, isForeground, sessionEnded) {
        localRemaining = live?.remainingSeconds ?: 0L
        if (!isForeground || sessionEnded) return@LaunchedEffect
        while (localRemaining > 0) {
            delay(1000)
            localRemaining = (localRemaining - 1).coerceAtLeast(0)
        }
    }

// 动态二维码轮询：仅 checkInMode==QR 且 status==ACTIVE 且应用在前台时运行；
// 每轮请求 Repository.getQrCode（GET .../qr）得到 payload 与 refreshAfterSeconds，每秒递减 qrSeconds 显示刷新倒计时；出错提示并 3 秒后重试；非激活状态清空二维码。
    val isQrActive = live?.checkInMode == "QR" && live?.status == "ACTIVE"
    LaunchedEffect(isQrActive, sessionId, isForeground) {
        if (!isQrActive || !isForeground) {
            if (!isQrActive) qr = null
            return@LaunchedEffect
        }
        while (isActive) {
            try {
                val info = Repository.getQrCode(sessionId)
                qr = info
                qrError = null
                qrSeconds = info.refreshAfterSeconds
                repeat(info.refreshAfterSeconds) {
                    if (!isActive) return@LaunchedEffect
                    delay(1000)
                    qrSeconds = (qrSeconds - 1).coerceAtLeast(0)
                }
            } catch (e: Exception) {
                qrError = e.message ?: strings.actionFailed
                delay(3000)
            }
        }
    }

// 签到进度条：已签到人数 / 总人数，用 animateFloatAsState 平滑过渡。
    val checkedCount = live?.checkedIn?.size ?: 0
    val total = live?.totalMembers ?: 0
    val targetProgress = if (total > 0) checkedCount.toFloat() / total else 0f
    val animatedProgress by animateFloatAsState(targetValue = targetProgress.coerceIn(0f, 1f), label = "live-progress")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${strings.liveBoard} · ${classroom.name}") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                },
                actions = {
                    TextButton(onClick = { refreshOnce() }) { Text(strings.refresh) }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).padding(16.dp).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
// 加载中 / 首次加载失败两个占位项；之后是看板主卡片、二维码卡片、最新签到、名单切换、名单条目与导出区。
            if (loading && live == null) {
                item {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            if (error != null && live == null) {
                item {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { refreshOnce() }) { Text(strings.retry) }
                }
            }
// 看板主卡片：场次日期时间、签到模式与场次状态、倒计时或已结束提示、签到进度条、各状态人数统计；
// CODE 模式且未结束时显示数字口令；ACTIVE/SCHEDULED 状态显示红色“结束签到”按钮。
            live?.let { data ->
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${data.date} ${data.startTime}-${data.endTime}", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${strings.checkInMode}: ${strings.checkInModeLabel(data.checkInMode)} | ${strings.sessionStatus(data.status)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (data.status == "ACTIVE") {
                                Text(strings.liveCountdown.fill(localRemaining), style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary)
                            } else if (data.status == "INACTIVE") {
                                Text(strings.endedReport, style = MaterialTheme.typography.titleLarge)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                                        .height(10.dp)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                            Text("${strings.checkedInList}: $checkedCount / $total", style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("${strings.present} ${data.presentCount}")
                                Text("${strings.late} ${data.lateCount}")
                                Text("${strings.leave} ${data.leaveCount}")
                                Text("${strings.absent} ${data.absentCount}")
                                Text("${strings.pending} ${data.pendingCount}")
                            }
                            if (data.checkInMode == "CODE" && data.status != "INACTIVE") {
                                Text(strings.sessionCode.fill(data.checkInCode ?: "-"),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.primary)
                            }
// 【答辩定位：发起签到】结束签到按钮 onClick：调 Repository.stopAttendanceSession（POST .../stop，body 带当前教师 id）-> 成功后 refreshOnce 刷新；失败显示 actionError。
                            if (data.status == "ACTIVE" || data.status == "SCHEDULED") {
                                Button(
                                    onClick = {
                                        if (stopping) return@Button
                                        stopping = true
                                        actionError = null
                                        scope.launch {
                                            try {
                                                Repository.stopAttendanceSession(sessionId)
                                                refreshOnce()
                                            } catch (e: Exception) {
                                                actionError = e.message ?: strings.stopSessionFailed
                                            } finally {
                                                stopping = false
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !stopping,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text(strings.stopSession)
                                }
                            }
                            actionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }

// 动态二维码卡片：仅 QR 模式且 ACTIVE 时显示；用 QrCodeImage 绘制 qr.payload，显示刷新提示与剩余秒数，未取到时显示进度圈，出错显示 qrError。
                if (data.checkInMode == "QR" && data.status == "ACTIVE") {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(strings.showQr, style = MaterialTheme.typography.titleMedium)
                                val info = qr
                                if (info != null) {
                                    QrCodeImage(content = info.payload, modifier = Modifier.size(240.dp))
                                    Text(strings.qrRefreshHint, style = MaterialTheme.typography.bodySmall)
                                    Text("${qrSeconds}s", style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary)
                                } else {
                                    CircularProgressIndicator()
                                }
                                qrError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }

// 最新签到列表：显示最近签到学生的姓名、学号与首次签到时间（截取 T 后 8 位）。
                item {
                    Text(strings.latestCheckIns, style = MaterialTheme.typography.titleMedium)
                    if (data.latestCheckIns.isEmpty()) {
                        Text(strings.noCheckIns, style = MaterialTheme.typography.bodySmall)
                    } else {
                        data.latestCheckIns.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(displayName(entry.name, entry.email ?: ""), style = MaterialTheme.typography.bodyMedium)
                                Text("${entry.studentNo ?: ""} ${entry.firstCheckInAt?.substringAfter("T")?.take(8) ?: ""}",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

// 已签到/未签到名单切换按钮：showChecked 控制下方展示哪一份名单。
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { showChecked = true }, modifier = Modifier.weight(1f)) {
                            Text("${strings.checkedInList} (${data.checkedIn.size})")
                        }
                        OutlinedButton(onClick = { showChecked = false }, modifier = Modifier.weight(1f)) {
                            Text("${strings.notCheckedInList} (${data.notCheckedIn.size})")
                        }
                    }
                }

// 名单列表：为空显示提示；否则渲染 LiveEntryCard，点击展开可手工把该生状态改为 PRESENT/LATE/LEAVE/ABSENT，
// onCorrect 调用 Repository.updateAttendanceManually 后收起并 refreshOnce 刷新。
                val entries = if (showChecked) data.checkedIn else data.notCheckedIn
                if (entries.isEmpty()) {
                    item {
                        Text(if (showChecked) strings.noCheckIns else strings.notCheckedInList,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    items(entries, key = { it.studentId }) { entry ->
                        LiveEntryCard(
                            entry = entry,
                            expanded = expandedStudentId == entry.studentId,
                            onToggle = {
                                expandedStudentId = if (expandedStudentId == entry.studentId) null else entry.studentId
                            },
                            onCorrect = { status ->
                                actionError = null
                                scope.launch {
                                    try {
                                        Repository.updateAttendanceManually(sessionId, entry.studentId, status)
                                        expandedStudentId = null
                                        refreshOnce()
                                    } catch (e: Exception) {
                                        actionError = e.message ?: strings.actionFailed
                                    }
                                }
                            }
                        )
                    }
                }

// 【答辩定位：Excel保存】【答辩定位：Excel分享】导出区：ExcelExportControls 传入 loadFile = Repository.downloadSessionExport(sessionId)，同一份服务端字节可选择保存到手机或分享；错误显示在 exportError。
                item {
                    HorizontalDivider()
                    Text(strings.exportSession, style = MaterialTheme.typography.titleMedium)
                    ExcelExportControls(
                        loadFile = { Repository.downloadSessionExport(sessionId) },
                        onError = { exportError = it }
                    )
                    exportError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

// LiveEntryCard：名单中的单个学生卡片；显示姓名、学号、邮箱与按状态着色的考勤状态（pending 时显示待定）；展开后显示四个手工更正状态按钮。
@Composable
private fun LiveEntryCard(
    entry: LiveStudentEntry,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCorrect: (String) -> Unit
) {
    val strings = LocalStrings.current
    Card(modifier = Modifier.fillMaxWidth().clickable { onToggle() }) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(displayName(entry.name, entry.email ?: ""), style = MaterialTheme.typography.bodyLarge)
                    Text("${strings.studentNoLabel}: ${entry.studentNo ?: "-"}  ${entry.email ?: ""}",
                        style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    if (entry.pending) strings.statusPending else strings.attendanceStatus(entry.status),
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (entry.status) {
                        "PRESENT" -> Color(0xFF2E7D32)
                        "LATE" -> Color(0xFFEF6C00)
                        "LEAVE" -> Color(0xFF1565C0)
                        else -> Color(0xFFC62828)
                    }
                )
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("PRESENT" to strings.present, "LATE" to strings.late,
                        "LEAVE" to strings.leave, "ABSENT" to strings.absent).forEach { (status, label) ->
                        TextButton(onClick = { onCorrect(status) }, modifier = Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
