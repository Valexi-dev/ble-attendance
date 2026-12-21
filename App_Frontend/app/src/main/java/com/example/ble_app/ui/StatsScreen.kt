// 文件作用：统计页——教师端展示班级考勤总览（出勤率、环形图、趋势柱状图、学生排行、连续缺勤预警）并可导出班级 Excel；学生端展示个人出勤率、环形图与月历。
// 关联入口：MainActivity 中 Screen.TeacherStats / Screen.StudentStats 渲染（isTeacher 区分）；数据来源 Repository.getTeacherStats / getStudentStats / downloadClassExport。
package com.example.ble_app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ble_app.data.AbsenceWarning
import com.example.ble_app.data.CalendarDay
import com.example.ble_app.data.Classroom
import com.example.ble_app.data.DonutSegment
import com.example.ble_app.data.Repository
import com.example.ble_app.data.StudentRanking
import com.example.ble_app.data.StudentStats
import com.example.ble_app.data.TeacherStats
import com.example.ble_app.data.TrendPoint
import com.example.ble_app.i18n.LocalStrings
import com.example.ble_app.i18n.attendanceStatus
import com.example.ble_app.i18n.fill
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

// 图表配色与状态颜色映射：present 绿、late 橙、leave 蓝、absent 红、pending 灰；键同时兼容小写（图表段）与大写（考勤状态）。
private val ChartColors = mapOf(
    "present" to Color(0xFF2E7D32),
    "late" to Color(0xFFEF6C00),
    "leave" to Color(0xFF1565C0),
    "absent" to Color(0xFFC62828)
)

private fun segmentColor(key: String?): Color = when (key) {
    "PRESENT", "present" -> Color(0xFF2E7D32)
    "LATE", "late" -> Color(0xFFEF6C00)
    "LEAVE", "leave" -> Color(0xFF1565C0)
    "ABSENT", "absent" -> Color(0xFFC62828)
    "PENDING", "pending" -> Color(0xFF757575)
    else -> Color(0xFF9E9E9E)
}

// StatsScreen：教师端默认查询最近 30 天（fromDate/toDate），学生端默认当前月（month）；
// reloadToken 自增触发重新请求；界面顶部为筛选区，下方按 loading / error / 统计内容展示。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(classroom: Classroom, isTeacher: Boolean, onBack: () -> Unit) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var teacherStats by remember { mutableStateOf<TeacherStats?>(null) }
    var studentStats by remember { mutableStateOf<StudentStats?>(null) }
    var fromDate by remember { mutableStateOf(LocalDate.now().minusDays(29).toString()) }
    var toDate by remember { mutableStateOf(LocalDate.now().toString()) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var reloadToken by remember { mutableStateOf(0) }

// 【答辩定位：统计】load：教师调 Repository.getTeacherStats(classId, fromDate, toDate)（GET .../stats）；学生调 getStudentStats(classId, month)（GET .../attendance/me/stats）。
    fun load() {
        loading = true
        error = null
        scope.launch {
            try {
                if (isTeacher) {
                    teacherStats = Repository.getTeacherStats(classroom.classId, fromDate, toDate)
                } else {
                    studentStats = Repository.getStudentStats(classroom.classId, month.toString())
                }
            } catch (e: Exception) {
                error = e.message ?: strings.actionFailed
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(reloadToken) { load() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isTeacher) strings.classStats else strings.personalStats) },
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
            Text(classroom.name, style = MaterialTheme.typography.titleMedium)
// 教师筛选区：最近 7 天/30 天快捷按钮、自定义起止日期输入框与“应用”按钮（修改 fromDate/toDate 后点应用或快捷按钮都会 reloadToken++ 重新查询）。
            if (isTeacher) {
                Text(strings.dateRange, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val today = LocalDate.now()
                        fromDate = today.minusDays(6).toString()
                        toDate = today.toString()
                        reloadToken++
                    }) { Text(strings.last7Days) }
                    OutlinedButton(onClick = {
                        val today = LocalDate.now()
                        fromDate = today.minusDays(29).toString()
                        toDate = today.toString()
                        reloadToken++
                    }) { Text(strings.last30Days) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fromDate,
                        onValueChange = { fromDate = it },
                        label = { Text(strings.fromDate) },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = toDate,
                        onValueChange = { toDate = it },
                        label = { Text(strings.toDate) },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Button(onClick = { reloadToken++ }, modifier = Modifier.fillMaxWidth()) { Text(strings.apply) }
// 学生筛选区：上个月/下个月按钮切换 month（YearMonth），并立即重新查询。
            } else {
                Text(strings.month, style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { month = month.minusMonths(1); reloadToken++ }) { Text(strings.prevMonth) }
                    Text(month.toString(), style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = { month = month.plusMonths(1); reloadToken++ }) { Text(strings.nextMonth) }
                }
            }

// 状态区：加载中显示进度圈；出错显示错误与重试；成功后按角色渲染教师或学生统计内容。
            if (loading) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            if (error != null) {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { reloadToken++ }) { Text(strings.retry) }
            }
            if (!loading && error == null) {
                if (isTeacher) {
                    val stats = teacherStats
                    if (stats == null) {
                        Text(strings.noStats)
                    } else {
                        TeacherStatsContent(stats, classroom)
                    }
                } else {
                    val stats = studentStats
                    if (stats == null) {
                        Text(strings.noStats)
                    } else {
                        StudentStatsContent(stats)
                    }
                }
            }
        }
    }
}

// DonutChart：用 Canvas 绘制环形图；按各段 count 占比计算 sweepAngle 从 -90° 起顺时针绘制，中心画圆留空并显示中心文字；右侧为图例（标签、数量、百分比）。
@Composable
private fun DonutChart(segments: List<DonutSegment>, centerTop: String, centerBottom: String) {
    val total = segments.sumOf { it.count }
    val surface = MaterialTheme.colorScheme.surface
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(180.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(160.dp)) {
                if (total <= 0) {
                    drawArc(
                        color = Color(0xFFE0E0E0), startAngle = 0f, sweepAngle = 360f, useCenter = false,
                        topLeft = Offset(10f, 10f), size = Size(size.width - 20f, size.height - 20f),
                        style = Stroke(width = 26f)
                    )
                } else {
                    var start = -90f
                    segments.forEach { segment ->
                        if (segment.count > 0) {
                            val sweep = segment.count.toFloat() / total * 360f
                            drawArc(
                                color = ChartColors[segment.key] ?: segmentColor(segment.key),
                                startAngle = start,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = Offset(10f, 10f),
                                size = Size(size.width - 20f, size.height - 20f),
                                style = Stroke(width = 26f)
                            )
                            start += sweep
                        }
                    }
                }
                drawCircle(color = surface, radius = size.minDimension / 2f - 30f)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(centerTop, style = MaterialTheme.typography.titleLarge)
                Text(centerBottom, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            segments.forEach { segment ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(ChartColors[segment.key] ?: segmentColor(segment.key))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "${segment.label}: ${segment.count} (${String.format(java.util.Locale.US, "%.1f", segment.percent)}%)",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

// TrendChart：按天绘制出勤率柱状图（柱高 = attendanceRate/100 归一化），底部显示首尾日期。
@Composable
private fun TrendChart(trend: List<TrendPoint>) {
    if (trend.isEmpty()) return
    val primary = MaterialTheme.colorScheme.primary
    val grid = Color(0xFFE0E0E0)
    Column {
        Canvas(modifier = Modifier.fillMaxWidth().height(160.dp)) {
            val w = size.width
            val h = size.height
            drawLine(grid, Offset(0f, h), Offset(w, h), strokeWidth = 2f)
            drawLine(grid, Offset(0f, 0f), Offset(0f, h), strokeWidth = 2f)
            val count = trend.size
            val slot = w / count
            val barWidth = (slot * 0.7f).coerceAtLeast(1f)
            trend.forEachIndexed { index, point ->
                val fraction = (point.attendanceRate / 100.0).coerceIn(0.0, 1.0).toFloat()
                val barHeight = h * fraction
                val left = index * slot + (slot - barWidth) / 2f
                drawRect(
                    color = primary,
                    topLeft = Offset(left, h - barHeight),
                    size = Size(barWidth, barHeight)
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(trend.first().date.takeLast(5), style = MaterialTheme.typography.labelSmall)
            Text(trend.last().date.takeLast(5), style = MaterialTheme.typography.labelSmall)
        }
    }
}

// TeacherStatsContent：教师统计内容——成员数/已结束场次/待定数、出勤率与计算口径说明、环形图、趋势图、排行（非当前成员会标红提示）、缺勤预警；
// 【答辩定位：Excel保存】【答辩定位：Excel分享】底部 ExcelExportControls 使用 Repository.downloadClassExport(classId, stats.from, stats.to) 导出当前筛选区间，同一份字节可保存到手机或分享。
@Composable
private fun TeacherStatsContent(stats: TeacherStats, classroom: Classroom) {
    val strings = LocalStrings.current
    var exportError by remember { mutableStateOf<String?>(null) }
    Text("${strings.members}: ${stats.memberCount} | ${strings.endedReport}: ${stats.endedSessionCount} | ${strings.pending}: ${stats.totals.pending}",
        style = MaterialTheme.typography.bodyMedium)
    Text("${strings.attendanceRate}: ${String.format(java.util.Locale.US, "%.2f", stats.attendanceRate)}%",
        style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
    stats.rateBasis?.let { Text(strings.rateBasis.fill(it), style = MaterialTheme.typography.bodySmall) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(strings.trend, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            DonutChart(stats.donut, "${String.format(java.util.Locale.US, "%.1f", stats.attendanceRate)}%", strings.attendanceRate)
        }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(strings.trend, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            TrendChart(stats.trend)
        }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(strings.ranking, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            if (stats.ranking.isEmpty()) Text(strings.noStats)
            stats.ranking.forEachIndexed { index, item: StudentRanking ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${index + 1}. ${displayName(item.name, item.email ?: "")}",
                            style = MaterialTheme.typography.bodyMedium)
                        Text("${strings.studentNoLabel}: ${item.studentNo ?: "-"}  " +
                            "${strings.present}${item.present} ${strings.late}${item.late} ${strings.leave}${item.leave} ${strings.absent}${item.absent}",
                            style = MaterialTheme.typography.bodySmall)
                        if (!item.currentMember) {
                            Text(strings.notCurrentMember, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Text("${String.format(java.util.Locale.US, "%.1f", item.attendanceRate)}%",
                        style = MaterialTheme.typography.bodyMedium)
                }
                HorizontalDivider()
            }
        }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(strings.absenceWarnings, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            if (stats.absenceWarnings.isEmpty()) {
                Text(strings.noWarnings, style = MaterialTheme.typography.bodySmall)
            } else {
                stats.absenceWarnings.forEach { warning: AbsenceWarning ->
                    Text("${displayName(warning.name, warning.studentNo ?: "")} - " +
                        "${strings.absent} x${warning.consecutiveAbsent} (${warning.lastAbsentDate ?: ""})",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    Text(strings.exportClass, style = MaterialTheme.typography.titleMedium)
    ExcelExportControls(
        loadFile = { Repository.downloadClassExport(classroom.classId, stats.from, stats.to) },
        onError = { exportError = it }
    )
    exportError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

// StudentStatsContent：学生统计内容——出勤率、待定/已结束场次数、环形图（前端自行按四状态计数算百分比）与月历；
// 月历每 7 天一行，按状态着色背景并显示日期与状态文案，pending 显示待定。
@Composable
private fun StudentStatsContent(stats: StudentStats) {
    val strings = LocalStrings.current
    val counts = stats.counts
    val segments = listOf(
        DonutSegment("present", strings.present, counts.present, 0.0),
        DonutSegment("late", strings.late, counts.late, 0.0),
        DonutSegment("leave", strings.leave, counts.leave, 0.0),
        DonutSegment("absent", strings.absent, counts.absent, 0.0)
    )
    val denominator = counts.present + counts.late + counts.leave + counts.absent
    val withPercent = segments.map {
        it.copy(percent = if (denominator > 0) it.count * 100.0 / denominator else 0.0)
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("${strings.attendanceRate}: ${String.format(java.util.Locale.US, "%.2f", stats.attendanceRate)}%",
                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text("${strings.pending}: ${counts.pending} | ${strings.endedReport}: ${stats.endedSessions}",
                style = MaterialTheme.typography.bodySmall)
            stats.rateBasis?.let { Text(strings.rateBasis.fill(it), style = MaterialTheme.typography.bodySmall) }
            Spacer(modifier = Modifier.height(8.dp))
            DonutChart(withPercent, "${String.format(java.util.Locale.US, "%.1f", stats.attendanceRate)}%", strings.attendanceRate)
        }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(strings.calendar, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            val days: List<CalendarDay> = stats.calendar
            days.chunked(7).forEach { week ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        val dayNum = day.date.takeLast(2).trimStart('0')
                        val bg = if (day.status == "NONE" || day.status == null) Color.Transparent
                        else segmentColor(day.status).copy(alpha = 0.15f)
                        Column(
                            modifier = Modifier.weight(1f).padding(2.dp).background(bg).padding(2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(dayNum, style = MaterialTheme.typography.labelSmall)
                            if (day.status != "NONE" && day.status != null) {
                                Text(
                                    if (day.pending) strings.statusPending else strings.attendanceStatus(day.status),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = segmentColor(if (day.pending) "PENDING" else day.status),
                                    textAlign = TextAlign.Center
                                )
                            } else {
                                Text(" ", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    repeat(7 - week.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}
