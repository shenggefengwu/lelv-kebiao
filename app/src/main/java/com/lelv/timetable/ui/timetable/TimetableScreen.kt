package com.lelv.timetable.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lelv.timetable.AppContainer
import com.lelv.timetable.core.timetable.ClassModeController
import com.lelv.timetable.core.timetable.Course
import com.lelv.timetable.core.timetable.CourseException
import com.lelv.timetable.core.timetable.CourseOccurrence
import com.lelv.timetable.core.timetable.TimetableData
import com.lelv.timetable.core.timetable.TimetableExceptions
import com.lelv.timetable.core.timetable.TimetableMath
import com.lelv.timetable.core.timetable.TimetablePeriod
import com.lelv.timetable.core.timetable.TimetablePeriods
import com.lelv.timetable.core.timetable.TimetableSemester
import com.lelv.timetable.ui.components.LyAlertDialog
import com.lelv.timetable.ui.components.LyCardTone
import com.lelv.timetable.ui.components.LyHaptic
import com.lelv.timetable.ui.components.Os7GlassCard
import com.lelv.timetable.ui.components.Os7Tag
import com.lelv.timetable.ui.components.os7GlassBorderBrush
import com.lelv.timetable.ui.components.os7GlassBrush
import com.lelv.timetable.ui.components.pageEnter
import com.lelv.timetable.ui.components.pressScaleOnly
import com.lelv.timetable.ui.components.rememberLyHaptic
import com.lelv.timetable.ui.theme.LocalIsDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

/**
 * 乐律课表 · 主界面（打开 App 即课表，无任何中间页）。
 *
 * 页面只做三件事：看课表、点课程看详情/进入上课模式、切周/切学期。
 * 新增课程、识图导入、教务导入、提醒设置、桌面卡片等全部集中在右上角齿轮 → 设置页。
 *
 * 文字截断修复（v1.0.0 重点）：
 * - 课程块用 [fitCourseBlockText]：对课名 / 地点 / 时间真实测量，按高度逐级缩字号，
 *   缺省不设固定 maxLines，长课名与长教学楼名完整换行显示，极端情况才省略；
 * - 周标题副标题允许 2 行，不再单行省略；
 * - 学期选择条独占整行、名称完整换行显示，不再被 3 个操作按钮挤成省略号；
 * - 网格列宽加大（节次列 42→34dp，列间距 3→2.5dp，卡片内边距收紧），从源头留出更多字宽。
 */
@Composable
fun TimetableScreen(
    container: AppContainer,
    onOpenSettings: () -> Unit,
    addCourseSignal: Int = 0,
    onAddCourseConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val data by container.timetableStore.activeData.collectAsState()
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var weekOffset by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<CourseOccurrence?>(null) }
    var editor by remember { mutableStateOf<Course?>(null) }
    var periodEditor by remember { mutableStateOf<TimetablePeriod?>(null) }
    var semesterDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Course?>(null) }
    var exceptionSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (isActive) {
            delay(20_000)
            nowMillis = System.currentTimeMillis()
        }
    }
    LaunchedEffect(data.activeSemesterId) {
        weekOffset = 0
    }
    LaunchedEffect(addCourseSignal) {
        if (addCourseSignal > 0) {
            editor = newCourseDraft(data, LocalDate.now())
            onAddCourseConsumed()
        }
    }
    val activeClass = remember(nowMillis) { ClassModeController.state(context) }

    val today = LocalDate.now()
    val currentWeek = TimetableMath.clampedWeekOf(data, today)
    val displayedWeek = (currentWeek + weekOffset).coerceIn(1, 20)
    val monday = TimetableMath.weekMonday(data, today, weekOffset)
    val dates = (0..6).map { monday.plusDays(it.toLong()) }
    val inCurrentWeek = TimetableMath.isCurrentWeek(data, today, weekOffset)
    val minOffset = -(currentWeek - 1)
    val maxOffset = 20 - currentWeek
    val goPrevWeek: () -> Unit = { weekOffset = (weekOffset - 1).coerceAtLeast(minOffset) }
    val goNextWeek: () -> Unit = { weekOffset = (weekOffset + 1).coerceAtMost(maxOffset) }
    val periods = data.settings.periods.ifEmpty { TimetablePeriods.Default }
    val semester = data.activeSemester()
    val weekCourseCount = dates.sumOf { date -> TimetableMath.occurrencesOn(data, date).size }
    val todayCount = TimetableMath.occurrencesOn(data, today).size
    val weekExceptions = TimetableExceptions.normalize(data.exceptions).filter { exception ->
        val from = runCatching { LocalDate.parse(exception.fromDate) }.getOrNull()
        val to = runCatching { LocalDate.parse(exception.toDate) }.getOrNull()
        // 调课既要算“从本周调走”，也要算“调进本周”，否则目标周看不到这条调整。
        (from != null && from in dates) ||
            (exception.kind == CourseException.KIND_MOVE && to != null && to in dates)
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                // v1.0.1：整页进入 360ms 淡入 + 10dp 上浮（乐律管家同款 pageEnter，只动 graphicsLayer）。
                .pageEnter(),
        ) {
            TimetableTopBar(
                today = today,
                todayCount = todayCount,
                onOpenSettings = onOpenSettings,
            )
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Os7GlassCard(
                    tone = LyCardTone.SKY,
                    contentPadding = 0.dp,
                    hintTitle = "课表小提示",
                    hints = listOf(
                        "左右滑动课表网格可以切换上一周 / 下一周。",
                        "点左侧节次数字可以修改该节的上课时间。",
                        "点课程块查看详情、编辑、删除或进入上课模式。",
                        "新增课程、识图导入、教务导入和提醒设置都在右上角设置页。",
                    ),
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 13.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "第 $displayedWeek 周",
                                        fontSize = 26.sp,
                                        lineHeight = 32.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    if (inCurrentWeek && weekOffset == 0) {
                                        Os7Tag("本周", color = MaterialTheme.colorScheme.primary)
                                    } else if (weekOffset != 0) {
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .pressScaleOnly(pressedScale = 0.94f)
                                                .clickable(onClick = { weekOffset = 0 }),
                                        ) {
                                            Os7Tag("回到本周", color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                                Text(
                                    "${weekRangeLabel(monday)} · ${if (inCurrentWeek && weekOffset == 0) "本周" else "第 $displayedWeek 周"} $weekCourseCount 节",
                                    fontSize = 10.sp,
                                    lineHeight = 14.5.sp,
                                    color = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.padding(top = 2.dp),
                                    // 修复：允许两行，不因长学期/跨月日期被省略号截断。
                                    maxLines = 2,
                                )
                            }
                            GlassIconButton(
                                icon = Icons.Outlined.ChevronLeft,
                                description = "上一周",
                                enabled = weekOffset > minOffset,
                                onClick = goPrevWeek,
                            )
                            Spacer(Modifier.width(4.dp))
                            GlassIconButton(
                                icon = Icons.Outlined.ChevronRight,
                                description = "下一周",
                                enabled = weekOffset < maxOffset,
                                onClick = goNextWeek,
                            )
                        }

                        val activeName = activeClass.takeIf { it.active }?.courseName.orEmpty()
                        if (activeName.isNotBlank()) {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 6.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    Modifier
                                        .padding(top = 5.dp)
                                        .size(6.dp)
                                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                                )
                                Text(
                                    "上课模式 · $activeName",
                                    fontSize = 10.sp,
                                    lineHeight = 15.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 6.dp).weight(1f),
                                    // 修复：长课名完整换行显示。
                                    maxLines = 3,
                                )
                            }
                        }

                        Spacer(Modifier.height(9.dp))
                        SemesterSwitcher(
                            semester = semester,
                            onClick = { semesterDialog = true },
                        )
                        Spacer(Modifier.height(10.dp))
                        DayHeader(today = today, dates = dates, isCurrentWeek = inCurrentWeek && weekOffset == 0)
                        Spacer(Modifier.height(5.dp))
                        WeekGrid(
                            data = data,
                            dates = dates,
                            today = today,
                            periods = periods,
                            onPrev = goPrevWeek,
                            onNext = goNextWeek,
                            onPeriodClick = { periodEditor = it },
                            onCourseClick = { course, date ->
                                detail = TimetableMath.occurrencesOn(data, date)
                                    .firstOrNull { it.course.id == course.id }
                                    ?: CourseOccurrence(
                                        course = course,
                                        date = date,
                                        startAtMillis = date.atStartOfDay(ZoneId.systemDefault())
                                            .plusMinutes(course.startMinute.toLong())
                                            .toInstant().toEpochMilli(),
                                        endAtMillis = date.atStartOfDay(ZoneId.systemDefault())
                                            .plusMinutes(course.endMinute.toLong())
                                            .toInstant().toEpochMilli(),
                                    )
                            },
                        )

                        if (weekExceptions.isNotEmpty()) {
                            val names = weekExceptions.take(3).joinToString("、") { exception ->
                                data.courses.firstOrNull { it.id == exception.courseId }?.name ?: "课程"
                            }
                            Text(
                                "本周 ${weekExceptions.size} 处调整：$names" +
                                    (if (weekExceptions.size > 3) " 等" else "") +
                                    " · 点此可查看 / 撤销",
                                fontSize = 9.5.sp,
                                lineHeight = 14.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 7.dp, start = 2.dp, end = 2.dp)
                                    .clickable { exceptionSheet = true },
                                maxLines = 3,
                            )
                        }

                        if (data.courses.isEmpty()) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                    .pressScaleOnly(pressedScale = 0.98f)
                                    .clickable(onClick = onOpenSettings)
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "还没有课程，点这里去设置页新增、识图或从教务导入",
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp, start = 2.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                " 点左侧节次改时间 · 点课程看详情 · 左右滑动切周",
                                fontSize = 9.5.sp,
                                lineHeight = 13.sp,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (exceptionSheet) {
        WeekExceptionDialog(
            exceptions = weekExceptions,
            data = data,
            onDismiss = { exceptionSheet = false },
            onDelete = { exception ->
                container.timetableStore.deleteException(exception.id)
                exceptionSheet = false
            },
        )
    }

    detail?.let { occurrence ->
        CourseDetailDialog(
            occurrence = occurrence,
            periods = periods,
            nowMillis = nowMillis,
            onDismiss = { detail = null },
            onEdit = {
                detail = null
                editor = occurrence.course
            },
            onStartClass = {
                ClassModeController.start(
                    context,
                    occurrence.course.name,
                    occurrence.course.location,
                    occurrence.endAtMillis,
                )
                detail = null
            },
            onDelete = {
                detail = null
                pendingDelete = occurrence.course
            },
        )
    }

    editor?.let { course ->
        CourseEditorDialog(
            initial = course,
            activeSemesterId = data.activeSemesterId,
            periods = periods,
            onDismiss = { editor = null },
            onSave = { saved ->
                container.timetableStore.upsert(saved)
                editor = null
            },
        )
    }

    periodEditor?.let { period ->
        PeriodEditorDialog(
            period = period,
            onDismiss = { periodEditor = null },
            onSave = { updated ->
                val nextPeriods = data.settings.periods
                    .map { if (it.index == updated.index) updated else it }
                    .let(TimetablePeriods::normalize)
                container.timetableStore.updateSettings(data.settings.copy(periods = nextPeriods))
                periodEditor = null
            },
        )
    }

    if (semesterDialog) {
        SemesterDialog(
            semesters = data.semesters,
            activeId = data.activeSemesterId,
            onDismiss = { semesterDialog = false },
            onSwitch = {
                container.timetableStore.switchSemester(it)
                semesterDialog = false
            },
            onCreate = { name, startDate ->
                container.timetableStore.addSemester(name, startDate)
                semesterDialog = false
            },
        )
    }

    pendingDelete?.let { course ->
        LyAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除这门课？") },
            text = {
                Text(
                    "${course.name} · ${TimetableMath.dayLabel(course.dayOfWeek)} " +
                        "${course.startLabel}–${course.endLabel}" +
                        if (course.location.isBlank()) "" else " · ${course.location}",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    container.timetableStore.delete(course.id)
                    pendingDelete = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}

private fun weekRangeLabel(monday: LocalDate): String {
    val sunday = monday.plusDays(6)
    return if (monday.monthValue == sunday.monthValue) {
        "${monday.monthValue}月${monday.dayOfMonth}日 – ${sunday.dayOfMonth}日"
    } else {
        "${monday.monthValue}月${monday.dayOfMonth}日 – ${sunday.monthValue}月${sunday.dayOfMonth}日"
    }
}

@Composable
private fun TimetableTopBar(
    today: LocalDate,
    todayCount: Int,
    onOpenSettings: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val haptic = rememberLyHaptic()
    val subtitle = "${today.monthValue}月${today.dayOfMonth}日 ${TimetableMath.dayLabel(today.dayOfWeek.value)} · " +
        if (todayCount > 0) "今天 $todayCount 节课" else "今天没课"
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(accent.copy(alpha = 0.12f))
                        .border(0.6.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        "LELV",
                        fontSize = 8.sp,
                        lineHeight = 11.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(7.dp))
                Text(
                    "乐律课表",
                    fontSize = 21.sp,
                    lineHeight = 27.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                )
            }
            Text(
                subtitle,
                fontSize = 10.5.sp,
                lineHeight = 14.5.sp,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 2.dp),
                maxLines = 2,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(os7GlassBrush())
                .border(0.9.dp, os7GlassBorderBrush(), CircleShape)
                .pressScaleOnly(pressedScale = 0.93f)
                .clickable {
                    haptic(LyHaptic.Tap)
                    onOpenSettings()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Settings,
                contentDescription = "设置",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun GlassIconButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val haptic = rememberLyHaptic()
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f))
            .border(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f), CircleShape)
            .pressScaleOnly(pressedScale = 0.93f)
            .clickable(enabled = enabled) {
                haptic(LyHaptic.Tap)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** 学期选择条：独占整行、名称可换行，不再和操作按钮挤在一个 Row 里被省略。 */
@Composable
private fun SemesterSwitcher(semester: TimetableSemester?, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(14.dp)
    val haptic = rememberLyHaptic()
    val name = semester?.name?.ifBlank { "本学期" } ?: "本学期"
    val start = semester?.startDate?.ifBlank { "未设置" } ?: "未设置"
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(accent.copy(alpha = 0.085f))
            .border(0.7.dp, accent.copy(alpha = 0.20f), shape)
            .pressScaleOnly(pressedScale = 0.98f)
            .clickable {
                haptic(LyHaptic.Tap)
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.SwapHoriz,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(7.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
            Text(
                "第一周周一 $start · 点此切换 / 新建学期",
                fontSize = 8.8.sp,
                lineHeight = 12.5.sp,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "切换学期",
            tint = accent.copy(alpha = 0.75f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun DayHeader(today: LocalDate, dates: List<LocalDate>, isCurrentWeek: Boolean) {
    val accent = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(WEEK_TIME_WIDTH), contentAlignment = Alignment.Center) {
            Text(
                "节次",
                fontSize = 8.5.sp,
                color = MaterialTheme.colorScheme.outline,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
            )
        }
        Spacer(Modifier.width(WEEK_GAP))
        dates.forEachIndexed { index, date ->
            val isToday = isCurrentWeek && date == today
            Column(
                Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isToday) accent.copy(alpha = 0.11f) else Color.Transparent)
                    .padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    listOf("一", "二", "三", "四", "五", "六", "日")[index],
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                    color = if (isToday) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    "${date.monthValue}/${date.dayOfMonth}",
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    color = if (isToday) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    modifier = Modifier.padding(top = 1.dp),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (index < 6) Spacer(Modifier.width(WEEK_GAP))
        }
    }
}

private val WEEK_ROW_HEIGHT = 62.dp
private val WEEK_GAP = 2.5.dp
private val WEEK_TIME_WIDTH = 34.dp

@Composable
private fun WeekGrid(
    data: TimetableData,
    dates: List<LocalDate>,
    today: LocalDate,
    periods: List<TimetablePeriod>,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPeriodClick: (TimetablePeriod) -> Unit,
    onCourseClick: (Course, LocalDate) -> Unit,
) {
    val rowHeight = WEEK_ROW_HEIGHT
    val gap = WEEK_GAP
    val timeWidth = WEEK_TIME_WIDTH
    val dark = LocalIsDark.current
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
    val timeColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.10f)
    val todayTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.035f)
    val todayIndex = dates.indexOfFirst { it == today }
    val latestOnPrev = rememberUpdatedState(onPrev)
    val latestOnNext = rememberUpdatedState(onNext)
    val haptic = rememberLyHaptic()
    val latestHaptic = rememberUpdatedState(haptic)

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(rowHeight * periods.size.toFloat())
            .pointerInput(Unit) {
                val threshold = 48.dp.toPx()
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        total += dragAmount
                    },
                    onDragEnd = {
                        when {
                            total <= -threshold -> {
                                latestHaptic.value(LyHaptic.Tick)
                                latestOnNext.value()
                            }
                            total >= threshold -> {
                                latestHaptic.value(LyHaptic.Tick)
                                latestOnPrev.value()
                            }
                        }
                        total = 0f
                    },
                    onDragCancel = { total = 0f },
                )
            },
    ) {
        val dayWidth = ((maxWidth - timeWidth - gap * 7f) / 7f).coerceAtLeast(24.dp)
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val hair = 0.6.dp.toPx()
                    val row = rowHeight.toPx()
                    // 当前天列先铺一层极淡底色，和日期头的胶囊呼应。
                    if (todayIndex >= 0) {
                        val left = timeWidth.toPx() + gap.toPx() + todayIndex * (dayWidth + gap).toPx()
                        drawRect(
                            color = todayTint,
                            topLeft = Offset(left, 0f),
                            size = Size(dayWidth.toPx(), size.height),
                        )
                    }
                    periods.indices.forEach { index ->
                        val y = row * (index + 1)
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), hair)
                    }
                    drawLine(
                        timeColor,
                        Offset(timeWidth.toPx(), 0f),
                        Offset(timeWidth.toPx(), size.height),
                        hair,
                    )
                    for (index in 0..7) {
                        val x = (timeWidth.toPx() + gap.toPx() + index * (dayWidth + gap).toPx())
                            .coerceAtMost(size.width)
                        drawLine(
                            gridColor.copy(alpha = 0.08f),
                            Offset(x, 0f),
                            Offset(x, size.height),
                            hair,
                        )
                    }
                },
        )

        periods.forEachIndexed { index, period ->
            Column(
                Modifier
                    .offset(y = rowHeight * index.toFloat())
                    .width(timeWidth)
                    .height(rowHeight)
                    .clip(RoundedCornerShape(8.dp))
                    .pressScaleOnly(pressedScale = 0.97f)
                    .clickable {
                        haptic(LyHaptic.Tap)
                        onPeriodClick(period)
                    }
                    .padding(horizontal = 1.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    "${period.index}",
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    period.startLabel,
                    fontSize = 6.6.sp,
                    lineHeight = 8.6.sp,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 1.dp),
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    period.endLabel,
                    fontSize = 6.6.sp,
                    lineHeight = 8.6.sp,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        dates.forEachIndexed { dayIndex, date ->
            // 走 occurrencesOn 而不是直接读 data.courses，停课/调课/换教室实时反映在周视图里。
            val courses = TimetableMath.occurrencesOn(data, date)
                .map { it.course }
                .sortedBy { it.startMinute }
            courses.forEach { course ->
                val span = courseRowSpan(course, periods)
                val top = rowHeight * span.first.toFloat()
                val cardHeight = (rowHeight * span.second.toFloat() - 2.dp).coerceAtLeast(26.dp)
                val left = timeWidth + gap + (dayWidth + gap) * dayIndex.toFloat()
                CourseBlock(
                    course = course,
                    accent = courseAccent(course.colorIndex, dark),
                    dark = dark,
                    span = span.second,
                    compact = dayWidth < 44.dp,
                    modifier = Modifier
                        .offset(x = left, y = top)
                        .width(dayWidth)
                        .height(cardHeight),
                    onClick = { onCourseClick(course, date) },
                )
            }
        }
    }
}

/**
 * 单个课程块（本次重点修复对象）。
 *
 * 原实现：课名固定 3~5 行 + Ellipsis，地点固定 2~4 行 + Clip，列宽只有 ~30dp，
 * 长课名 / 长教学楼名被吃掉。现在改为「测量 → 逐级缩字号 → 仍放不下才省略」：
 * 正常数据 100% 完整显示课名与地点；每块最多 3 个 Text，不新增布局层级。
 */
@Composable
private fun CourseBlock(
    course: Course,
    accent: Color,
    dark: Boolean,
    span: Int,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(if (span >= 3) 10.dp else 8.dp)
    val gap = 1.dp
    val haptic = rememberLyHaptic()
    Box(
        modifier
            .clip(shape)
            .background(accent.copy(alpha = if (dark) 0.22f else 0.12f))
            .border(0.7.dp, accent.copy(alpha = if (dark) 0.48f else 0.36f), shape)
            .pressScaleOnly(pressedScale = 0.96f)
            .clickable {
                haptic(LyHaptic.Tap)
                onClick()
            }
            .padding(horizontal = 3.dp, vertical = 3.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            val timeText = if (span >= 2) {
                if (compact) course.startLabel else "${course.startLabel}–${course.endLabel}"
            } else {
                null
            }
            val widthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
            val heightPx = with(density) { maxHeight.roundToPx() }.coerceAtLeast(1)
            val gapPx = with(density) { gap.roundToPx() }.coerceAtLeast(0)
            val fit = remember(course.name, course.location, timeText, widthPx, heightPx, gapPx, span) {
                fitCourseBlockText(measurer, course.name, course.location, timeText, widthPx, heightPx, gapPx, span)
            }
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                Text(
                    course.name.ifBlank { "未命名课程" },
                    fontSize = fit.nameSize,
                    lineHeight = fit.nameLineHeight,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = fit.nameMaxLines,
                    overflow = if (fit.nameMaxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
                    softWrap = true,
                )
                if (course.location.isNotBlank()) {
                    Text(
                        course.location,
                        fontSize = fit.locSize,
                        lineHeight = fit.locLineHeight,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = fit.locMaxLines,
                        overflow = if (fit.locMaxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
                        softWrap = true,
                    )
                }
                if (fit.showTime && timeText != null) {
                    Text(
                        timeText,
                        fontSize = fit.timeSize,
                        lineHeight = fit.timeLineHeight,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        softWrap = true,
                    )
                }
            }
        }
    }
}

private data class BlockTextFit(
    val nameSize: TextUnit,
    val nameLineHeight: TextUnit,
    val locSize: TextUnit,
    val locLineHeight: TextUnit,
    val timeSize: TextUnit,
    val timeLineHeight: TextUnit,
    val showTime: Boolean,
    val nameMaxLines: Int,
    val locMaxLines: Int,
)

/**
 * 课程块文字自适应：真实测量课名 / 地点 / 时间，在块内放得下全部文字的前提下
 * 选尽量大的字号；从 1.0 缩到 0.6 仍放不下时（极长课名 + 单节小格），才给地点做
 * 末行省略，保证课名优先完整。
 */
private fun fitCourseBlockText(
    measurer: TextMeasurer,
    name: String,
    location: String,
    time: String?,
    widthPx: Int,
    heightPx: Int,
    gapPx: Int,
    span: Int,
): BlockTextFit {
    val safeName = name.ifBlank { "未命名课程" }
    val loc = location.trim()
    val baseName = when {
        span >= 3 -> 9.8f
        span >= 2 -> 9.2f
        else -> 8.4f
    }
    val baseLoc = when {
        span >= 3 -> 8.0f
        span >= 2 -> 7.2f
        else -> 6.6f
    }
    val baseTime = 6.4f
    val minName = 5.6f
    val minLoc = 5.4f
    val minTime = 5.4f
    val scales = floatArrayOf(1f, 0.95f, 0.9f, 0.85f, 0.8f, 0.75f, 0.7f, 0.65f, 0.6f)

    fun layout(text: String, sizeSp: Float, weight: FontWeight, lineHeightSp: Float): TextLayoutResult =
        measurer.measure(
            text = text,
            style = TextStyle(
                fontSize = sizeSp.sp,
                lineHeight = lineHeightSp.sp,
                fontWeight = weight,
            ),
            overflow = TextOverflow.Clip,
            softWrap = true,
            maxLines = Int.MAX_VALUE,
            constraints = Constraints(maxWidth = widthPx),
        )

    for (scale in scales) {
        val ns = max(minName, baseName * scale)
        val ls = max(minLoc, baseLoc * scale)
        val nRes = layout(safeName, ns, FontWeight.SemiBold, ns * 1.14f)
        val lRes = if (loc.isEmpty()) null else layout(loc, ls, FontWeight.Normal, ls * 1.18f)
        val baseHeight = nRes.size.height + (lRes?.let { gapPx + it.size.height } ?: 0)
        if (baseHeight <= heightPx) {
            var showTime = false
            val ts = max(minTime, baseTime * scale)
            if (!time.isNullOrBlank()) {
                val tRes = layout(time, ts, FontWeight.Normal, ts * 1.16f)
                showTime = baseHeight + gapPx + tRes.size.height <= heightPx
            }
            return BlockTextFit(
                nameSize = ns.sp,
                nameLineHeight = (ns * 1.14f).sp,
                locSize = ls.sp,
                locLineHeight = (ls * 1.18f).sp,
                timeSize = ts.sp,
                timeLineHeight = (ts * 1.16f).sp,
                showTime = showTime,
                nameMaxLines = Int.MAX_VALUE,
                locMaxLines = Int.MAX_VALUE,
            )
        }
    }

    // 最小字号仍放不下：课名 / 地点各自按可用高度限行，超出部分才出现省略号。
    val ns = minName
    val ls = minLoc
    val nRes = layout(safeName, ns, FontWeight.SemiBold, ns * 1.14f)
    val nameLinePx = max(1, nRes.size.height / nRes.lineCount.coerceAtLeast(1))
    val lRes = if (loc.isEmpty()) null else layout(loc, ls, FontWeight.Normal, ls * 1.18f)
    val locLinePx = if (lRes != null) max(1, lRes.size.height / lRes.lineCount.coerceAtLeast(1)) else 0
    val nameMaxLines = if (lRes == null) {
        (heightPx / nameLinePx).coerceAtLeast(1)
    } else {
        ((heightPx - gapPx - locLinePx).coerceAtLeast(nameLinePx) / nameLinePx).coerceAtLeast(1)
    }
    val nameUsed = min(nameMaxLines, nRes.lineCount) * nameLinePx
    val locMaxLines = if (lRes == null) {
        0
    } else {
        ((heightPx - nameUsed - gapPx).coerceAtLeast(0) / locLinePx).coerceAtLeast(1)
    }
    return BlockTextFit(
        nameSize = ns.sp,
        nameLineHeight = (ns * 1.14f).sp,
        locSize = ls.sp,
        locLineHeight = (ls * 1.18f).sp,
        timeSize = minTime.sp,
        timeLineHeight = (minTime * 1.16f).sp,
        showTime = false,
        nameMaxLines = nameMaxLines,
        locMaxLines = locMaxLines,
    )
}