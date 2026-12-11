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
import com.example.ble_app.bluetooth.BleAdvertiser
import com.example.ble_app.bluetooth.BleScanner
import com.example.ble_app.data.AttendanceSession
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.NetworkConfig
import com.example.ble_app.data.Repository
import com.example.ble_app.data.StudentAttendanceHistoryRecord
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.attendanceStatus
import com.example.ble_app.i18n.fill
import com.example.ble_app.i18n.sessionStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

private enum class StudentScanStatus { INITIAL, SCANNING, BEACON, SUCCESS, FAILED }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassroomDetailsScreen(
    classroom: Classroom,
    initialActiveSessionId: Int? = null,
    bleAdvertiser: BleAdvertiser,
    bleScanner: BleScanner,
    onStartSessionClick: () -> Unit,
    onSessionClick: (Int) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    val user by Repository.currentUser.collectAsState()
    val isTeacher = user?.role == "TEACHER"

    // BLE States
    val isAdvertising by bleAdvertiser.isAdvertising.collectAsState()
    val isScanning by bleScanner.isScanning.collectAsState()
    val detected by bleScanner.detectedAttendance.collectAsState()
    val detectedSessionId by bleScanner.detectedSessionId.collectAsState()
    val debugInfo by bleScanner.debugInfo.collectAsState()
    val errorMsg by bleAdvertiser.errorMessage.collectAsState()

    // Backend session/history data lists
    var sessions by remember { mutableStateOf<List<AttendanceSession>>(emptyList()) }
    var studentHistory by remember { mutableStateOf<List<StudentAttendanceHistoryRecord>>(emptyList()) }
    var loadingData by remember { mutableStateOf(false) }
    var scanStatus by remember { mutableStateOf(StudentScanStatus.INITIAL) }
    var scanErrorMessage by remember { mutableStateOf<String?>(null) }
    var attendanceMarkedSuccess by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    fun refreshData() {
        loadingData = true
        scope.launch {
            try {
                if (isTeacher) {
                    sessions = Repository.getSessionsForClassroom(classroom.classId)
                } else {
                    studentHistory = Repository.getStudentAttendanceHistory(classroom.classId)
                }
            } catch (e: Exception) {
                // handle error smoothly
            } finally {
                loadingData = false
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshData()

        // Auto-start advertiser if teacher just configured a new session
        if (isTeacher && initialActiveSessionId != null) {
            val payload = "${NetworkConfig.BLE_PAYLOAD_PREFIX}$initialActiveSessionId"
            bleAdvertiser.startAdvertising(NetworkConfig.ATTENDANCE_SERVICE_UUID, payload)
        }
    }

    // Monitor for student BLE scanner target matching
    LaunchedEffect(detected, detectedSessionId) {
        if (!isTeacher && detected && detectedSessionId != null) {
            val targetSessionId = detectedSessionId!!
            bleScanner.stopScanning()
            scanStatus = StudentScanStatus.BEACON

            // Dummy face-verification delay layer
            delay(1500)

            try {
                Repository.markAttendance(targetSessionId)
                scanStatus = StudentScanStatus.SUCCESS
                attendanceMarkedSuccess = true
                refreshData()
            } catch (e: Exception) {
                scanErrorMessage = e.message
                scanStatus = StudentScanStatus.FAILED
            }
        }
    }

    // Coroutine to automatically stop teacher BLE advertiser at session end time
    LaunchedEffect(isAdvertising, sessions, initialActiveSessionId) {
        if (isTeacher && isAdvertising) {
            val currentActiveId = initialActiveSessionId ?: sessions.firstOrNull()?.sessionId
            val activeSession = sessions.find { it.sessionId == currentActiveId } ?: sessions.firstOrNull()
            if (activeSession != null) {
                scope.launch {
                    while (bleAdvertiser.isAdvertising.value) {
                        try {
                            val sdf = SimpleDateFormat("HH:mm", Locale.US)
                            val nowStr = sdf.format(Date())
                            if (nowStr >= activeSession.endTime) {
                                bleAdvertiser.stopAdvertising()
                                break
                            }
                        } catch (e: Exception) {
                            // ignore errors in time check
                        }
                        delay(30000) // check every 30 seconds
                    }
                }
            }
        }
    }

    val statusMessage = when (scanStatus) {
        StudentScanStatus.INITIAL -> strings.statusInitial
        StudentScanStatus.SCANNING -> strings.statusScanning
        StudentScanStatus.BEACON -> strings.statusBeacon
        StudentScanStatus.SUCCESS -> strings.statusSuccess
        StudentScanStatus.FAILED -> scanErrorMessage ?: strings.statusFailed
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(classroom.name) },
                navigationIcon = {
                    IconButton(onClick = {
                        bleAdvertiser.stopAdvertising()
                        bleScanner.stopScanning()
                        onBack()
                    }) {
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
            }

            if (isTeacher) {
                item {
                    Text(strings.attendanceControl, style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(8.dp))

                    if (isAdvertising) {
                        Button(
                            onClick = { bleAdvertiser.stopAdvertising() },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                        ) {
                            Text(strings.stopAdvertising)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(strings.bleActive, color = Color(0xFF2E7D32), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            strings.payload.fill(
                                "${NetworkConfig.BLE_PAYLOAD_PREFIX}${initialActiveSessionId ?: sessions.firstOrNull()?.sessionId ?: ""}"
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Button(
                            onClick = onStartSessionClick,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.startNewSession)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(strings.bleInactive, style = MaterialTheme.typography.bodyMedium)
                    }

                    errorMsg?.let { Text(it, color = Color.Red) }
                }

                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(strings.previousSessions, style = MaterialTheme.typography.titleMedium)
                    Text(strings.sessionHint, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (loadingData) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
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
                                    color = Color.Gray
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

                    if (isScanning) {
                        Button(
                            onClick = { bleScanner.stopScanning() },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                        ) {
                            Text(strings.stopScanning)
                        }
                    } else {
                        Button(
                            onClick = {
                                attendanceMarkedSuccess = false
                                scanErrorMessage = null
                                scanStatus = StudentScanStatus.SCANNING
                                bleScanner.startScanning(NetworkConfig.ATTENDANCE_SERVICE_UUID)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !attendanceMarkedSuccess
                        ) {
                            Text(strings.scanForAttendance)
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (attendanceMarkedSuccess) Color(0xFFE8F5E9) else Color(0xFFFFEBEE)
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            if (attendanceMarkedSuccess) {
                                Text(
                                    strings.recordedHeader,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color(0xFF2E7D32)
                                )
                                Text(statusMessage)
                            } else {
                                Text(
                                    strings.statusHeader,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color(0xFFC62828)
                                )
                                Text(statusMessage)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(strings.debugInfo.fill(debugInfo), style = MaterialTheme.typography.bodySmall)
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(strings.myHistory, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (loadingData) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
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
                                    color = if (record.status == "PRESENT") Color(0xFF2E7D32) else Color(0xFFC62828)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
