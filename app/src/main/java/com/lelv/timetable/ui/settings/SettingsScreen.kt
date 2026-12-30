package com.lelv.timetable.ui.settings

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lelv.timetable.AppContainer
import com.lelv.timetable.BuildConfig
import com.lelv.timetable.core.ocr.TextOcrEngine
import com.lelv.timetable.core.timetable.ClassModeController
import com.lelv.timetable.core.timetable.ClassReminderReceiver
import com.lelv.timetable.core.timetable.ClassReminderScheduler
import com.lelv.timetable.core.timetable.Course
import com.lelv.timetable.core.timetable.TimetableData
import com.lelv.timetable.core.timetable.TimetableExceptions
import com.lelv.timetable.core.timetable.TimetableImageRecognizer
import com.lelv.timetable.core.timetable.TimetableMath
import com.lelv.timetable.core.timetable.TimetableParser
import com.lelv.timetable.core.timetable.TimetablePeriod
import com.lelv.timetable.core.timetable.TimetablePeriods
import com.lelv.timetable.core.timetable.TimetableWeeks
import com.lelv.timetable.ui.components.LyAlertDialog
import com.lelv.timetable.ui.components.LyCardTone
import com.lelv.timetable.ui.components.LyHaptic
import com.lelv.timetable.ui.components.LyPageHeader
import com.lelv.timetable.ui.components.Os7GlassCard
import com.lelv.timetable.ui.components.Os7PillButton
import com.lelv.timetable.ui.components.Os7Switch
import com.lelv.timetable.ui.components.Os7Tag
import com.lelv.timetable.ui.components.StaggeredReveal
import com.lelv.timetable.ui.components.WidgetShell
import com.lelv.timetable.ui.components.lyToneColor
import com.lelv.timetable.ui.components.pageEnter
import com.lelv.timetable.ui.components.pressScaleOnly
import com.lelv.timetable.ui.components.rememberLyHaptic
import com.lelv.timetable.ui.scene.SchoolImportActivity
import com.lelv.timetable.ui.theme.LocalIsDark
import com.lelv.timetable.ui.timetable.CourseEditorDialog
import com.lelv.timetable.ui.timetable.PeriodEditorDialog
import com.lelv.timetable.ui.timetable.SemesterDialog
import com.lelv.timetable.ui.timetable.WeekExceptionDialog
import com.lelv.timetable.ui.timetable.newCourseDraft
import com.lelv.timetable.widget.PinWidgetResultReceiver
import com.lelv.timetable.widget.TimetableWidgetProvider
import com.lelv.timetable.widget.TimetableWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * 乐律课表 · 设置页。
 *
 * 「除查看课表以外的所有功能」都在这里：
 * ① 课程管理（新增 / 识图导入 / 粘贴导入 / 教务导入）
 * ② 学期与节次（学期切换与新建、节次时间、课程调整记录）
 * ③ 上课提醒（总开关、提前分钟、自动进入上课模式、勿扰权限、测试通知）
 * ④ 桌面卡片（三形态实时预览、添加到桌面、立即刷新）
 * ⑤ 权限与系统（通知、精确闹钟、电池优化）
 * ⑥ 关于
 */
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val data by container.timetableStore.activeData.collectAsState()
    val settings = data.settings
    val accent = MaterialTheme.colorScheme.primary
    val scope = rememberCoroutineScope()
    val ocrEngine = remember { TextOcrEngine() }

    // —— 弹窗状态 ——
    var semesterDialog by remember { mutableStateOf(false) }
    var periodListDialog by remember { mutableStateOf(false) }
    var periodEditor by remember { mutableStateOf<TimetablePeriod?>(null) }
    var exceptionDialog by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<Course?>(null) }
    var pasteDialog by remember { mutableStateOf(false) }
    var importPreview by remember { mutableStateOf<ImportPreview?>(null) }

    // —— 导入处理状态 ——
    var ocrBusy by remember { mutableStateOf(false) }
    var ocrStage by remember { mutableStateOf("") }
    var ocrError by remember { mutableStateOf<String?>(null) }

    // —— 权限状态（每次回到页面刷新） ——
    var permissionTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun toast(message: String) {
        runCatching { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        ocrBusy = true
        ocrError = null
        ocrStage = "正在读取图片…"
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val bitmap = decodeTimetableBitmap(context, uri)
                        ?: error("图片打不开，换一张课表截图试试")
                    try {
                        withContext(Dispatchers.Main) { ocrStage = "正在识别课表文字…" }
                        val snapshot = ocrEngine.recognize(bitmap)
                        if (snapshot.lines.isEmpty()) {
                            error("图片里没有读出文字，换一张更清晰、正对课表的截图")
                        }
                        TimetableImageRecognizer.recognize(snapshot)
                            ?: error("识别到了文字，但没有还原出课程。试试截取完整课表（含星期表头）")
                    } finally {
                        runCatching { bitmap.recycle() }
                    }
                }
            }
            ocrBusy = false
            ocrStage = ""
            result.onSuccess { extraction ->
                importPreview = ImportPreview(
                    source = extraction.source,
                    courses = extraction.courses,
                    note = extraction.note,
                )
            }.onFailure { error ->
                val message = error.message ?: "识图失败，请重试"
                ocrError = message
                toast(message)
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionTick++
        toast(if (granted) "通知权限已开启" else "未授权通知，课前提醒将无法弹出")
    }

    var pinnedNote by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            // v1.0.1：整页进入时 360ms 淡入 + 10dp 上浮（只动 graphicsLayer，不影响滚动与测量）。
            .pageEnter(),
    ) {
        LyPageHeader(
            title = "设置",
            subtitle = "课程管理 · 提醒 · 桌面卡片 · 权限",
            accent = accent,
            onBack = onBack,
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ---------------------------------------------------------------- ① 课程管理
            SettingsSection(
                revealIndex = 0,
                tone = LyCardTone.SKY,
                title = "课程管理",
                subtitle = "新增课程、识图导入、教务导入",
                icon = Icons.Outlined.AddCircleOutline,
            ) {
                SettingsActionRow(
                    icon = Icons.Outlined.AddCircleOutline,
                    title = "新增课程",
                    subtitle = "手动填写课程名、时间、星期、地点与教学周",
                    tone = LyCardTone.SKY,
                    onClick = { editor = newCourseDraft(data, LocalDate.now()) },
                )
                SettingsActionRow(
                    icon = Icons.Outlined.PhotoCamera,
                    title = if (ocrBusy) "正在识图…" else "识图导入",
                    subtitle = if (ocrBusy) ocrStage.ifBlank { "正在识别课表文字…" }
                    else "选一张课表截图，本机离线识别，图片不上传",
                    tone = LyCardTone.SKY,
                    trailing = if (ocrBusy) {
                        { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = accent) }
                    } else null,
                    enabled = !ocrBusy,
                    onClick = {
                        runCatching {
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        }.onFailure { toast("打不开图片选择器：${it.message}") }
                    },
                )
                SettingsActionRow(
                    icon = Icons.Outlined.ContentPaste,
                    title = "粘贴文本导入",
                    subtitle = "从教务复制一段课表文字，自动解析成课程",
                    tone = LyCardTone.SKY,
                    onClick = { pasteDialog = true },
                )
                SettingsActionRow(
                    icon = Icons.Outlined.Language,
                    title = "教务网站导入",
                    subtitle = "登录学校教务，在课表页一键导入本学期课程",
                    tone = LyCardTone.SKY,
                    onClick = { runCatching { SchoolImportActivity.start(context) }.onFailure { toast("打不开教务导入页") } },
                )
                if (!ocrError.isNullOrBlank()) {
                    Text(
                        ocrError.orEmpty(),
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                    )
                }
            }

            // ---------------------------------------------------------------- ② 学期与节次
            SettingsSection(
                revealIndex = 1,
                tone = LyCardTone.LAVENDER,
                title = "学期与节次",
                subtitle = "当前学期决定课表读取哪些课",
                icon = Icons.Outlined.CalendarMonth,
            ) {
                SettingsActionRow(
                    icon = Icons.Outlined.CalendarMonth,
                    title = "当前学期",
                    subtitle = "第一周周一 ${data.activeSemester()?.startDate?.ifBlank { "未设置" } ?: "未设置"} · 点此切换或新建",
                    tone = LyCardTone.LAVENDER,
                    value = data.activeSemester()?.name?.ifBlank { "本学期" } ?: "本学期",
                    onClick = { semesterDialog = true },
                )
                SettingsActionRow(
                    icon = Icons.Outlined.Schedule,
                    title = "节次时间",
                    subtitle = "默认广财佛山校区作息（第 1 节 08:30 开始）· 点某一节可改起止时间",
                    tone = LyCardTone.LAVENDER,
                    value = TimetablePeriods.presetLabel(data.settings.periods),
                    onClick = { periodListDialog = true },
                )
                SettingsActionRow(
                    icon = Icons.Outlined.Edit,
                    title = "课程调整记录",
                    subtitle = "停课 / 换教室 / 调课，可随时撤销",
                    tone = LyCardTone.LAVENDER,
                    value = "${data.exceptions.size} 条",
                    onClick = { exceptionDialog = true },
                )
            }

            // ---------------------------------------------------------------- ③ 上课提醒
            SettingsSection(
                revealIndex = 2,
                tone = LyCardTone.AMBER,
                title = "上课提醒",
                subtitle = "课前提醒 + 上课模式，均可在系统设置里关闭",
                icon = Icons.Outlined.NotificationsActive,
            ) {
                SettingsSwitchRow(
                    icon = Icons.Outlined.NotificationsActive,
                    title = "课前提醒",
                    subtitle = "上课前提醒课程名和教室；关闭后不再发任何课前通知",
                    tone = LyCardTone.AMBER,
                    checked = settings.reminderEnabled,
                    onCheckedChange = { checked ->
                        container.timetableStore.updateSettings(settings.copy(reminderEnabled = checked))
                        permissionTick++
                        toast(if (checked) "课前提醒已开启" else "课前提醒已关闭")
                    },
                )
                Column(Modifier.padding(horizontal = 2.dp)) {
                    Text(
                        "提前提醒时间",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(10, 15, 30).forEach { minutes ->
                            val selected = settings.reminderLeadMinutes == minutes
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(
                                        if (selected) accent.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.42f),
                                    )
                                    .border(
                                        0.7.dp,
                                        if (selected) accent.copy(alpha = 0.40f)
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
                                        RoundedCornerShape(11.dp),
                                    )
                                    .pressScaleOnly()
                                    .clickable(enabled = settings.reminderEnabled) {
                                        container.timetableStore.updateSettings(settings.copy(reminderLeadMinutes = minutes))
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "提前 $minutes 分钟",
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) accent
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (settings.reminderEnabled) 1f else 0.5f),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
                SettingsSwitchRow(
                    icon = Icons.Outlined.DoNotDisturbOn,
                    title = "自动进入上课模式",
                    subtitle = "到上课时间自动切到勿扰，下课恢复；没有勿扰权限不会假装静音",
                    tone = LyCardTone.AMBER,
                    checked = settings.autoClassMode,
                    onCheckedChange = { checked ->
                        container.timetableStore.updateSettings(settings.copy(autoClassMode = checked))
                        if (checked && !ClassModeController.hasDndAccess(context)) {
                            toast("请先授权「勿扰权限」，否则无法自动静音")
                            runCatching { ClassModeController.openDndSettings(context) }
                        }
                    },
                )
                val dndGranted = ClassModeController.hasDndAccess(context)
                SettingsActionRow(
                    icon = Icons.Outlined.DoNotDisturbOn,
                    title = "勿扰权限",
                    subtitle = if (dndGranted) "已授权：上课时可以把手机切到「仅重要联系人」" else "未授权：点这里去系统设置里允许「勿扰权限」",
                    tone = LyCardTone.AMBER,
                    value = if (dndGranted) "已授权" else "去开启",
                    valueIsWarning = !dndGranted,
                    onClick = { runCatching { ClassModeController.openDndSettings(context) } },
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Os7PillButton(
                        text = "发送测试通知",
                        onClick = {
                            ClassReminderReceiver.notifyTest(context)
                            toast("已发送测试弹窗：解锁时弹横幅，锁屏/息屏时直接弹全屏提醒卡片")
                        },
                        solid = false,
                        modifier = Modifier.weight(1f),
                    )
                    val exactOk = ClassReminderScheduler.canScheduleExact(context)
                    Os7PillButton(
                        text = if (exactOk) "闹钟精确 ✓" else "允许精确闹钟",
                        onClick = { openExactAlarmSettings(context) },
                        solid = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // ---------------------------------------------------------------- ④ 桌面卡片
            SettingsSection(
                revealIndex = 3,
                tone = LyCardTone.JADE,
                title = "桌面卡片",
                subtitle = "自适应大小：拖多大，就画多大",
                icon = Icons.Outlined.Widgets,
            ) {
                Text(
                    "小尺寸显示「正在上课 / 下一节」，中等尺寸列出今日课程，大尺寸画整周网格。" +
                        "放到桌面后长按拖动边框调整大小，形态会自动切换；正在上的课会高亮。",
                    fontSize = 10.5.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(9.dp))
                val dark = LocalIsDark.current
                val previewDensity = LocalDensity.current.density
                // v1.0.1：比例改成真实手机 4 列桌面的格位口径（Pixel 桌面实测 4×2 = 360×224dp，每多一行 +112dp）：
                // 4×1 ≈ 3.27:1、4×2 ≈ 1.61:1、4×3 ≈ 1.07:1、4×4 ≈ 0.80:1。
                // 旧版用的 320×76 / 320×158 / 320×250 比真实格位扁得多，预览里的字看起来被「压扁」，和桌面对不上。
                val previews = remember {
                    listOf(
                        WidgetPreviewSpec("4×1 横条 · 下一节", "正在上的课 / 下一节", 360f, 110f),
                        WidgetPreviewSpec("4×2 中尺寸 · 今日课程", "今天的全部课程，正在上的课置顶高亮", 360f, 224f),
                        WidgetPreviewSpec("4×3 大尺寸 · 整周网格", "整周课表，正在上的课高亮", 360f, 336f),
                        WidgetPreviewSpec("4×4 超大 · 周视图详情", "格子更大，课名教室全部展开", 360f, 448f),
                    )
                }
                // 竖排卡片预览：每张都按设置卡片的内宽、真实 4 列桌面比例实时渲染。
                // 结构 = 矢量玻璃壳（WidgetShell，与桌面 widget_timetable_bg.xml 同一配方）
                //      + 透明底内容位图（fitCenter，按屏幕物理像素 1:1 输出，不再降采样后放大发虚）。
                // 因此预览怎么样，桌面就是怎么样：卡片被拖成任何比例都只等比缩放，文字图形绝不变形。
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val previewWidth = maxWidth
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        previews.forEach { spec ->
                            val ratio = spec.widthDp / spec.heightDp
                            val previewHeight = previewWidth / ratio
                            val bitmap = remember(data, dark, previewWidth, previewHeight, previewDensity, spec) {
                                runCatching {
                                    TimetableWidgetUpdater.renderPreviewBitmap(
                                        context,
                                        previewWidth.value,
                                        previewHeight.value,
                                        data,
                                        dark,
                                        density = previewDensity,
                                    )
                                }.getOrNull()
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        spec.label,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        spec.hint,
                                        fontSize = 9.sp,
                                        lineHeight = 12.sp,
                                        color = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                WidgetShell(modifier = Modifier.fillMaxWidth().aspectRatio(ratio)) {
                                    if (bitmap != null) {
                                        Image(
                                            bitmap = bitmap.asImageBitmap(),
                                            contentDescription = "桌面卡片预览 ${spec.label}",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Text(
                                                "预览生成失败",
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Os7PillButton(
                        text = "添加到桌面",
                        onClick = { pinnedNote = requestPinWidget(context) },
                        modifier = Modifier.weight(1f),
                    )
                    Os7PillButton(
                        text = "立即刷新卡片",
                        onClick = {
                            TimetableWidgetUpdater.refreshAllAndSchedule(context)
                            toast("已刷新桌面卡片")
                        },
                        solid = false,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pinnedNote.isNotBlank()) {
                    Text(
                        pinnedNote,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 7.dp),
                    )
                }
            }

            // ---------------------------------------------------------------- ⑤ 权限与系统
            SettingsSection(
                revealIndex = 4,
                tone = LyCardTone.PLAIN,
                title = "权限与系统",
                subtitle = "课前提醒、桌面卡片刷新更稳",
                icon = Icons.Outlined.Lock,
            ) {
                val notificationsGranted = notificationsEnabled(context)
                SettingsActionRow(
                    icon = Icons.Outlined.NotificationsActive,
                    title = "通知权限",
                    subtitle = if (notificationsGranted) "已开启：课前提醒、上课通知可正常弹出"
                    else "未开启：点这里授权，否则收不到课前提醒",
                    tone = LyCardTone.PLAIN,
                    value = if (notificationsGranted) "已开启" else "去开启",
                    valueIsWarning = !notificationsGranted,
                    onClick = {
                        if (Build.VERSION.SDK_INT >= 33 && !notificationsGranted) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openNotificationSettings(context)
                        }
                    },
                )
                // v1.0.2：上课提醒改为弹窗通知 —— 解锁时弹横幅 heads-up；锁屏/息屏时直接拉起全屏弹窗卡片。
                // Android 14+ 的「全屏通知」权限默认只给闹钟/来电类应用，这里给出一键授权入口；未授权也会退回横幅，不丢提醒。
                val popupOk = canUseFullScreenPopup(context)
                SettingsActionRow(
                    icon = Icons.Outlined.OpenInFull,
                    title = "弹窗提醒",
                    subtitle = if (popupOk) "已允许：解锁弹横幅，锁屏 / 息屏直接弹全屏提醒卡片"
                    else "未允许全屏通知：锁屏时只弹横幅；点这里去开启",
                    tone = LyCardTone.PLAIN,
                    value = if (popupOk) "已允许" else "去开启",
                    valueIsWarning = !popupOk,
                    onClick = { openFullScreenIntentSettings(context) },
                )
                val exactOk = ClassReminderScheduler.canScheduleExact(context)
                SettingsActionRow(
                    icon = Icons.Outlined.Alarm,
                    title = "精确闹钟",
                    subtitle = if (exactOk) "已允许：课前提醒可以准点响"
                    else "未允许：系统可能推迟提醒，建议允许「闹钟和提醒」",
                    tone = LyCardTone.PLAIN,
                    value = if (exactOk) "已允许" else "去开启",
                    valueIsWarning = !exactOk,
                    onClick = { openExactAlarmSettings(context) },
                )
                val batteryOk = ignoringBattery(context)
                SettingsActionRow(
                    icon = Icons.Outlined.BatteryAlert,
                    title = "电池优化",
                    subtitle = if (batteryOk) "已忽略电池优化：后台提醒和卡片刷新更稳"
                    else "未设置：部分机型可能杀后台，导致提醒延迟",
                    tone = LyCardTone.PLAIN,
                    value = if (batteryOk) "已设置" else "去设置",
                    valueIsWarning = !batteryOk,
                    onClick = { openBatterySettings(context) },
                )
            }

            // ---------------------------------------------------------------- ⑥ 关于
            SettingsSection(
                revealIndex = 5,
                tone = LyCardTone.PLAIN,
                title = "关于",
                subtitle = "乐律课表 · 独立课表版",
                icon = Icons.Outlined.Info,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "乐律课表 v${BuildConfig.VERSION_NAME}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "从乐律管家里拆出来的独立课表应用：只保留「看课表 / 管课程 / 上课提醒 / 桌面卡片」，" +
                                "不含自习、周复盘、场景与 AI 对话。数据加密保存在本机，不上传云端。",
                            fontSize = 10.5.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    // -------------------------------------------------------------------- 弹窗们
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

    if (periodListDialog) {
        PeriodListDialog(
            periods = data.settings.periods,
            onDismiss = { periodListDialog = false },
            onEdit = { periodEditor = it },
            onResetToGdufe = {
                container.timetableStore.updateSettings(data.settings.copy(periods = TimetablePeriods.GdufeFoshan))
                toast("已恢复广财佛山校区作息")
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
                    .let(com.lelv.timetable.core.timetable.TimetablePeriods::normalize)
                container.timetableStore.updateSettings(data.settings.copy(periods = nextPeriods))
                periodEditor = null
            },
        )
    }

    if (exceptionDialog) {
        WeekExceptionDialog(
            exceptions = TimetableExceptions.normalize(data.exceptions),
            data = data,
            onDismiss = { exceptionDialog = false },
            onDelete = { exception -> container.timetableStore.deleteException(exception.id) },
        )
    }

    editor?.let { course ->
        CourseEditorDialog(
            initial = course,
            activeSemesterId = data.activeSemesterId,
            periods = data.settings.periods,
            onDismiss = { editor = null },
            onSave = { saved ->
                container.timetableStore.upsert(saved)
                editor = null
                toast("已保存「${saved.name}」")
            },
        )
    }

    if (pasteDialog) {
        PasteImportDialog(
            onDismiss = { pasteDialog = false },
            onParse = { text ->
                val parsed = TimetableParser.parse(text)
                if (parsed.isEmpty()) {
                    toast("没有解析出课程，检查一下文字是否包含星期、时间、课名")
                } else {
                    pasteDialog = false
                    importPreview = ImportPreview(
                        source = "粘贴文本",
                        courses = parsed,
                        note = "按文字内容解析，导入前请核对下面的列表。",
                    )
                }
            },
        )
    }

    importPreview?.let { preview ->
        ImportPreviewDialog(
            preview = preview,
            onDismiss = { importPreview = null },
            onAdd = {
                val count = container.timetableStore.addCourses(preview.courses)
                importPreview = null
                toast("已导入 $count 门课程")
            },
            onReplace = {
                container.timetableStore.replaceCourses(preview.courses)
                importPreview = null
                toast("已用 ${preview.courses.size} 门课程替换本学期课表")
            },
        )
    }
}

// ======================================================================== 组件

private data class ImportPreview(
    val source: String,
    val courses: List<Course>,
    val note: String,
)

private data class WidgetPreviewSpec(val label: String, val hint: String, val widthDp: Float, val heightDp: Float)

@Composable
private fun SettingsSection(
    tone: LyCardTone,
    title: String,
    subtitle: String,
    icon: ImageVector,
    revealIndex: Int = 0,
    content: @Composable () -> Unit,
) {
    val toneColor = lyToneColor(tone)
    // v1.0.1：与乐律管家列表同一套阶梯入场（每张卡延迟 45ms，最多叠 10 层；减少动画时直接显示）。
    StaggeredReveal(index = revealIndex, modifier = Modifier.fillMaxWidth()) {
        SettingsSectionCard(tone = tone, toneColor = toneColor, title = title, subtitle = subtitle, icon = icon, content = content)
    }
}

@Composable
private fun SettingsSectionCard(
    tone: LyCardTone,
    toneColor: Color,
    title: String,
    subtitle: String,
    icon: ImageVector,
    content: @Composable () -> Unit,
) {
    Os7GlassCard(tone = tone, contentPadding = 13.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(toneColor.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = toneColor, modifier = Modifier.size(17.dp))
            }
            Column(Modifier.weight(1f).padding(start = 9.dp)) {
                Text(
                    title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    subtitle,
                    fontSize = 9.5.sp,
                    lineHeight = 13.5.sp,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tone: LyCardTone,
    onClick: () -> Unit,
    value: String? = null,
    valueIsWarning: Boolean = false,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val toneColor = lyToneColor(tone)
    val accent = MaterialTheme.colorScheme.primary
    val haptic = rememberLyHaptic()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .pressScaleOnly(pressedScale = 0.98f)
            .clickable(enabled = enabled) {
                haptic(LyHaptic.Tap)
                onClick()
            }
            .padding(horizontal = 2.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(toneColor.copy(alpha = 0.11f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = toneColor, modifier = Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f).padding(start = 9.dp)) {
            Text(
                title,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            )
            Text(
                subtitle,
                fontSize = 9.5.sp,
                lineHeight = 14.sp,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        if (value != null) {
            Spacer(Modifier.width(6.dp))
            Os7Tag(text = value, color = if (valueIsWarning) MaterialTheme.colorScheme.error else accent)
        }
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            trailing()
        } else if (value == null) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tone: LyCardTone,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val toneColor = lyToneColor(tone)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(toneColor.copy(alpha = 0.11f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = toneColor, modifier = Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f).padding(start = 9.dp, end = 6.dp)) {
            Text(
                title,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                subtitle,
                fontSize = 9.5.sp,
                lineHeight = 14.sp,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        Os7Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PeriodListDialog(
    periods: List<TimetablePeriod>,
    onDismiss: () -> Unit,
    onEdit: (TimetablePeriod) -> Unit,
    onResetToGdufe: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val haptic = rememberLyHaptic()
    val preset = TimetablePeriods.presetLabel(periods)
    val isCustom = preset != TimetablePeriods.PRESET_LABEL_GDUFE_FOSHAN
    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("节次时间") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "当前作息：$preset",
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isCustom) MaterialTheme.colorScheme.tertiary else accent,
                )
                Text(
                    "默认是广东财经大学佛山校区（三水）作息：第 1 节 08:30 开始，两小节连上不设课间（08:30–09:15 + 09:15–10:00 = 1、2 节 08:30–10:00），大节之间休息 20 分钟。点某一节即可修改起止时间，周视图、桌面卡片和课前提醒会自动按新时间重新对齐。",
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 3.dp),
                )
                if (isCustom) {
                    Spacer(Modifier.height(7.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .pressScaleOnly(pressedScale = 0.96f)
                            .clickable {
                                haptic(LyHaptic.Tap)
                                onResetToGdufe()
                            },
                    ) {
                        Os7Tag("恢复广财佛山校区作息", color = accent)
                    }
                }
                Spacer(Modifier.height(8.dp))
                periods.forEach { period ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.36f))
                            .border(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f), RoundedCornerShape(11.dp))
                            .pressScaleOnly(pressedScale = 0.98f)
                            .clickable {
                                haptic(LyHaptic.Tap)
                                onEdit(period)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "第 ${period.index} 节",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${period.startLabel} – ${period.endLabel}",
                            fontSize = 11.5.sp,
                            color = accent,
                            fontWeight = FontWeight.Medium,
                        )
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = "修改",
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(start = 6.dp).size(14.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "在广州校区（校本部）上课？校本部 08:00 开始、两小节之间课间 10 分钟，且只排 11 节（第 12 节时间以教务处通知为准）；点上面任意一节改成校本部时间即可。",
                    fontSize = 9.5.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun PasteImportDialog(
    onDismiss: () -> Unit,
    onParse: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("粘贴文本导入") },
        text = {
            Column {
                Text(
                    "把教务系统里的课表文字整段粘贴进来，每门课一行即可（时间可写具体时刻，也可写“3-4节”，默认按广财佛山校区作息换算），例如：\n周一 08:30-10:00 高等数学 励学楼302 张老师 1-16周\n周三 3-4节 大学物理 B203",
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("课表文字") },
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onParse(text) }, enabled = text.isNotBlank()) { Text("解析并预览") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun ImportPreviewDialog(
    preview: ImportPreview,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onReplace: () -> Unit,
) {
    var confirmReplace by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    LyAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("识别到 ${preview.courses.size} 门课程", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    "来源：${preview.source}${if (preview.note.isBlank()) "" else " · ${preview.note}"}",
                    fontSize = 10.sp,
                    lineHeight = 14.5.sp,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                preview.courses.forEachIndexed { index, course ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.36f))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Text(
                            "${index + 1}. ${course.name}",
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "${TimetableMath.dayLabel(course.dayOfWeek)} ${course.startLabel}–${course.endLabel}" +
                                (if (course.location.isBlank()) "" else " · ${course.location}") +
                                (if (course.teacher.isBlank()) "" else " · ${course.teacher}") +
                                (if (course.weeks.isEmpty()) "" else " · ${TimetableWeeks.label(course.weeks)}"),
                            fontSize = 10.sp,
                            lineHeight = 14.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 1.dp),
                        )
                    }
                }
                if (confirmReplace) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "确定用这 ${preview.courses.size} 门课程替换本学期全部课程？原来的课程会被清掉，此操作不可撤销。",
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { confirmReplace = false }) { Text("再想想") }
                        TextButton(onClick = onReplace) {
                            Text("确认替换", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onAdd) { Text("添加到课表") }
        },
        dismissButton = {
            TextButton(onClick = { if (confirmReplace) onReplace() else confirmReplace = true }) {
                Text("替换本学期", color = accent)
            }
        },
    )
}

// ======================================================================== 系统入口 / 工具

private fun notificationsEnabled(context: Context): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= 33) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED && NotificationManagerCompat.from(context).areNotificationsEnabled()
    } else {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}.getOrDefault(false)

private fun ignoringBattery(context: Context): Boolean = runCatching {
    val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    power.isIgnoringBatteryOptimizations(context.packageName)
}.getOrDefault(false)

/** v1.0.2：是否允许 fullScreenIntent 弹窗（Android 14+ 需单独授予「全屏通知」；更早版本声明即允许）。 */
private fun canUseFullScreenPopup(context: Context): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= 34) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.canUseFullScreenIntent()
    } else {
        true
    }
}.getOrDefault(false)

private fun openFullScreenIntentSettings(context: Context) {
    runCatching {
        if (Build.VERSION.SDK_INT >= 34) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } else {
            openNotificationSettings(context)
        }
    }.onFailure { openNotificationSettings(context) }
}

private fun openNotificationSettings(context: Context) {
    runCatching {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

private fun openExactAlarmSettings(context: Context) {
    runCatching {
        if (Build.VERSION.SDK_INT >= 31) {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } else {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }.onFailure {
        Toast.makeText(context, "打不开系统设置，请手动到系统设置里允许精确闹钟", Toast.LENGTH_SHORT).show()
    }
}

private fun openBatterySettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure {
            Toast.makeText(context, "请手动到系统设置 → 电池 → 电池优化里允许乐律课表", Toast.LENGTH_SHORT).show()
        }
    }
}

/** 请求把「自适应课表」卡片固定到桌面，返回一句给用户看的提示。 */
private fun requestPinWidget(context: Context): String {
    val manager = AppWidgetManager.getInstance(context)
    if (Build.VERSION.SDK_INT >= 26 && manager.isRequestPinAppWidgetSupported) {
        // v1.0.2：记下请求前桌面已有的卡片 id，回调里对比 id 集合来判定「是否真的加上去了」，
        // 避免部分桌面（Android 16 Pixel Launcher）加成功却不回 RESULT_OK 时误报失败。
        val beforeIds = runCatching {
            manager.getAppWidgetIds(ComponentName(context, TimetableWidgetProvider::class.java))
        }.getOrDefault(intArrayOf())
        val callback = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, PinWidgetResultReceiver::class.java)
                .putExtra(PinWidgetResultReceiver.EXTRA_BEFORE_IDS, beforeIds),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val ok = runCatching {
            manager.requestPinAppWidget(ComponentName(context, TimetableWidgetProvider::class.java), null, callback)
        }.getOrDefault(false)
        return if (ok) "已弹出「添加到桌面」确认，确认后卡片会出现在桌面，可长按拖动调整大小。"
        else "系统没有弹出确认框。请回到桌面长按空白处 → 小组件 → 乐律课表 → 自适应课表，手动添加。"
    }
    return "当前桌面不支持一键添加。请回到桌面长按空白处 → 小组件 → 乐律课表 → 自适应课表，手动添加。"
}

/**
 * 图片 Uri → Bitmap（按需降采样到最长边 ≤ 2200px，并按 EXIF 摆正方向）。
 * 全程在内存里处理，不落盘；调用方负责 recycle。
 */
private fun decodeTimetableBitmap(context: Context, uri: Uri, maxSide: Int = 2200): Bitmap? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (maxDim / sample > maxSide) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val rotation = runCatching {
        resolver.openInputStream(uri)?.use { stream ->
            when (
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            ) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
    }.getOrDefault(0f)
    if (rotation == 0f) return bitmap
    return runCatching {
        val rotated = Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            Matrix().apply { postRotate(rotation) },
            true,
        )
        if (rotated !== bitmap) bitmap.recycle()
        rotated
    }.getOrDefault(bitmap)
}