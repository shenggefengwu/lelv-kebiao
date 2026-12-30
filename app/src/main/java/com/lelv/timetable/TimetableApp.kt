package com.lelv.timetable

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import com.lelv.timetable.core.timetable.ClassReminderScheduler
import com.lelv.timetable.data.TimetableStore
import com.lelv.timetable.widget.TimetableWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * 乐律课表（独立课表版）的轻量容器。
 *
 * 只保留时间表相关的两件事：
 * - [timetableStore]：加密落盘的课表数据（与乐律管家课表模块同一份模型与算法）；
 * - 启动/重建时把课前提醒与桌面卡片刷新重排一遍，保证覆盖安装、重启后状态一致。
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val timetableStore: TimetableStore = TimetableStore(appContext, appScope)

    init {
        val snapshot = runCatching { timetableStore.snapshot() }.getOrNull()
        if (snapshot != null) {
            runCatching { ClassReminderScheduler.reschedule(appContext, snapshot) }
            runCatching { TimetableWidgetUpdater.refreshAllAndSchedule(appContext, snapshot) }
        }
    }
}

class TimetableApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 系统切换深色/浅色（或旋转屏幕、切换语言）时，只要进程还活着就立刻按新主题重绘桌面卡片，
        // 不用等下一次上下课边界闹钟，也不用等用户重新打开 App。
        runCatching { TimetableWidgetUpdater.refreshAllAndSchedule(this) }
    }
}