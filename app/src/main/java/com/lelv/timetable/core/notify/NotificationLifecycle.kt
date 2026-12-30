package com.lelv.timetable.core.notify

import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import androidx.core.app.NotificationCompat

/**
 * 时效性通知的统一生命周期工具（v1.94.0）。
 *
 * 目标：上课、天气、用眼/久坐、打卡、习惯建议、自动化提醒、轻待办等“只在当时有用”的通知，
 * 既能被系统按 TTL 自动移除，也能在应用启动、守护服务 tick、通知动作发生时清扫残留，
 * 避免旧版本升级后或系统延迟触发后把过期提醒一直堆在通知栏。
 */
object NotificationLifecycle {

    /** 写入通知 extras 的绝对到期时间（毫秒时间戳）；清扫时据此判断。 */
    const val EXTRA_EXPIRES_AT = "com.lelv.timetable.extra.EXPIRES_AT"

    /** 通知没有 expires extra 时的兜底最大存活时间（仅对已知的时效性渠道生效）。 */
    fun transientChannelMaxAgeMs(channelId: String?): Long? = when (channelId) {
        // 课堂：v1.0.2 弹窗渠道 + v1.0.1 旧渠道；课前提醒在开课时立即取消，状态通知 30 分钟后无意义。
        "class_reminder_popup_v102", "class_reminder_v115", "class_reminder_info_v115" -> 30 * 60_000L
        // 主动服务
        "proactive_chat_v14", "proactive_task_v14", "proactive_info_v14" -> 12 * 3600_000L
        "scenario_arbiter_v115" -> 12 * 3600_000L
        // 规则提醒（护眼/久坐/应用时长）：新通知自带 TTL；旧通知兜底 1 小时。
        "behavior_reminder" -> 60 * 60_000L
        // 智能建议（“该打开某应用了？”）只在当下时段有意义。
        "smart_suggestion" -> 2 * 3600_000L
        // 轻待办到点提醒跨半天仍可补看。
        "reminder_v112" -> 12 * 3600_000L
        // 自动化规则发出的“该打卡/该打开……”提醒。
        "automation_rules" -> 6 * 3600_000L
        // 早晚简报。
        "today_brief_v115" -> 12 * 3600_000L
        // 定时消息结果通知。
        "scheduled_message_v118" -> 12 * 3600_000L
        // 电脑通知。
        "pc_notify" -> 12 * 3600_000L
        else -> null
    }

    /** 纯函数：给定到期时间、发布时间与渠道，判断一条通知此刻是否已经过期。 */
    fun isExpired(
        expiresAt: Long,
        postTime: Long,
        channelId: String?,
        now: Long,
    ): Boolean {
        if (expiresAt > 0L) return now >= expiresAt
        val maxAge = transientChannelMaxAgeMs(channelId) ?: return false
        return postTime > 0L && now - postTime > maxAge
    }

    /** 给 builder 挂上系统级自动移除与自身清扫用的绝对到期时间。 */
    fun applyExpiry(
        builder: NotificationCompat.Builder,
        expiresAt: Long,
        now: Long = System.currentTimeMillis(),
    ): NotificationCompat.Builder {
        val ttl = (expiresAt - now).coerceAtLeast(1_000L)
        builder.setTimeoutAfter(ttl)
        builder.addExtras(Bundle().apply { putLong(EXTRA_EXPIRES_AT, expiresAt) })
        return builder
    }

    /** 距 now 还有 ttlMillis 到期；ttl 小于 1 秒按 1 秒处理，避免系统把通知立即清掉。 */
    fun expiresIn(ttlMillis: Long, now: Long = System.currentTimeMillis()): Long =
        now + ttlMillis.coerceAtLeast(1_000L)

    /**
     * 清扫本应用已过期或长期残留的时效性通知。
     *
     * @return 本次取消的通知数量。
     */
    fun sweepExpired(context: Context, now: Long = System.currentTimeMillis()): Int {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return 0
        val active = runCatching { manager.activeNotifications?.toList().orEmpty() }
            .getOrDefault(emptyList())
        var removed = 0
        for (sbn in active) {
            if (sbn.packageName != context.packageName) continue
            val extras = sbn.notification?.extras
            val expiresAt = extras?.getLong(EXTRA_EXPIRES_AT, 0L) ?: 0L
            val channelId = sbn.notification?.channelId
            if (!isExpired(expiresAt, sbn.postTime, channelId, now)) continue
            val ok = runCatching {
                if (sbn.tag == null) manager.cancel(sbn.id) else manager.cancel(sbn.tag, sbn.id)
                true
            }.getOrDefault(false)
            if (ok) removed++
        }
        return removed
    }

    /** 取消本应用某个时效性渠道的全部通知；用于新状态覆盖旧状态，避免同类通知堆积。 */
    fun cancelChannel(context: Context, channelId: String, exceptId: Int? = null): Int {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return 0
        val active = runCatching { manager.activeNotifications?.toList().orEmpty() }
            .getOrDefault(emptyList())
        var removed = 0
        for (sbn in active) {
            if (sbn.packageName != context.packageName) continue
            if (sbn.notification?.channelId != channelId) continue
            if (exceptId != null && sbn.id == exceptId && sbn.tag == null) continue
            val ok = runCatching {
                if (sbn.tag == null) manager.cancel(sbn.id) else manager.cancel(sbn.tag, sbn.id)
                true
            }.getOrDefault(false)
            if (ok) removed++
        }
        return removed
    }
}