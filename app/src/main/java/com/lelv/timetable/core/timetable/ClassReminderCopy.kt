package com.lelv.timetable.core.timetable

/**
 * 课前提醒文案的纯函数（v1.94.0）。
 *
 * 旧版在闹钟触发时仍使用配置的 leadMinutes 拼“10 分钟后上课”，
 * 一旦闹钟延迟到开课后、或用户在提醒窗口内重新排程，就会出现“上课十分钟后还提示十分钟后上课”。
 * 这里统一按“触发这一刻到上课开始还有多少分钟”计算，已开课返回 0，调用方不再发课前提醒。
 */
object ClassReminderCopy {

    /** 距上课还有多少分钟：向上取整；已经开始或已过开始时间返回 0。 */
    fun minutesBefore(startAtMillis: Long, nowMillis: Long): Int {
        val diff = startAtMillis - nowMillis
        if (diff <= 0L) return 0
        return ((diff + 59_999L) / 60_000L).toInt()
    }

    /** 课前提醒标题；minutesBefore 必须 > 0。 */
    fun soonTitle(courseName: String, minutesBefore: Int): String =
        "${minutesBefore.coerceAtLeast(1)} 分钟后上课：$courseName"

    /** 课前提醒正文；minutesBefore 必须 > 0。 */
    fun soonBody(
        minutesBefore: Int,
        startClock: String,
        location: String,
        weather: String,
    ): String {
        val where = location.ifBlank { "教室未填" }
        return "${minutesBefore.coerceAtLeast(1)} 分钟后上课 · $startClock · $where" +
            if (weather.isNotBlank()) " · $weather" else ""
    }

    /** 课前提醒展开正文。 */
    fun soonBigText(
        courseName: String,
        startClock: String,
        location: String,
        weather: String,
    ): String {
        val where = location.ifBlank { "教室未填" }
        return "课程：$courseName\n时间：$startClock\n地点：$where\n" +
            (if (weather.isNotBlank()) "天气：$weather\n" else "") +
            "\n点开可查看课表或一键进入上课模式。"
    }
}