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

            when {
                loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                error != null -> {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { reload++ }) { Text(strings.retry) }
                }
                items.isEmpty() -> Text(if (isTeacher) strings.noLeaves else strings.noLeaves)
                else -> items.forEach { item ->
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

            when {
                loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                error != null -> {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { reload++ }) { Text(strings.retry) }
                }
                appeals.isEmpty() -> Text(if (isTeacher) strings.noPendingAppeals else strings.noAppeals)
                else -> appeals.forEach { item ->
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
