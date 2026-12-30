package com.lelv.timetable.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * 一键「添加到桌面」的结果回调：只给一句轻提示，不改任何数据。
 *
 * v1.0.2：部分桌面（实测 Android 16 Pixel Launcher）确认添加后**已经把卡片放上桌面**，
 * 但回调里既不带 RESULT_OK 也不带 EXTRA_APPWIDGET_ID，v1.0.1 会误报「没有添加成功」。
 * 现在请求前把已有的桌面卡片 id 列表塞进回调（[EXTRA_BEFORE_IDS]），回调时对比
 * AppWidgetManager 里的当前 id：多出一张卡就算成功，用户点取消（id 没变）才算失败。
 */
class PinWidgetResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val before = intent.getIntArrayExtra(EXTRA_BEFORE_IDS)?.toSet().orEmpty()
        val current = runCatching {
            AppWidgetManager.getInstance(appContext)
                .getAppWidgetIds(ComponentName(appContext, TimetableWidgetProvider::class.java))
                .toSet()
        }.getOrDefault(emptySet())
        val added = current.any { it !in before }
        val ok = resultCode == Activity.RESULT_OK || widgetId != AppWidgetManager.INVALID_APPWIDGET_ID || added
        runCatching {
            Toast.makeText(
                appContext,
                if (ok) "已把自适应课表放到桌面，可随意拉伸" else "没有添加成功，请在桌面长按手动添加",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    companion object {
        /** 发请求前桌面上已有的卡片 id，用于回调时判断「是不是真的多了一张」。 */
        const val EXTRA_BEFORE_IDS = "com.lelv.timetable.extra.BEFORE_WIDGET_IDS"
    }
}
