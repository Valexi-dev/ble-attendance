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

    var localRemaining by remember { mutableStateOf(0L) }
    LaunchedEffect(live?.remainingSeconds, live?.sessionId, isForeground, sessionEnded) {
        localRemaining = live?.remainingSeconds ?: 0L
        if (!isForeground || sessionEnded) return@LaunchedEffect
        while (localRemaining > 0) {
            delay(1000)
            localRemaining = (localRemaining - 1).coerceAtLeast(0)
        }
    }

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
