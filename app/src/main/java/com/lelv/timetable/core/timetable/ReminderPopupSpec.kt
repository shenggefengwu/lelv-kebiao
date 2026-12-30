package com.lelv.timetable.core.timetable

/**
 * v1.0.2 · 上课提醒「弹窗通知」文案与协议（纯函数，可单测）。
 *
 * 通知本体走 IMPORTANCE_HIGH 的弹窗渠道（解锁时系统直接弹横幅 heads-up），
 * 同时挂 fullScreenIntent → ReminderPopupActivity：锁屏 / 息屏时系统直接拉起全屏弹窗卡片。
 * 这里只放与 Android 框架无关的文案函数，Activity 与 Receiver 共用同一口径。
 */
object ReminderPopupSpec {

    const val KIND_SOON: String = "soon"
    const val KIND_START: String = "start"
    const val KIND_END: String = "end"
    const val KIND_TEST: String = "test"

    const val EXTRA_KIND: String = "reminder_kind"
    const val EXTRA_COURSE: String = "reminder_course"
    const val EXTRA_LOCATION: String = "reminder_location"
    const val EXTRA_START_CLOCK: String = "reminder_start_clock"
    const val EXTRA_END_CLOCK: String = "reminder_end_clock"
    const val EXTRA_MINUTES: String = "reminder_minutes"
    const val EXTRA_AUTO_MODE: String = "reminder_auto_mode"
    const val EXTRA_RESTORED: String = "reminder_restored"
    const val EXTRA_NOTIF_ID: String = "reminder_notif_id"

    /** 弹窗顶部的小标题（时段 + 距上课分钟数）。 */
    fun kicker(kind: String, minutesBefore: Int): String = when (kind) {
        KIND_START -> "上课了"
        KIND_END -> "下课了"
        KIND_TEST -> "课前提醒 · 1 分钟后上课（测试）"
        KIND_SOON -> if (minutesBefore > 0) "课前提醒 · ${minutesBefore} 分钟后上课" else "课前提醒 · 马上上课"
        else -> "上课提醒"
    }

    /** 弹窗右上角的状态药丸。 */
    fun badge(kind: String): String = when (kind) {
        KIND_START -> "正在上课"
        KIND_END -> "已下课"
        KIND_TEST -> "测试通知"
        else -> "即将上课"
    }

    /** 时间行：「18:30 – 21:05」；只有开始时间时只显示开始时间；都没有返回空串。 */
    fun timeRange(startClock: String, endClock: String): String = when {
        startClock.isNotBlank() && endClock.isNotBlank() -> "$startClock – $endClock"
        startClock.isNotBlank() -> startClock
        else -> ""
    }

    /** 地点行；没填教室时回退「教室未填」，避免弹窗出现空白行。 */
    fun locationLine(location: String): String = location.ifBlank { "教室未填" }

    /** 弹窗底部的一行说明。 */
    fun note(kind: String, autoMode: Boolean, restored: Boolean): String = when (kind) {
        KIND_START -> if (autoMode) "已按设置尝试开启课堂模式（勿扰）；如未静音请检查勿扰权限"
        else "自动课堂模式未开启，可点开课表手动进入课堂模式"
        KIND_END -> if (restored) "课堂模式已结束，勿扰已恢复" else "课堂模式已结束，请确认手机是否仍在静音"
        KIND_TEST -> "这是一条测试弹窗，用于确认上课提醒能正常弹出"
        else -> "上课时间快到了，别忘了带上课本"
    }

    /** 弹窗主按钮文字：课前/上课/下课/测试都是「知道了」。 */
    fun confirmLabel(kind: String): String = if (kind == KIND_END) "好的" else "知道了"
}
