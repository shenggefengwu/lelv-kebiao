package com.lelv.timetable.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lelv.timetable.core.timetable.Course
import com.lelv.timetable.core.timetable.CourseException
import com.lelv.timetable.core.timetable.CourseOccurrence
import com.lelv.timetable.core.timetable.TimetableData
import com.lelv.timetable.core.timetable.TimetableMath
import com.lelv.timetable.core.timetable.TimetableParser
import com.lelv.timetable.core.timetable.TimetablePeriod
import com.lelv.timetable.core.timetable.TimetablePeriods
import com.lelv.timetable.core.timetable.TimetableSemester
import com.lelv.timetable.core.timetable.TimetableWeeks
import com.lelv.timetable.ui.components.LyAlertDialog
import com.lelv.timetable.ui.components.LyHaptic
import com.lelv.timetable.ui.components.Os7Tag
import com.lelv.timetable.ui.components.pressScaleOnly
import com.lelv.timetable.ui.components.rememberLyHaptic
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/**
 * 乐律课表 · 全部弹窗。
 *
 * 与乐律管家课表模块同源，文字一律不设「固定行数 + 省略号」：
 * 标题、地点、备注等全部自动换行完整显示，避免长课程名 / 长教学楼名被截断。
 */

@Composable
fun CourseDetailDialog(
    occurrence: CourseOccurrence,
    periods: List<TimetablePeriod>,
    nowMillis: Long,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onStartClass: () -> Unit,
    onDelete: () -> Unit,
) {
    val course = occurrence.course
    val isNow = nowMillis in occurrence.startAtMillis until occurrence.endAtMillis
    val period = TimetableParser.periodLabel(course.startMinute, course.endMinute, periods)
    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(course.name.ifBlank { "未命名课程" }, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${TimetableMath.dayLabel(course.dayOfWeek)} ${course.startLabel}–${course.endLabel}" +
                        if (period != null) " · 第$period" else "",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                DetailLine("地点", course.location.ifBlank { "教室未填" })
                if (course.teacher.isNotBlank()) DetailLine("教师", course.teacher)
                DetailLine("教学周", TimetableWeeks.label(course.weeks))
                DetailLine("日期", "${occurrence.date.monthValue} 月 ${occurrence.date.dayOfMonth} 日")
                if (isNow) {
                    DetailLine("剩余", "${minutesBetween(nowMillis, occurrence.endAtMillis)} 分钟")
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onStartClass) {
                        Text(if (isNow) "进入上课模式" else "提前进入", fontSize = 12.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDelete) {
                        Text("删除", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onEdit) {
                Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(15.dp))
                Text("编辑", modifier = Modifier.padding(start = 4.dp))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
fun CourseEditorDialog(
    initial: Course,
    activeSemesterId: String,
    periods: List<TimetablePeriod>,
    onDismiss: () -> Unit,
    onSave: (Course) -> Unit,
) {
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var teacher by remember(initial.id) { mutableStateOf(initial.teacher) }
    var location by remember(initial.id) { mutableStateOf(initial.location) }
    var day by remember(initial.id) { mutableIntStateOf(initial.dayOfWeek.coerceIn(1, 7)) }
    var startText by remember(initial.id) { mutableStateOf(initial.startLabel) }
    var endText by remember(initial.id) { mutableStateOf(initial.endLabel) }
    var weeksText by remember(initial.id) {
        mutableStateOf(if (initial.weeks.isEmpty()) "每周" else TimetableWeeks.label(initial.weeks))
    }
    var error by remember(initial.id) { mutableStateOf<String?>(null) }
    // 快速从节次选择起止时间（弹窗里 HH:mm 手输容易错）。
    val normalizedPeriods = remember(periods) { TimetablePeriods.normalize(periods) }
    var pickerFor by remember(initial.id) { mutableStateOf<String?>(null) }
    val haptic = rememberLyHaptic()

    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.name.isBlank()) "新增课程" else "编辑课程") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 课程名允许换行（最多 3 行）完整显示：长课名在窄屏上不会只露出一截。
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.replace('\n', ' ') },
                    label = { Text("课程名") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startText,
                        onValueChange = { startText = it },
                        label = { Text("开始") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        trailingIcon = {
                            TextButton(onClick = { pickerFor = "start" }, contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) {
                                Text("选", fontSize = 10.sp)
                            }
                        },
                    )
                    OutlinedTextField(
                        value = endText,
                        onValueChange = { endText = it },
                        label = { Text("结束") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        trailingIcon = {
                            TextButton(onClick = { pickerFor = "end" }, contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) {
                                Text("选", fontSize = 10.sp)
                            }
                        },
                    )
                }
                if (pickerFor != null) {
                    Text(
                        if (pickerFor == "start") "选择开始节次" else "选择结束节次",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        normalizedPeriods.chunked(3).forEach { rowPeriods ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                rowPeriods.forEach { period ->
                                    val target = if (pickerFor == "start") period.startLabel else period.endLabel
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                                            .pressScaleOnly()
                                            .clickable {
                                                haptic(LyHaptic.Tap)
                                                if (pickerFor == "start") startText = target else endText = target
                                                pickerFor = null
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            "第${period.index}节 $target",
                                            fontSize = 9.5.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                repeat(3 - rowPeriods.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                Text("星期", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    (1..7).forEach { value ->
                        val selected = day == value
                        Box(
                            Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.38f),
                                )
                                .border(
                                    0.7.dp,
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.12f),
                                    RoundedCornerShape(9.dp),
                                )
                                .clickable {
                                    haptic(LyHaptic.Tap)
                                    day = value
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                TimetableMath.dayLabel(value).removePrefix("周"),
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                // 地点、教师同样允许两行完整显示，避免「同心楼502-计算机专业实验室」被横向截断。
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it.replace('\n', ' ') },
                    label = { Text("地点") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = teacher,
                    onValueChange = { teacher = it.replace('\n', ' ') },
                    label = { Text("教师") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = weeksText,
                    onValueChange = { weeksText = it },
                    label = { Text("教学周") },
                    supportingText = { Text("每周 / 单周 / 双周 / 1-16周 / 第1,2,3,4周", fontSize = 9.sp, lineHeight = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!error.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.ErrorOutline,
                            null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            error.orEmpty(),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val start = parseClock(startText)
                val end = parseClock(endText)
                when {
                    name.isBlank() -> error = "课程名不能为空"
                    start == null -> error = "开始时间格式应为 HH:mm"
                    end == null -> error = "结束时间格式应为 HH:mm"
                    end <= start -> error = "结束时间必须晚于开始时间"
                    else -> {
                        onSave(
                            initial.copy(
                                name = name.trim(),
                                teacher = teacher.trim(),
                                location = location.trim(),
                                dayOfWeek = day,
                                startMinute = start,
                                endMinute = end,
                                weeks = TimetableWeeks.parse(weeksText),
                                colorIndex = if (initial.colorIndex >= 0) initial.colorIndex
                                else abs(name.hashCode()) % 6,
                                semesterId = initial.semesterId.ifBlank { activeSemesterId },
                            ),
                        )
                    }
                }
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun PeriodEditorDialog(
    period: TimetablePeriod,
    onDismiss: () -> Unit,
    onSave: (TimetablePeriod) -> Unit,
) {
    var startText by remember(period.index) { mutableStateOf(period.startLabel) }
    var endText by remember(period.index) { mutableStateOf(period.endLabel) }
    var error by remember(period.index) { mutableStateOf<String?>(null) }
    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("第 ${period.index} 节") },
        text = {
            Column {
                Text(
                    "修改后周视图、桌面卡片和课前提醒都会按新时间重新对齐；已导入课程的时间不会自动改。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = startText,
                        onValueChange = { startText = it },
                        label = { Text("开始") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = endText,
                        onValueChange = { endText = it },
                        label = { Text("结束") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!error.isNullOrBlank()) {
                    Text(
                        error.orEmpty(),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 5.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val start = parseClock(startText)
                val end = parseClock(endText)
                when {
                    start == null -> error = "开始时间格式应为 HH:mm"
                    end == null -> error = "结束时间格式应为 HH:mm"
                    end <= start -> error = "结束时间必须晚于开始时间"
                    else -> onSave(period.copy(startMinute = start, endMinute = end))
                }
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun SemesterDialog(
    semesters: List<TimetableSemester>,
    activeId: String,
    onDismiss: () -> Unit,
    onSwitch: (String) -> Unit,
    onCreate: (String, String) -> Unit,
) {
    val today = LocalDate.now()
    val nextSemester = nextSemesterDefault(today)
    var name by remember { mutableStateOf(nextSemester.first) }
    var startDate by remember { mutableStateOf(nextSemester.second.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    val haptic = rememberLyHaptic()

    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("切换学期") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "当前学期决定周视图、桌面卡片和课前提醒读取哪些课。",
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                semesters.forEach { semester ->
                    val active = semester.id == activeId
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)
                                else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.32f),
                            )
                            .border(
                                0.7.dp,
                                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.12f),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable {
                                haptic(LyHaptic.Tap)
                                onSwitch(semester.id)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                semester.name,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                "第一周周一 ${semester.startDate.ifBlank { "未设置" }}",
                                fontSize = 9.sp,
                                lineHeight = 13.sp,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                        if (active) Os7Tag("当前", color = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("新建学期", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.replace('\n', ' ') },
                    label = { Text("学期名称") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                )
                OutlinedTextField(
                    value = startDate,
                    onValueChange = { startDate = it },
                    label = { Text("第一周周一（yyyy-MM-dd）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                )
                if (!error.isNullOrBlank()) {
                    Text(
                        error.orEmpty(),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 5.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) {
                    error = "学期名称不能为空"
                } else if (runCatching { LocalDate.parse(startDate.trim()) }.isFailure) {
                    error = "日期格式应为 yyyy-MM-dd"
                } else {
                    onCreate(name, startDate.trim())
                }
            }) { Text("新建并切换") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

/**
 * 本周课程调整（停课 / 换教室 / 调课）列表 + 撤销。
 * 备注完整展示（可换行），不再截断 60 字。
 */
@Composable
fun WeekExceptionDialog(
    exceptions: List<CourseException>,
    data: TimetableData,
    onDismiss: () -> Unit,
    onDelete: (CourseException) -> Unit,
) {
    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("本周课程调整") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (exceptions.isEmpty()) {
                    Text(
                        "这周没有停课、换教室或调课记录。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                exceptions.forEach { exception ->
                    val courseName = data.courses.firstOrNull { it.id == exception.courseId }?.name ?: "课程"
                    val from = runCatching { LocalDate.parse(exception.fromDate) }.getOrNull()
                    val to = runCatching { LocalDate.parse(exception.toDate) }.getOrNull()
                    val fromLabel = from?.let { "${it.monthValue}/${it.dayOfMonth}" } ?: exception.fromDate
                    val detail = when (exception.kind) {
                        CourseException.KIND_CANCEL -> "停课"
                        CourseException.KIND_ROOM -> "换到 ${exception.newLocation.ifBlank { "新教室" }}"
                        else -> {
                            val toLabel = to?.let { "${it.monthValue}/${it.dayOfMonth}" } ?: exception.toDate
                            "调到 $toLabel ${Course.minutesLabel(exception.newStartMinute)}-" +
                                Course.minutesLabel(exception.newEndMinute) +
                                if (exception.newLocation.isNotBlank()) " · ${exception.newLocation}" else ""
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "$fromLabel · $courseName · $detail",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                maxLines = 4,
                            )
                            if (exception.note.isNotBlank()) {
                                Text(
                                    exception.note,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp,
                                    color = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.padding(top = 1.dp),
                                )
                            }
                        }
                        TextButton(onClick = { onDelete(exception) }) { Text("撤销", fontSize = 12.sp) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            label,
            fontSize = 11.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.width(48.dp),
        )
        Text(
            value,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

fun nextSemesterDefault(today: LocalDate): Pair<String, LocalDate> {
    val (year, month) = if (today.monthValue >= 8) {
        (today.year + 1) to 2
    } else {
        today.year to 9
    }
    val monday = LocalDate.of(year, month, 1)
        .with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
    val season = if (month == 2) "春季" else "秋季"
    return "$year ${season}学期" to monday
}

fun newCourseDraft(data: TimetableData, today: LocalDate): Course {
    val periods = data.settings.periods.ifEmpty { TimetablePeriods.Default }
    val nowMinute = LocalTime.now().let { it.hour * 60 + it.minute }
    val current = periods.firstOrNull { it.startMinute >= nowMinute } ?: periods.first()
    val end = periods.firstOrNull { it.index == current.index + 1 }?.endMinute
        ?: (current.endMinute + 45).coerceAtMost(23 * 60 + 59)
    return Course(
        name = "",
        dayOfWeek = today.dayOfWeek.value,
        startMinute = current.startMinute,
        endMinute = maxOf(end, current.endMinute + 5),
        colorIndex = (data.courses.size % 6).coerceAtLeast(0),
        source = "manual",
        semesterId = data.activeSemesterId,
    )
}

fun courseRowSpan(course: Course, periods: List<TimetablePeriod>): Pair<Int, Int> {
    val normalized = TimetablePeriods.normalize(periods)
    if (normalized.isEmpty()) return 0 to 1
    val first = normalized.minByOrNull { abs(it.startMinute - course.startMinute) }?.index ?: 1
    val last = normalized.minByOrNull { abs(it.endMinute - course.endMinute) }?.index ?: first
    val firstIndex = (first - 1).coerceIn(0, normalized.lastIndex)
    val lastIndex = (last - 1).coerceIn(firstIndex, normalized.lastIndex)
    return firstIndex to (lastIndex - firstIndex + 1)
}

fun courseAccent(index: Int, dark: Boolean): Color {
    val light = listOf(
        Color(0xFF2F7C8C),
        Color(0xFF4F6FAE),
        Color(0xFF7A5A9E),
        Color(0xFFB06A3D),
        Color(0xFFB04E6A),
        Color(0xFF3D7858),
    )
    val darkPalette = listOf(
        Color(0xFF66D7C6),
        Color(0xFF9DBBFF),
        Color(0xFFC3A8FF),
        Color(0xFFFFBD82),
        Color(0xFFFF9AB6),
        Color(0xFF8CD9A8),
    )
    val palette = if (dark) darkPalette else light
    return palette[abs(index) % palette.size]
}

fun parseClock(raw: String): Int? {
    val text = raw.trim().replace('：', ':')
    val match = Regex("^(\\d{1,2}):(\\d{2})$").find(text) ?: return null
    val hour = match.groupValues[1].toIntOrNull() ?: return null
    val minute = match.groupValues[2].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour * 60 + minute
}

fun minutesBetween(from: Long, to: Long): Int =
    ((to - from).coerceAtLeast(0L) / 60_000L).toInt()