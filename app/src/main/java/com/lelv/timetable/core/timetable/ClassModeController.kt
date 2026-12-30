package com.lelv.timetable.core.timetable

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import com.lelv.timetable.data.TimetableStore
import java.time.LocalDate
import java.time.ZoneId

/**
 * 上课模式（v1.15 / 研究文档 v1.13）。
 *
 * 设计原则（文档原话）：
 * - 有勿扰权限才切「仅重要联系人」，没有权限就打开系统勿扰页，**绝不假装静音**；
 * - 记录开始/结束时间，到点恢复原过滤器；
 * - 课后提示恢复，不静默改用户设置。
 *
 * 这里不持有 Activity，全部用系统服务；状态的持久化放在 SharedPreferences，进程被杀后
 * 仍能在下次启动时把勿扰恢复回去（避免用户手机一直静音）。
 */
object ClassModeController {

    private const val PREFS = "class_mode_v115"
    private const val KEY_ACTIVE = "active"
    private const val KEY_COURSE = "course"
    private const val KEY_LOCATION = "location"
    private const val KEY_STARTED_AT = "started_at"
    private const val KEY_ENDS_AT = "ends_at"
    private const val KEY_PREV_FILTER = "prev_filter"
    private const val KEY_AUTO = "auto"

    data class State(
        val active: Boolean = false,
        val courseName: String = "",
        val location: String = "",
        val startedAt: Long = 0L,
        val endsAt: Long = 0L,
        val auto: Boolean = false,
    ) {
        val remainingMinutes: Long
            get() = if (active && endsAt > System.currentTimeMillis()) {
                (endsAt - System.currentTimeMillis()) / 60_000L
            } else {
                0L
            }
    }

    fun state(context: Context): State {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return State(
            active = prefs.getBoolean(KEY_ACTIVE, false),
            courseName = prefs.getString(KEY_COURSE, "").orEmpty(),
            location = prefs.getString(KEY_LOCATION, "").orEmpty(),
            startedAt = prefs.getLong(KEY_STARTED_AT, 0L),
            endsAt = prefs.getLong(KEY_ENDS_AT, 0L),
            auto = prefs.getBoolean(KEY_AUTO, false),
        )
    }

    fun hasDndAccess(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.isNotificationPolicyAccessGranted
    }.getOrDefault(false)

    fun openDndSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /**
     * 开始上课模式。
     *
     * @return true 表示已切到「仅重要联系人」；false 表示没有勿扰权限，调用方必须提示用户
     *         去系统页开启，而不是显示“已静音”。
     */
    fun start(
        context: Context,
        courseName: String,
        location: String = "",
        endsAt: Long = 0L,
        auto: Boolean = false,
    ): Boolean {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = runCatching { manager.currentInterruptionFilter }.getOrDefault(NotificationManager.INTERRUPTION_FILTER_ALL)
        val applied = hasDndAccess(context) && runCatching {
            manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            true
        }.getOrDefault(false)
        prefs.edit()
            .putBoolean(KEY_ACTIVE, true)
            .putString(KEY_COURSE, courseName.take(40))
            .putString(KEY_LOCATION, location.take(40))
            .putLong(KEY_STARTED_AT, System.currentTimeMillis())
            .putLong(KEY_ENDS_AT, endsAt)
            .putInt(KEY_PREV_FILTER, previous)
            .putBoolean(KEY_AUTO, auto)
            .apply()
        return applied
    }

    /** 结束上课模式并恢复原勿扰过滤器；返回是否恢复成功。 */
    fun stop(context: Context): Boolean {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getInt(KEY_PREV_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL)
        val restored = if (hasDndAccess(context)) {
            runCatching {
                manager.setInterruptionFilter(previous)
                true
            }.getOrDefault(false)
        } else {
            false
        }
        prefs.edit()
            .putBoolean(KEY_ACTIVE, false)
            .putLong(KEY_ENDS_AT, System.currentTimeMillis())
            .apply()
        return restored
    }

    /** 进程重启/开机后调用：如果上次没正常结束，恢复勿扰，避免手机一直静音。 */
    fun recoverIfStale(context: Context) {
        val current = state(context)
        if (!current.active) return
        // 已超过结束时间 10 分钟，或已跨天，直接恢复。
        val stale = current.endsAt > 0 && System.currentTimeMillis() > current.endsAt + 10 * 60_000L
        val crossDay = current.startedAt > 0 &&
            java.time.Instant.ofEpochMilli(current.startedAt).atZone(ZoneId.systemDefault()).toLocalDate() != LocalDate.now()
        if (stale || crossDay) stop(context)
    }

    /** 供今日简报/首页读取：上一节课的时长。 */
    fun lastDurationMinutes(context: Context): Long {
        val s = state(context)
        if (s.startedAt <= 0 || s.endsAt <= s.startedAt) return 0
        return (s.endsAt - s.startedAt) / 60_000L
    }
}
