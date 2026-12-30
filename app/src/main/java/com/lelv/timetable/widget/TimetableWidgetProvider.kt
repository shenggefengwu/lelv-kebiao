package com.lelv.timetable.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.lelv.timetable.R
import com.lelv.timetable.ui.MainActivity

/**
 * 「乐律课表 · 自适应课表」桌面卡片 Provider。
 *
 * 卡片支持任意方向拉伸（horizontal|vertical），每次尺寸变化由
 * [TimetableWidgetUpdater] 按当前尺寸重新渲染整张位图：
 * 尺寸小的显示「下一节 / 正在上」，中等显示「今日课程」，够大则画「整周网格」。
 */
class TimetableWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        TimetableWidgetUpdater.refreshAllAndSchedule(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        // 用户拉伸卡片：立即按新尺寸重绘（形态也会随之切换）。
        TimetableWidgetUpdater.refreshAllAndSchedule(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        // 第一张卡片放到桌面：顺手把提醒闹钟也排好，避免覆盖安装后首次使用漏排。
        TimetableWidgetUpdater.refreshAllAndSchedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        TimetableWidgetUpdater.cancelTick(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            TimetableWidgetUpdater.refreshAllAndSchedule(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.lelv.timetable.action.WIDGET_REFRESH"

        /** 课表数据变化时由 [com.lelv.timetable.data.TimetableStore] 调用。 */
        fun refreshAll(context: Context) {
            TimetableWidgetUpdater.refreshAllAndSchedule(context)
        }

        /**
         * v1.0.2：外壳背景按本次渲染的 [dark] 显式下发（light / dark 两个固定资源都不带 -night 限定符）。
         * 这样即使 App 进程被系统冻结、桌面在切系统深浅色时重新解析了 RemoteViews，外壳也不会单独变色，
         * 不会出现「浅色外壳 + 深色内容位图」的错色（文字发白看不清）。
         */
        fun buildViews(context: Context, bitmap: Bitmap, dark: Boolean): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_timetable)
            views.setImageViewBitmap(R.id.widget_timetable_image, bitmap)
            views.setInt(
                R.id.widget_timetable_root,
                "setBackgroundResource",
                if (dark) R.drawable.widget_timetable_bg_dark else R.drawable.widget_timetable_bg_light,
            )
            views.setOnClickPendingIntent(R.id.widget_timetable_root, openAppIntent(context))
            return views
        }

        private fun openAppIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .setAction(MainActivity.ACTION_OPEN_TIMETABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}