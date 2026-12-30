package com.lelv.timetable.core.timetable

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.lelv.timetable.data.TimetableStore
import java.time.ZoneId

/**
 * 课前提醒调度（v1.0：从乐律管家课表模块拆出，去掉定位联动，保留课前/上课/下课三个节点）。
 *
 * 每节课只挂「下一次」的闹钟，响过之后由接收器再排下一节，避免一次性写 7×N 个
 * PendingIntent 把闹钟配额吃光：
 * - 区分“正在上的课”和“下一节尚未开始的课”，上课中重排也会保留当前课的「下课」闹钟；
 * - 处于提醒窗口时由接收器按触发时刻动态计算剩余分钟，不写死配置的 leadMinutes；
 * - 已开始/已结束的课不会再挂课前提醒；
 * - 设置页关闭「课前提醒」后撤掉全部闹钟，不再通知。
 */
object ClassReminderScheduler {

    const val ACTION_CLASS_SOON = "com.lelv.timetable.action.CLASS_SOON"
    const val ACTION_CLASS_START = "com.lelv.timetable.action.CLASS_START"
    const val ACTION_CLASS_END = "com.lelv.timetable.action.CLASS_END"

    private const val REQUEST_SOON = 9101
    private const val REQUEST_START = 9102
    private const val REQUEST_END = 9103

    fun reschedule(context: Context, data: TimetableData? = null) {
        runCatching {
            // 刚写完课表时磁盘可能还在异步落盘，优先用调用方传进来的内存快照，
            // 否则会按旧课表重排闹钟（停课仍提醒 / 调课不提醒）。
            val snapshot = data ?: TimetableStore(
                context,
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO),
            ).snapshot()
            val now = System.currentTimeMillis()
            ClassModeController.recoverIfStale(context)
            scheduleNext(context, snapshot, now)
        }
    }

    fun scheduleNext(context: Context, data: TimetableData, now: Long = System.currentTimeMillis()) {
        // 先撤掉上一轮的三颗闹钟，再按最新课表重排。
        // 否则停课/调课后 next 变晚或为空时，旧闹钟仍会按原时间响。
        cancelScheduled(context)
        if (!data.settings.reminderEnabled) return
        if (data.courses.isEmpty()) return
        val leadMinutes = data.settings.reminderLeadMinutes.coerceIn(5, 30)
        val current = TimetableMath.current(data, now)
        val upcoming = TimetableMath.next(data, now)

        // 当前正在上的课：保留/重挂「下课」闹钟，并清掉它的旧课前提醒，
        // 避免课堂进行中通知栏还挂着“10 分钟后上课”。
        if (current != null) {
            ClassReminderReceiver.cancelSoonForCourse(context, current)
            if (current.endAtMillis > now) {
                setAlarm(
                    context,
                    current.endAtMillis + 60_000L,
                    ACTION_CLASS_END,
                    current,
                    requestCode = REQUEST_END,
                )
            }
        }

        // 下一节尚未开始的课：按提醒窗口挂「课前」与「上课」闹钟。
        if (upcoming != null) {
            val remindAt = upcoming.startAtMillis - leadMinutes * 60_000L
            if (remindAt > now) {
                setAlarm(context, remindAt, ACTION_CLASS_SOON, upcoming, requestCode = REQUEST_SOON)
            } else if (upcoming.startAtMillis > now) {
                // 已经进入提醒窗口：立刻提示一次，文案按此刻剩余分钟动态计算。
                ClassReminderReceiver.notifySoon(context, upcoming)
            }
            if (upcoming.startAtMillis > now) {
                setAlarm(context, upcoming.startAtMillis, ACTION_CLASS_START, upcoming, requestCode = REQUEST_START)
            }
            // 当前没有课在上的时候由这里负责下一节的「下课」；若正在上课，
            // 当前课的「下课」闹钟触发后会再调用 scheduleNext 重新排下一节。
            if (current == null && upcoming.endAtMillis > now) {
                setAlarm(
                    context,
                    upcoming.endAtMillis + 60_000L,
                    ACTION_CLASS_END,
                    upcoming,
                    requestCode = REQUEST_END,
                )
            }
        }
    }

    fun cancelScheduled(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        listOf(
            ACTION_CLASS_SOON to REQUEST_SOON,
            ACTION_CLASS_START to REQUEST_START,
            ACTION_CLASS_END to REQUEST_END,
        ).forEach { (action, code) ->
            val intent = Intent(context, ClassReminderReceiver::class.java).setAction(action)
            val pending = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (pending != null) {
                manager.cancel(pending)
                pending.cancel()
            }
        }
    }

    /** 是否具备精确闹钟能力（Android 12+ 需要用户在系统里允许「闹钟和提醒」）。 */
    fun canScheduleExact(context: Context): Boolean {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()
    }

    private fun setAlarm(context: Context, at: Long, action: String, occurrence: CourseOccurrence, requestCode: Int) {
        if (at <= System.currentTimeMillis()) return
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ClassReminderReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_NAME, occurrence.course.name)
            putExtra(EXTRA_LOCATION, occurrence.course.location)
            putExtra(EXTRA_START_AT, occurrence.startAtMillis)
            putExtra(EXTRA_END_AT, occurrence.endAtMillis)
            putExtra(EXTRA_DAY, occurrence.course.dayOfWeek)
            putExtra(EXTRA_START_MINUTE, occurrence.course.startMinute)
            putExtra(EXTRA_COURSE_ID, occurrence.course.id)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val canExact = canScheduleExact(context)
        runCatching {
            if (canExact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        }
    }

    fun zone(): ZoneId = ZoneId.systemDefault()

    const val EXTRA_NAME = "course_name"
    const val EXTRA_LOCATION = "course_location"
    const val EXTRA_START_AT = "course_start_at"
    const val EXTRA_END_AT = "course_end_at"
    const val EXTRA_DAY = "course_day"
    const val EXTRA_START_MINUTE = "course_start_minute"
    const val EXTRA_COURSE_ID = "course_id"
}