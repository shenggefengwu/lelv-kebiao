package com.lelv.timetable.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import com.lelv.timetable.TimetableApp
import com.lelv.timetable.widget.TimetableWidgetRenderer
import com.lelv.timetable.widget.TimetableWidgetUpdater
import com.lelv.timetable.widget.WidgetSnapshot
import com.lelv.timetable.widget.WidgetSnapshotBuilder
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 仅 debug 变体的验收工具（release 构建不含此文件）：
 * adb shell am broadcast -a com.lelv.timetable.debug.DUMP_PREVIEWS -n com.lelv.timetable/.debug.DebugPreviewReceiver
 *
 * 用真实数据把桌面卡片的各个形态（HERO / AGENDA / WEEK、浅色 / 深色、常见与极限尺寸）
 * 直接渲染成 PNG 写到 /sdcard/Android/data/com.lelv.timetable/files/previews/，
 * 供 `adb pull` 后逐张检查；同时也能拿其中一张当桌面组件选择器里的预览图。
 *
 * 额外附带一组「08:30 正在上课」时刻的渲染（--ei at_hour 8 --ei at_minute 30 可改时刻），
 * 用来验收「正在上课」高亮与「09:35 下课」文案。
 */
class DebugPreviewReceiver : BroadcastReceiver() {

    private data class Spec(val file: String, val w: Float, val h: Float, val dark: Boolean)

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? TimetableApp ?: return
        if (intent.action == ACTION_DUMP_WIDGET_STATE) {
            dumpWidgetState(context)
            return
        }
        val data = runCatching { app.container.timetableStore.snapshot() }.getOrNull() ?: return
        val dir = File(context.getExternalFilesDir(null), "previews").apply { mkdirs() }
        val density = context.resources.displayMetrics.density
        val nowSnap = WidgetSnapshotBuilder.build(data)

        val atHour = intent.getIntExtra("at_hour", 8)
        val atMinute = intent.getIntExtra("at_minute", 30)
        val atMillis = LocalDate.now().atTime(LocalTime.of(atHour, atMinute))
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val classSnap = WidgetSnapshotBuilder.build(data, atMillis)
        val tag = "%02d%02d".format(atHour, atMinute)

        // v1.0.1：尺寸改成真实手机 4 列桌面的格位口径（4×1 ≈ 360×110、4×2 = 360×224、4×3 = 360×336、4×4 = 360×448），
        // 与设置页「桌面卡片」预览使用的比例一致；另外保留窄高、超宽等极限尺寸检查自适应形态。
        val specs = listOf(
            Spec("01_hero_4x1_light.png", 360f, 110f, false),
            Spec("02_hero_4x1_dark.png", 360f, 110f, true),
            Spec("03_hero_small_light.png", 160f, 90f, false),
            Spec("04_agenda_4x2_light.png", 360f, 224f, false),
            Spec("05_agenda_4x2_dark.png", 360f, 224f, true),
            Spec("06_week_4x3_light.png", 360f, 336f, false),
            Spec("07_week_4x3_dark.png", 360f, 336f, true),
            Spec("08_week_4x4_light.png", 360f, 448f, false),
            Spec("09_week_4x4_dark.png", 360f, 448f, true),
            Spec("10_agenda_narrow.png", 250f, 330f, false),
            Spec("11_hero_wide.png", 560f, 110f, false),
            Spec("12_week_wide.png", 620f, 420f, false),
        )
        val classSpecs = listOf(
            Spec("13_hero_current_$tag.png", 360f, 110f, false),
            Spec("14_agenda_current_$tag.png", 360f, 224f, false),
            Spec("15_agenda_current_dark_$tag.png", 360f, 224f, true),
            Spec("16_week_current_$tag.png", 360f, 336f, false),
        )
        var ok = 0
        var total = 0
        fun dump(snapshot: WidgetSnapshot, spec: Spec, freeSuffixIndex: Int? = null) {
            total++
            runCatching {
                val bitmap = TimetableWidgetRenderer.render(
                    snapshot, spec.w, spec.h, density, spec.dark, maxSidePx = 2160,
                    freeSuffixIndex = freeSuffixIndex,
                )
                FileOutputStream(File(dir, spec.file)).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
                bitmap.recycle()
                ok++
            }
        }
        specs.forEach { dump(nowSnap, it) }
        classSpecs.forEach { dump(classSnap, it) }

        // v1.0.2：无课日专项验收。
        // ① 周日（2026-10-18）：「今天没有课啦…」FREE 块 + 明天（周一）第一节，验证 4×2 默认卡片、深色与窄屏。
        // ② 学期结束后（2027-02-28）：今天没课且后面也没有课 → FREE 块独占整块列表区（HERO / AGENDA 都只显示大号居中文字）。
        // 四句随机后缀按 0..3 各出一张，验证「好好休息 / 自由安排 / 放松一下吧 / 休息一下吧」都能正常排版。
        val sundaySnap = WidgetSnapshotBuilder.build(
            data,
            LocalDate.of(2026, 10, 18).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        )
        val afterSnap = WidgetSnapshotBuilder.build(
            data,
            LocalDate.of(2027, 2, 28).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        )
        dump(sundaySnap, Spec("17_noclass_agenda_4x2_light.png", 360f, 224f, false), 0)
        dump(sundaySnap, Spec("18_noclass_agenda_4x2_dark.png", 360f, 224f, true), 1)
        dump(sundaySnap, Spec("19_noclass_agenda_narrow.png", 250f, 330f, false), 2)
        dump(afterSnap, Spec("20_noclass_hero_4x1_light.png", 360f, 110f, false), 0)
        dump(afterSnap, Spec("21_noclass_agenda_4x2_light.png", 360f, 224f, false), 1)
        dump(afterSnap, Spec("22_noclass_agenda_4x2_dark.png", 360f, 224f, true), 2)
        dump(afterSnap, Spec("23_noclass_hero_small.png", 160f, 90f, false), 3)
        dump(afterSnap, Spec("24_noclass_agenda_narrow.png", 250f, 330f, false), 3)
        dump(afterSnap, Spec("25_noclass_agenda_wide.png", 560f, 224f, false), 0)
        runCatching { Toast.makeText(context, "previews: $ok/$total → ${dir.absolutePath}", Toast.LENGTH_LONG).show() }
    }

    /** 把桌面上已放置卡片的 options 与换算后的 dp 尺寸写到 previews/widget_state.txt，便于核对自适应尺寸。 */
    private fun dumpWidgetState(context: Context) {
        val dir = File(context.getExternalFilesDir(null), "previews").apply { mkdirs() }
        val manager = android.appwidget.AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(
            android.content.ComponentName(context, com.lelv.timetable.widget.TimetableWidgetProvider::class.java),
        )
        val sb = StringBuilder()
        sb.appendLine("density=${context.resources.displayMetrics.density} orientation=${context.resources.configuration.orientation}")
        for (id in ids) {
            val options = runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
            sb.appendLine("id=$id")
            options?.keySet()?.forEach { key ->
                sb.appendLine("  $key = ${@Suppress("DEPRECATION") options.get(key)}")
            }
            sb.appendLine("  -> sizeDp=${TimetableWidgetUpdater.sizeDp(context, options)}")
        }
        if (ids.isEmpty()) sb.appendLine("no widget instances")
        File(dir, "widget_state.txt").writeText(sb.toString())
    }

    companion object {
        const val ACTION_DUMP_WIDGET_STATE = "com.lelv.timetable.debug.DUMP_WIDGET_STATE"
    }
}