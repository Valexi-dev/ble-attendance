package com.example.ble_app.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.AttendanceSession
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.Repository
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.fill
import kotlinx.coroutines.launch
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttendanceSessionConfigScreen(
    classroom: Classroom,
    onSessionCreated: (AttendanceSession) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val calendar = Calendar.getInstance()
    val scope = rememberCoroutineScope()

    var date by remember { mutableStateOf("") }
    var startTime by remember { mutableStateOf("") }
    var endTime by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("NORMAL") }
    var code by remember { mutableStateOf("") }
    var allowEarly by remember { mutableStateOf("0") }
    var lateThreshold by remember { mutableStateOf("0") }
    var allowMakeup by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val y = calendar.get(Calendar.YEAR)
        val m = calendar.get(Calendar.MONTH) + 1
        val d = calendar.get(Calendar.DAY_OF_MONTH)
        date = String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
        val h = calendar.get(Calendar.HOUR_OF_DAY)
        val min = calendar.get(Calendar.MINUTE)
        startTime = String.format(Locale.US, "%02d:%02d", h, min)
        // 默认 45 分钟时长（跨小时也能正确进位）
        val endCal = calendar.clone() as Calendar
        endCal.add(Calendar.MINUTE, 45)
        endTime = String.format(Locale.US, "%02d:%02d", endCal.get(Calendar.HOUR_OF_DAY), endCal.get(Calendar.MINUTE))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.startSessionTitle.fill(classroom.name)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(strings.configSession, style = MaterialTheme.typography.titleLarge)

            OutlinedButton(
                onClick = {
                    val y = calendar.get(Calendar.YEAR)
                    val m = calendar.get(Calendar.MONTH)
                    val d = calendar.get(Calendar.DAY_OF_MONTH)
                    DatePickerDialog(context, { _, year, monthOfYear, dayOfMonth ->
                        date = String.format(Locale.US, "%04d-%02d-%02d", year, monthOfYear + 1, dayOfMonth)
                    }, y, m, d).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("${strings.dateLabel}: $date") }

            OutlinedButton(
                onClick = {
                    val h = calendar.get(Calendar.HOUR_OF_DAY)
                    val min = calendar.get(Calendar.MINUTE)
                    TimePickerDialog(context, { _, hourOfDay, minute ->
                        startTime = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
                    }, h, min, true).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("${strings.startTimeLabel}: $startTime") }

            OutlinedButton(
                onClick = {
                    val h = calendar.get(Calendar.HOUR_OF_DAY)
                    val min = calendar.get(Calendar.MINUTE)
                    TimePickerDialog(context, { _, hourOfDay, minute ->
                        endTime = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
                    }, (h + 1) % 24, min, true).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("${strings.endTimeLabel}: $endTime") }

            Text(strings.checkInMode, style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("NORMAL" to strings.modeNormal, "CODE" to strings.modeCode, "QR" to strings.modeQr)
                    .forEach { (value, label) ->
                        if (mode == value) {
                            Button(onClick = { mode = value }, modifier = Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            OutlinedButton(onClick = { mode = value }, modifier = Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
            }

            if (mode == "CODE") {
                OutlinedTextField(
                    value = code,
                    onValueChange = { input -> code = input.filter { it.isDigit() }.take(6) },
                    label = { Text("${strings.enterCode} (4 / 6)") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !loading,
                    singleLine = true
                )
            }

            OutlinedTextField(
                value = allowEarly,
                onValueChange = { allowEarly = it.filter { c -> c.isDigit() }.take(3) },
                label = { Text(strings.allowEarlyMinutes) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !loading,
                singleLine = true
            )
            OutlinedTextField(
                value = lateThreshold,
                onValueChange = { lateThreshold = it.filter { c -> c.isDigit() }.take(3) },
                label = { Text(strings.lateThresholdMinutes) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !loading,
                singleLine = true
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = allowMakeup, onCheckedChange = { allowMakeup = it }, enabled = !loading)
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.allowMakeup)
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            if (loading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            } else {
                Button(
                    onClick = {
                        if (startTime >= endTime) {
                            error = strings.timeValidation
                            return@Button
                        }
                        val early = allowEarly.toIntOrNull() ?: 0
                        val late = lateThreshold.toIntOrNull() ?: 0
                        if (early !in 0..240 || late !in 0..240) {
                            error = strings.actionFailed
                            return@Button
                        }
                        if (mode == "CODE" && code.isNotEmpty() && !Regex("[0-9]{4}|[0-9]{6}").matches(code)) {
                            error = strings.invalidCode
                            return@Button
                        }
                        loading = true
                        error = null
                        scope.launch {
                            try {
                                val session = Repository.createAttendanceSession(
                                    classId = classroom.classId,
                                    date = date,
                                    startTime = startTime,
                                    endTime = endTime,
                                    mode = mode,
                                    code = if (mode == "CODE" && code.isNotBlank()) code else null,
                                    allowEarlyMinutes = early,
                                    lateThresholdMinutes = late,
                                    allowMakeup = allowMakeup
                                )
                                onSessionCreated(session)
                            } catch (e: Exception) {
                                error = e.message ?: strings.createSessionFailed
                            } finally {
                                loading = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(strings.startAttendance) }
            }
        }
    }
}
