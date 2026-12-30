package com.lelv.timetable.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import com.lelv.timetable.R
import com.lelv.timetable.TimetableApp
import com.lelv.timetable.core.timetable.TimetableData
import com.lelv.timetable.core.timetable.TimetableMath
import com.lelv.timetable.data.TimetableStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.time.Instant
import java.time.ZoneId
import kotlin.math.min

/**
 * 自适应课表卡片的刷新调度：
 * - 课表变化（[TimetableStore.update]）→ 立即重绘 + 重排下一次边界闹钟；
 * - 边界闹钟（上课/下课/零点）→ 刷新后继续排下一个边界，保证「正在上课 / 下一节」
 *   在时间到达时自然切换，而不用靠高频轮询耗电；
 * - 系统日期/时区/语言变化、重启、覆盖安装 → [WidgetRefreshReceiver] 兜底。
 */
object TimetableWidgetUpdater {

    const val ACTION_TICK = "com.lelv.timetable.action.WIDGET_TICK"
    private const val REQUEST_TICK = 9201

    fun refreshAllAndSchedule(context: Context, data: TimetableData? = null) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val ids = runCatching {
            manager.getAppWidgetIds(ComponentName(appContext, TimetableWidgetProvider::class.java))
        }.getOrDefault(IntArray(0))
        val snapshotData = data ?: loadData(appContext)
        if (snapshotData == null) return
        if (ids.isEmpty()) {
            cancelTick(appContext)
            return
        }
        val snapshot = WidgetSnapshotBuilder.build(snapshotData)
        val dark = isNightMode(appContext)
        val density = appContext.resources.displayMetrics.density
        for (id in ids) {
            val options = runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
            val (widthDp, heightDp) = sizeDp(appContext, options)
            runCatching {
                // v1.0.1：桌面端只下发「内容位图」（透明底、无壳），由 RemoteViews 的圆角玻璃背景铺满格位，
                // ImageView 以 fitCenter 等比居中 —— 无论桌面报来的尺寸和实际格位差多少，都不会拉伸文字。
                val bitmap = TimetableWidgetRenderer.render(
                    snapshot,
                    widthDp,
                    heightDp,
                    density,
                    dark,
                    maxSidePx = WIDGET_MAX_SIDE_PX,
                    withShell = false,
                )
                // v1.0.2：外壳背景也按同一 dark 值显式下发（与位图成对），见 TimetableWidgetProvider.buildViews。
                val views = TimetableWidgetProvider.buildViews(appContext, bitmap, dark)
                manager.updateAppWidget(id, views)
            }
        }
        scheduleTick(appContext, nextTickAt(snapshotData, System.currentTimeMillis()))
    }

    private const val WIDGET_MAX_SIDE_PX = 2048
    private const val PREVIEW_MAX_SIDE_PX = 2160
    private const val MAX_WIDGET_W_DP = 640f
    private const val MAX_WIDGET_H_DP = 900f

    /**
     * App 内设置页的「桌面卡片」预览：只渲染内容（透明底），外壳由 Compose 的 WidgetShell 画，
     * 与桌面组件的「矢量外壳 + fitCenter 内容位图」完全同一套结构 —— 比例永远不变形。
     *
     * @param density 传 Compose 的 LocalDensity 密度，保证位图按屏幕物理像素 1:1 输出，不再被降采样后放大发虚。
     * @param maxSidePx 2160 足够覆盖 4×4 大卡片在 3.5x 屏上的 1:1 显示。
     */
    fun renderPreviewBitmap(
        context: Context,
        widthDp: Float,
        heightDp: Float,
        data: TimetableData,
        dark: Boolean = isNightMode(context),
        density: Float = context.resources.displayMetrics.density,
        maxSidePx: Int = PREVIEW_MAX_SIDE_PX,
    ): android.graphics.Bitmap {
        val snapshot = WidgetSnapshotBuilder.build(data)
        return TimetableWidgetRenderer.render(snapshot, widthDp, heightDp, density, dark, maxSidePx = maxSidePx, withShell = false)
    }

    /** 导出一张带完整外壳的位图（验收 / 选择器预览图用，等价于 App 内「外壳 + 内容」的合成结果）。 */
    fun renderShellPreviewBitmap(
        context: Context,
        widthDp: Float,
        heightDp: Float,
        data: TimetableData,
        dark: Boolean = isNightMode(context),
        density: Float = context.resources.displayMetrics.density,
        maxSidePx: Int = 1440,
    ): android.graphics.Bitmap {
        val snapshot = WidgetSnapshotBuilder.build(data)
        return TimetableWidgetRenderer.render(snapshot, widthDp, heightDp, density, dark, maxSidePx = maxSidePx, withShell = true)
    }

    fun isNightMode(context: Context): Boolean {
        val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    fun loadData(context: Context): TimetableData? {
        val app = context.applicationContext as? TimetableApp
        val fromApp = runCatching { app?.container?.timetableStore?.snapshot() }.getOrNull()
        if (fromApp != null) return fromApp
        return runCatching {
            TimetableStore(context, CoroutineScope(Dispatchers.IO)).snapshot()
        }.getOrNull()
    }

    /**
     * 读取桌面组件当前占用的 dp 尺寸。
     *
     * Android 12+ 的桌面会把「各方向下的精确尺寸」写进 [AppWidgetManager.OPTION_APPWIDGET_SIZES]，
     * 比旧的 min/max 口径准确得多（Pixel 桌面的旧口径 4×2 给的是 360×135，实际显示区域却是
     * ~360×224，会把今日课程误判成「下一节」小横条并纵向拉变形）。这里优先用精确尺寸；
     * 没有时再回退到旧口径（竖屏取 minWidth×minHeight，横屏取 max*）。
     */
    fun sizeDp(context: Context, options: Bundle?): Pair<Float, Float> {
        val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val density = context.resources.displayMetrics.density
        if (options != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sizes = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                }
            }.getOrNull()
            val picked = pickWidgetSizeDp(sizes?.map { it.width to it.height }.orEmpty(), portrait)
            if (picked != null) {
                return normalizeReportedSize(picked.first, picked.second, density)
            }
        }
        val minW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val minH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
        val maxW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0) ?: 0
        val maxH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
        var w = if (portrait) (if (minW > 0) minW else maxW) else (if (maxW > 0) maxW else minW)
        var h = if (portrait) (if (minH > 0) minH else maxH) else (if (maxH > 0) maxH else minH)
        if (w <= 0) w = 250
        if (h <= 0) h = 110
        return normalizeReportedSize(w.toFloat(), h.toFloat(), density)
    }

    /**
     * 桌面报来的尺寸兜底归一化（纯函数，可单测）。
     *
     * 背景：部分厂商桌面会把**像素**当 dp 填进 options（例如把 1080×600px 的 4×2 格位写成 1080×600），
     * 或者在旧口径里给出远超物理屏幕的数值。直接拿来渲染会让位图比例完全不对。
     * 规则：若任一边超过手机桌面卡片合理上限（宽 640dp / 高 900dp），且除以屏幕密度后落在合理区间，
     * 就按像素换算成 dp；最后统一夹到 [60, 640] × [50, 900]。
     */
    internal fun normalizeReportedSize(width: Float, height: Float, density: Float): Pair<Float, Float> {
        var w = width
        var h = height
        if (w > 0f && h > 0f && density > 1f && (w > MAX_WIDGET_W_DP || h > MAX_WIDGET_H_DP)) {
            val dw = w / density
            val dh = h / density
            if (dw >= 60f && dh >= 50f && dw <= MAX_WIDGET_W_DP && dh <= MAX_WIDGET_H_DP) {
                w = dw
                h = dh
            }
        }
        return w.coerceIn(60f, MAX_WIDGET_W_DP) to h.coerceIn(50f, MAX_WIDGET_H_DP)
    }

    /**
     * 从桌面给出的「多方向候选尺寸」里挑出当前屏幕方向对应的那一项（纯函数，可单测）。
     * 竖屏时手机/平板上的同一张卡片总是取较窄的那一档（宽度最小）；横屏时取较宽的一档（宽度最大）。
     * 不依赖列表顺序，所以各厂商桌面按什么顺序填都不会挑错。
     */
    internal fun pickWidgetSizeDp(sizes: List<Pair<Float, Float>>, portrait: Boolean): Pair<Float, Float>? {
        val valid = sizes.filter { it.first > 0f && it.second > 0f }
        if (valid.isEmpty()) return null
        return if (portrait) {
            valid.minWithOrNull(compareBy<Pair<Float, Float>> { it.first }.thenByDescending { it.second })
        } else {
            valid.maxWithOrNull(compareBy<Pair<Float, Float>> { it.first }.thenBy { it.second })
        }
    }

    /**
     * 下一次需要重绘卡片的时刻：最近的上课开始 / 下课结束 / 今天过完的零点。
     * 纯函数，便于单测。
     */
    fun nextTickAt(data: TimetableData, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        var best = Long.MAX_VALUE
        for (offset in 0..14) {
            val date = today.plusDays(offset.toLong())
            val occurrences = TimetableMath.occurrencesOn(data, date, zone)
            for (occ in occurrences) {
                if (occ.startAtMillis > nowMillis) best = min(best, occ.startAtMillis)
                if (occ.endAtMillis > nowMillis) best = min(best, occ.endAtMillis)
            }
        }
        val midnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        best = min(best, midnight)
        return best + 1_500L
    }

    private fun scheduleTick(context: Context, atMillis: Long) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, WidgetRefreshReceiver::class.java).setAction(ACTION_TICK)
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_TICK,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val canExact = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()
        runCatching {
            if (canExact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
            }
        }
    }

    fun cancelTick(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, WidgetRefreshReceiver::class.java).setAction(ACTION_TICK)
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_TICK,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pending != null) {
            manager.cancel(pending)
            pending.cancel()
        }
    }
}