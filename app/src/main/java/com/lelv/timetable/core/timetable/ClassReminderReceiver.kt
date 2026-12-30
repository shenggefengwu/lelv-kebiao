package com.lelv.timetable.core.timetable

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lelv.timetable.R
import com.lelv.timetable.TimetableApp
import com.lelv.timetable.core.notify.NotificationLifecycle
import com.lelv.timetable.data.TimetableStore
import com.lelv.timetable.ui.MainActivity
import com.lelv.timetable.ui.reminder.ReminderPopupActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 课表闹钟接收器：课前提醒、上课、下课三个节点。
 *
 * v1.0.2「弹窗通知」：
 * - 所有课表提醒都走新的 IMPORTANCE_HIGH 弹窗渠道 [CHANNEL]（响铃 + 震动 + 锁屏可见，解锁时弹 heads-up 横幅）；
 * - 同时挂 fullScreenIntent → [ReminderPopupActivity]：锁屏 / 息屏时系统直接在锁屏上拉起玻璃弹窗卡片；
 * - 老渠道（v1.0.1 的 class_reminder_v115 / class_reminder_info_v115）只用于升级时清理残留通知，不再发送；
 * - 课前提醒按触发这一刻的剩余分钟动态生成，闹钟延迟到开课后直接丢弃并删掉旧通知；
 * - 所有课表通知带到期时间（NotificationLifecycle.applyExpiry），系统与应用双重兜底。
 */
class ClassReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        // 每次课表闹钟触发顺手扫一遍过期通知，避免系统延时触发后残留。
        runCatching { NotificationLifecycle.sweepExpired(appContext) }
        val name = intent.getStringExtra(ClassReminderScheduler.EXTRA_NAME).orEmpty()
        val location = intent.getStringExtra(ClassReminderScheduler.EXTRA_LOCATION).orEmpty()
        val startAt = intent.getLongExtra(ClassReminderScheduler.EXTRA_START_AT, 0L)
        val endAt = intent.getLongExtra(ClassReminderScheduler.EXTRA_END_AT, 0L)
        val snapshot = currentSnapshot(appContext)
        when (intent.action) {
            ClassReminderScheduler.ACTION_CLASS_SOON -> {
                // 关闭了「课前提醒」之后残留的旧闹钟：直接丢弃。
                if (!snapshot.settings.reminderEnabled) {
                    cancelSoonForCourse(appContext, name, startAt)
                    return
                }
                notifySoon(appContext, name, location, startAt, endAt)
            }
            ClassReminderScheduler.ACTION_CLASS_START -> {
                val now = System.currentTimeMillis()
                // 系统闹钟严重延迟（已经下课）时不再补发「上课了」，只重排下一节。
                if (endAt > 0L && now >= endAt) {
                    ClassReminderScheduler.scheduleNext(appContext, snapshot)
                    return
                }
                val auto = snapshot.settings.autoClassMode
                if (snapshot.settings.reminderEnabled) {
                    notifyClass(appContext, name, location, auto, endAt)
                } else {
                    cancelSoonForCourse(appContext, name, startAt)
                }
                if (auto && snapshot.settings.reminderEnabled) {
                    val applied = ClassModeController.start(
                        context = appContext,
                        courseName = name,
                        location = location,
                        endsAt = endAt,
                        auto = true,
                    )
                    if (!applied) {
                        // 没有勿扰权限：明确提示，不假装已静音。
                        notifyNoDnd(appContext, name)
                    }
                }
            }
            ClassReminderScheduler.ACTION_CLASS_END -> {
                val now = System.currentTimeMillis()
                val mode = ClassModeController.state(appContext)
                // 连堂/拖堂时下一节的开始可能已经接管课堂模式，只结束属于本节的课堂模式。
                val belongsToThisCourse = mode.active && (
                    endAt <= 0L || mode.endsAt == endAt || mode.courseName == name
                )
                if (belongsToThisCourse) {
                    val restored = ClassModeController.stop(appContext)
                    // 闹钟延迟超过 20 分钟就不再补「下课了」卡片，避免在下一节课中途冒出旧状态。
                    if (endAt <= 0L || now - endAt <= 20 * 60_000L) {
                        notifyClassEnded(appContext, name, restored, startAt, endAt)
                    }
                }
                ClassReminderScheduler.scheduleNext(appContext, snapshot)
            }
        }
    }

    companion object {

        /** v1.0.2：弹窗提醒渠道（IMPORTANCE_HIGH：响铃 + 震动 + 横幅 heads-up + 锁屏可见）。 */
        const val CHANNEL = "class_reminder_popup_v102"

        /** v1.0.1 及之前的旧渠道：只清理残留，不再发送。 */
        const val CHANNEL_LEGACY = "class_reminder_v115"

        /** v1.0.1 及之前的低优先级状态渠道：只清理残留，不再发送。 */
        const val CHANNEL_SILENT = "class_reminder_info_v115"

        private val ALL_CHANNELS = arrayOf(CHANNEL, CHANNEL_LEGACY, CHANNEL_SILENT)

        /** 弹窗页展示所需的最小数据（由 Receiver 填入 Intent → ReminderPopupActivity）。 */
        data class PopupPayload(
            val kind: String,
            val courseName: String,
            val location: String,
            val startClock: String = "",
            val endClock: String = "",
            val minutes: Int = 0,
            val autoMode: Boolean = false,
            val restored: Boolean = false,
        )

        private fun soonId(name: String, startAt: Long): Int = ("soon-$name-$startAt").hashCode()

        private fun clockOf(millis: Long): String =
            if (millis <= 0L) "" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

        private fun currentSnapshot(context: Context): TimetableData {
            val app = context.applicationContext as? TimetableApp
            return runCatching { app?.container?.timetableStore?.snapshot() }.getOrNull()
                ?: runCatching { TimetableStore(context, CoroutineScope(Dispatchers.IO)).snapshot() }
                    .getOrDefault(TimetableData())
        }

        /** 取消指定课程的课前提醒（由调度器在课堂进行中调用）。 */
        fun cancelSoonForCourse(context: Context, occurrence: CourseOccurrence) {
            cancelSoonForCourse(context, occurrence.course.name, occurrence.startAtMillis)
        }

        fun cancelSoonForCourse(context: Context, name: String, startAt: Long) {
            runCatching {
                val manager = NotificationManagerCompat.from(context)
                manager.cancel(soonId(name, startAt))
                // 兜底：旧版本/课程名变动留下的同一课程课前提醒，一并按标题扫掉。
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                val active = runCatching { nm?.activeNotifications?.toList().orEmpty() }
                    .getOrDefault(emptyList())
                for (sbn in active) {
                    if (sbn.packageName != context.packageName) continue
                    if (sbn.notification?.channelId !in ALL_CHANNELS) continue
                    val title = sbn.notification.extras
                        ?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                    val isSoon = title.contains("分钟后上课") || title.contains("马上上课")
                    if (!isSoon || !title.contains(name)) continue
                    if (sbn.tag == null) manager.cancel(sbn.id) else manager.cancel(sbn.tag, sbn.id)
                }
            }
        }

        fun notifySoon(context: Context, occurrence: CourseOccurrence) {
            notifySoon(
                context = context,
                name = occurrence.course.name,
                location = occurrence.course.location,
                startAt = occurrence.startAtMillis,
                endAt = occurrence.endAtMillis,
            )
        }

        fun notifySoon(context: Context, name: String, location: String, startAt: Long, endAt: Long = 0L) {
            val appContext = context.applicationContext
            val now = System.currentTimeMillis()
            val minutes = ClassReminderCopy.minutesBefore(startAt, now)
            // 已开课（例如闹钟被系统延迟）绝不再提示“X 分钟后上课”，并把旧通知撤掉。
            if (minutes <= 0) {
                cancelSoonForCourse(appContext, name, startAt)
                return
            }
            // 同一时刻只保留一条课前提醒，避免多节/多轮调度堆在通知栏。
            cancelAllSoon(appContext)
            val whenLabel = clockOf(startAt)
            val endLabel = clockOf(endAt)
            val title = ClassReminderCopy.soonTitle(name, minutes)
            val text = ClassReminderCopy.soonBody(
                minutesBefore = minutes,
                startClock = whenLabel,
                location = location,
                weather = "",
            )
            val big = ClassReminderCopy.soonBigText(
                courseName = name,
                startClock = whenLabel,
                location = location,
                weather = "",
            )
            // 最晚到上课那一刻自动消失；上课闹钟触发时还会主动取消并换成「上课了」。
            post(
                context = appContext,
                id = soonId(name, startAt),
                title = title,
                body = text,
                big = big,
                channel = CHANNEL,
                high = true,
                expiresAt = startAt,
                popup = PopupPayload(
                    kind = ReminderPopupSpec.KIND_SOON,
                    courseName = name,
                    location = location,
                    startClock = whenLabel,
                    endClock = endLabel,
                    minutes = minutes,
                ),
            )
        }

        private fun cancelAllSoon(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val active = runCatching { manager.activeNotifications?.toList().orEmpty() }
                .getOrDefault(emptyList())
            for (sbn in active) {
                if (sbn.packageName != context.packageName) continue
                if (sbn.notification?.channelId !in ALL_CHANNELS) continue
                val title = sbn.notification.extras
                    ?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                if (!title.contains("分钟后上课") && !title.contains("马上上课")) continue
                runCatching {
                    if (sbn.tag == null) manager.cancel(sbn.id) else manager.cancel(sbn.tag, sbn.id)
                }
            }
        }

        private fun notifyClass(
            context: Context,
            name: String,
            location: String,
            autoMode: Boolean,
            endAt: Long,
        ) {
            val now = System.currentTimeMillis()
            // 新状态覆盖所有旧课表状态：清掉上一节的「上课了/下课了」和本节的课前提醒。
            cancelAllClassNotifications(context)
            val where = location.ifBlank { "教室未填" }
            val endLabel = clockOf(endAt)
            post(
                context = context,
                id = ("start-$name-$now").hashCode(),
                title = "上课了：$name",
                body = where,
                big = "课程：$name\n地点：$where\n\n" +
                    if (autoMode) {
                        "已按设置尝试开启自动课堂模式；如果没有静音，请检查系统「勿扰权限」。"
                    } else {
                        "自动课堂模式未开启；可点开课表手动进入课堂模式。"
                    },
                channel = CHANNEL,
                high = true,
                expiresAt = now + 30 * 60_000L,
                popup = PopupPayload(
                    kind = ReminderPopupSpec.KIND_START,
                    courseName = name,
                    location = location,
                    startClock = clockOf(now),
                    endClock = endLabel,
                    autoMode = autoMode,
                ),
            )
        }

        private fun notifyNoDnd(context: Context, name: String) {
            val now = System.currentTimeMillis()
            val dndIntent = PendingIntent.getActivity(
                context,
                ("nodnd-settings-$name").hashCode(),
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            post(
                context = context,
                id = ("nodnd-$name").hashCode(),
                title = "上课模式未静音",
                body = "缺少勿扰权限，点此去系统设置开启",
                big = "「乐律课表」没有「勿扰访问」权限，无法把手机切到仅重要联系人。\n" +
                    "这不是静音成功——点本通知去系统设置授权后再试。",
                channel = CHANNEL,
                high = true,
                expiresAt = now + 30 * 60_000L,
                contentIntent = dndIntent,
            )
        }

        private fun notifyClassEnded(
            context: Context,
            name: String,
            restored: Boolean,
            startAt: Long = 0L,
            endAt: Long = 0L,
        ) {
            val now = System.currentTimeMillis()
            cancelAllClassNotifications(context)
            post(
                context = context,
                id = ("end-$name-$now").hashCode(),
                title = "下课了：$name",
                body = if (restored) "勿扰已恢复" else "请检查手机是否仍在静音",
                big = if (restored) {
                    "课堂模式已结束，勿扰过滤器已恢复到上课前的状态。"
                } else {
                    "课堂模式已结束，但没有勿扰权限，未能自动恢复。请下拉控制中心确认。"
                },
                channel = CHANNEL,
                high = true,
                expiresAt = now + 20 * 60_000L,
                popup = PopupPayload(
                    kind = ReminderPopupSpec.KIND_END,
                    courseName = name,
                    location = "",
                    startClock = clockOf(startAt),
                    endClock = clockOf(endAt),
                    restored = restored,
                ),
            )
        }

        /** 设置页「发送测试通知」：立刻发一条样例课前提醒，验证通知权限、弹窗渠道与全屏弹窗是否正常。 */
        fun notifyTest(context: Context) {
            val appContext = context.applicationContext
            val now = System.currentTimeMillis()
            post(
                context = appContext,
                id = ("test-reminder").hashCode(),
                title = "1 分钟后上课：高等数学（测试）",
                body = "1 分钟后上课 · 08:30 · 励学楼 302",
                big = "课程：高等数学（测试）\n时间：08:30\n地点：励学楼 302\n\n" +
                    "这是一条测试通知，用于确认「乐律课表」的上课提醒能正常弹出。",
                channel = CHANNEL,
                high = true,
                expiresAt = now + 5 * 60_000L,
                popup = PopupPayload(
                    kind = ReminderPopupSpec.KIND_TEST,
                    courseName = "高等数学（测试）",
                    location = "励学楼 302",
                    startClock = "08:30",
                    endClock = "10:00",
                    minutes = 1,
                ),
            )
        }

        private fun cancelAllClassNotifications(context: Context) {
            ALL_CHANNELS.forEach { NotificationLifecycle.cancelChannel(context, it) }
        }

        /** v1.0.2：弹窗渠道只建一次；重要性 / 响铃 / 震动 / 锁屏可见全部在创建时确定。 */
        private fun ensurePopupChannel(manager: NotificationManager) {
            if (Build.VERSION.SDK_INT < 26) return
            if (manager.getNotificationChannel(CHANNEL) != null) return
            val channel = NotificationChannel(
                CHANNEL,
                "上课弹窗提醒",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "课前提醒、上课、下课以弹窗（解锁时横幅 heads-up，锁屏/息屏时全屏弹窗卡片）形式提醒；" +
                    "可单独关闭，不影响课堂模式本身"
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 160L, 90L, 160L)
                enableLights(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setShowBadge(true)
            }
            runCatching { manager.createNotificationChannel(channel) }
        }

        private fun popupPendingIntent(context: Context, notifId: Int, popup: PopupPayload): PendingIntent? = runCatching {
            val intent = Intent(context, ReminderPopupActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP,
                )
                putExtra(ReminderPopupSpec.EXTRA_KIND, popup.kind)
                putExtra(ReminderPopupSpec.EXTRA_COURSE, popup.courseName)
                putExtra(ReminderPopupSpec.EXTRA_LOCATION, popup.location)
                putExtra(ReminderPopupSpec.EXTRA_START_CLOCK, popup.startClock)
                putExtra(ReminderPopupSpec.EXTRA_END_CLOCK, popup.endClock)
                putExtra(ReminderPopupSpec.EXTRA_MINUTES, popup.minutes)
                putExtra(ReminderPopupSpec.EXTRA_AUTO_MODE, popup.autoMode)
                putExtra(ReminderPopupSpec.EXTRA_RESTORED, popup.restored)
                putExtra(ReminderPopupSpec.EXTRA_NOTIF_ID, notifId)
            }
            PendingIntent.getActivity(
                context,
                notifId xor 0x51A7,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }.getOrNull()

        private fun post(
            context: Context,
            id: Int,
            title: String,
            body: String,
            big: String,
            channel: String,
            high: Boolean,
            expiresAt: Long,
            contentIntent: PendingIntent? = null,
            popup: PopupPayload? = null,
        ) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (channel == CHANNEL) {
                ensurePopupChannel(manager)
            } else if (Build.VERSION.SDK_INT >= 26 && manager.getNotificationChannel(channel) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(channel, "课堂状态", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "课表状态提示"
                    },
                )
            }
            val resolvedIntent = contentIntent ?: PendingIntent.getActivity(
                context,
                id,
                Intent(context, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_OPEN_TIMETABLE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val builder = NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(big))
                .setContentIntent(resolvedIntent)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
            if (high) {
                // 弹窗通知：最高优先级 + 响铃 / 震动 / 亮灯 + 锁屏完全可见；
                // 解锁使用时系统按 heads-up 横幅弹出，锁屏/息屏时由 fullScreenIntent 拉起弹窗卡片。
                builder
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setWhen(System.currentTimeMillis())
                    .setShowWhen(true)
            } else {
                builder.setPriority(NotificationCompat.PRIORITY_LOW)
            }
            if (popup != null) {
                popupPendingIntent(context, id, popup)?.let { builder.setFullScreenIntent(it, true) }
            }
            NotificationLifecycle.applyExpiry(builder, expiresAt)
            val notification = builder.build()
            runCatching { manager.notify(id, notification) }
        }
    }
}
