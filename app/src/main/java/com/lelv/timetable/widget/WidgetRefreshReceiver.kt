package com.lelv.timetable.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lelv.timetable.core.timetable.ClassReminderScheduler

/**
 * 系统事件兜底：开机、覆盖安装、日期/时间/时区/语言变化以及边界闹钟触发时，
 * 重新渲染桌面卡片并重排课前提醒（时间变了，原闹钟时刻就不准了）。
 */
class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        runCatching { TimetableWidgetUpdater.refreshAllAndSchedule(appContext) }
        if (intent.action != Intent.ACTION_LOCALE_CHANGED) {
            runCatching { ClassReminderScheduler.reschedule(appContext) }
        }
    }
}