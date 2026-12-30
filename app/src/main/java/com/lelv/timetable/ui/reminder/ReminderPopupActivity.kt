package com.lelv.timetable.ui.reminder

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import com.lelv.timetable.core.timetable.ReminderPopupSpec
import com.lelv.timetable.ui.MainActivity
import com.lelv.timetable.ui.components.LyCardTone
import com.lelv.timetable.ui.components.Os7GlassCard
import com.lelv.timetable.ui.components.Os7PillButton
import com.lelv.timetable.ui.components.Os7Tag
import com.lelv.timetable.ui.components.os7DialogEntrance
import com.lelv.timetable.ui.theme.LeLvTheme
import com.lelv.timetable.ui.theme.LocalIsDark

/**
 * v1.0.2 · 上课提醒「弹窗」页面（全屏通知 fullScreenIntent 的落点）。
 *
 * 系统行为（Android 官方 full-screen intent 规范）：
 * - 息屏 / 锁屏时：系统直接拉起本 Activity → 在锁屏之上显示玻璃弹窗卡片（亮屏、显示内容）；
 * - 正在使用手机（解锁）时：系统不拉起 Activity，而是把同一条高优先级通知弹成横幅（heads-up）。
 * 因此无论哪种场景，课前 / 上课 / 下课提醒都是「弹窗」而不是只躺在通知栏。
 *
 * 弹窗卡面沿用 App 内同一套 Os7 玻璃 + 入场动效；点「知道了」或空白处关闭并撤掉对应通知，
 * 点「打开课表」直接进入主课表。
 */
class ReminderPopupActivity : ComponentActivity() {

    private val popup = mutableStateOf<ReminderPopupData?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 锁屏 / 息屏也能直接显示在锁屏之上，并点亮屏幕（minSdk 27，直接调用即可）。
        runCatching {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        enableEdgeToEdge()
        // 弹窗盖着半透明深色遮罩，状态栏图标统一用浅色。
        runCatching {
            WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        }
        popup.value = parse(intent)
        if (popup.value == null) {
            finish()
            return
        }
        setContent {
            val data = popup.value
            if (data == null) {
                LaunchedEffect(Unit) { if (!isFinishing) finish() }
            } else {
                LeLvTheme {
                    ReminderPopupScreen(
                        data = data,
                        onDismiss = { dismiss(data) },
                        onOpenTimetable = { openTimetable(data) },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val next = parse(intent) ?: return
        popup.value = next
    }

    private fun dismiss(data: ReminderPopupData) {
        cancelNotification(data)
        if (!isFinishing) finish()
    }

    private fun openTimetable(data: ReminderPopupData) {
        cancelNotification(data)
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_OPEN_TIMETABLE)
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP,
                    ),
            )
        }
        if (!isFinishing) finish()
    }

    private fun cancelNotification(data: ReminderPopupData) {
        if (data.notifId == 0) return
        runCatching { NotificationManagerCompat.from(this).cancel(data.notifId) }
    }

    private fun parse(intent: Intent?): ReminderPopupData? {
        val i = intent ?: return null
        val kind = i.getStringExtra(ReminderPopupSpec.EXTRA_KIND) ?: return null
        return ReminderPopupData(
            kind = kind,
            courseName = i.getStringExtra(ReminderPopupSpec.EXTRA_COURSE).orEmpty().ifBlank { "课程" },
            location = i.getStringExtra(ReminderPopupSpec.EXTRA_LOCATION).orEmpty(),
            startClock = i.getStringExtra(ReminderPopupSpec.EXTRA_START_CLOCK).orEmpty(),
            endClock = i.getStringExtra(ReminderPopupSpec.EXTRA_END_CLOCK).orEmpty(),
            minutes = i.getIntExtra(ReminderPopupSpec.EXTRA_MINUTES, 0),
            autoMode = i.getBooleanExtra(ReminderPopupSpec.EXTRA_AUTO_MODE, false),
            restored = i.getBooleanExtra(ReminderPopupSpec.EXTRA_RESTORED, false),
            notifId = i.getIntExtra(ReminderPopupSpec.EXTRA_NOTIF_ID, 0),
        )
    }
}

data class ReminderPopupData(
    val kind: String,
    val courseName: String,
    val location: String,
    val startClock: String,
    val endClock: String,
    val minutes: Int,
    val autoMode: Boolean,
    val restored: Boolean,
    val notifId: Int,
)

@Composable
private fun ReminderPopupScreen(
    data: ReminderPopupData,
    onDismiss: () -> Unit,
    onOpenTimetable: () -> Unit,
) {
    BackHandler { onDismiss() }
    val dark = LocalIsDark.current
    val accent = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val scrim = if (dark) Color(0xFF02060D).copy(alpha = 0.66f) else Color(0xFF0B1B33).copy(alpha = 0.44f)
    val scrimInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    Box(
        Modifier
            .fillMaxSize()
            .background(scrim)
            .drawBehind {
                val radius = size.width * 0.95f
                val center = Offset(size.width * 0.5f, size.height * 0.38f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accent.copy(alpha = if (dark) 0.20f else 0.14f), Color.Transparent),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            }
            // 点空白处关闭；卡片自身吞掉点击，避免误触关闭。
            .clickable(interactionSource = scrimInteraction, indication = null) { onDismiss() }
            .systemBarsPadding()
            .padding(horizontal = 26.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp)
                .os7DialogEntrance()
                .clickable(interactionSource = cardInteraction, indication = null) { /* 吞掉卡片内空白点击 */ },
        ) {
            Os7GlassCard(tone = LyCardTone.AMBER, contentPadding = 22.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(accent, secondary))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Os7Tag(text = ReminderPopupSpec.badge(data.kind), color = accent)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = ReminderPopupSpec.kicker(data.kind, data.minutes),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = data.courseName,
                        fontSize = if (data.courseName.length > 16) 21.sp else 24.sp,
                        lineHeight = 31.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(14.dp))
                    val timeText = ReminderPopupSpec.timeRange(data.startClock, data.endClock)
                    if (timeText.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = timeText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.LocationOn,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = ReminderPopupSpec.locationLine(data.location),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Start,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = ReminderPopupSpec.note(data.kind, data.autoMode, data.restored),
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Os7PillButton(
                            text = ReminderPopupSpec.confirmLabel(data.kind),
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                        )
                        Os7PillButton(
                            text = "打开课表",
                            onClick = onOpenTimetable,
                            solid = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
