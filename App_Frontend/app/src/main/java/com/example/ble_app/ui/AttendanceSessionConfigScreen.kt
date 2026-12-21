// 文件作用：教师发起签到配置页——选择日期、起止时间、签到模式（普通/数字口令/动态二维码）、提前签到分钟数、迟到阈值、是否允许补签。
// 关联入口：MainActivity 中 Screen.AttendanceSessionConfig 渲染；提交调用 Repository.createAttendanceSession -> POST api/attendance/sessions。
// 【答辩定位：发起签到】发起签到配置页。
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

// AttendanceSessionConfigScreen：进入时用当前时间初始化日期、开始时间与 45 分钟后的结束时间；
// 模式为 CODE 时额外显示 4/6 位数字口令输入框；点击“开始签到”做本地校验后创建场次，成功回调 onSessionCreated。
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

// 初始化默认值：日期取今天，开始时间取当前 HH:mm，结束时间取当前时间加 45 分钟后的 HH:mm（只保留时分、日期不变；若跨天或开始>=结束，提交校验会拦截）。
    LaunchedEffect(Unit) {
        val y = calendar.get(Calendar.YEAR)
        val m = calendar.get(Calendar.MONTH) + 1
        val d = calendar.get(Calendar.DAY_OF_MONTH)
        date = String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
        val h = calendar.get(Calendar.HOUR_OF_DAY)
        val min = calendar.get(Calendar.MINUTE)
        startTime = String.format(Locale.US, "%02d:%02d", h, min)
        // 默认 45 分钟时长（跨小时也能正确进位）
        // 说明：只保留加 45 分钟后的时:分，日期仍为今天，不支持跨天场次；若开始>=结束会在提交时被校验拦截。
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

// 日期按钮：点击弹出系统 DatePickerDialog，选择后写回 YYYY-MM-DD 格式的 date。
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

// 开始/结束时间按钮：点击弹出系统 TimePickerDialog，选择后写回 HH:mm 格式。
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

// 签到模式三选一：NORMAL 普通点名、CODE 数字口令、QR 动态二维码；选中项用实心 Button，其余用 OutlinedButton。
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

// CODE 模式下的口令输入框：只保留数字且最多 6 位。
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

// 允许提前签到分钟数、迟到判定分钟数（数字输入最多 3 位）与是否允许补签开关。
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
// 【答辩定位：发起签到】开始签到按钮 onClick：校验开始时间早于结束时间、提前/迟到分钟数在 0..240、CODE 模式下手填口令须为 4 位或 6 位数字；
// 通过后调 Repository.createAttendanceSession（teacherId 取当前登录教师），成功回调 onSessionCreated 返回班级详情；失败显示错误。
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
