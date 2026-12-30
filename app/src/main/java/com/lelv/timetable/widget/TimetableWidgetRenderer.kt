package com.lelv.timetable.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * v1.0.2：桌面卡片「今天没有课」文案（纯函数，可单测）。
 *
 * 第一行固定「今天没有课啦，接下来的时间……」，第二行从四句里随机挑一句：
 * 好好休息 / 自由安排 / 放松一下吧 / 休息一下吧。每次重绘（跨时段、点按刷新、
 * 调整大小、日期切换）都会重新随机一句；同一时刻重绘也可能换一句，这是有意的「随机」。
 */
object WidgetNoClassCopy {
    const val HEAD: String = "今天没有课啦，接下来的时间……"
    val SUFFIXES: List<String> = listOf("好好休息", "自由安排", "放松一下吧", "休息一下吧")

    fun normalizeIndex(index: Int): Int = ((index % SUFFIXES.size) + SUFFIXES.size) % SUFFIXES.size

    fun suffix(index: Int): String = SUFFIXES[normalizeIndex(index)]

    fun pick(random: Random = Random.Default): String = SUFFIXES[random.nextInt(SUFFIXES.size)]
}

/**
 * v1.0.2：组件顶部「日期 / 周数」等高排列的共同字号（纯函数，可单测）。
 *
 * 两段文字用同一个字号、同一个粗体字族、同一条基线绘制，字身高度与视觉重心完全一致：
 * 文字宽度随字号线性缩放，设两段在 baseSize 下宽度之和为 need，可分配宽度扣掉中间间距为 room，
 * 共同字号 = baseSize × room / need，夹在 [minSize, baseSize] 之间（放不下时两段一起缩）。
 */
internal fun equalHeaderTextSize(
    leftWidthAtBase: Float,
    rightWidthAtBase: Float,
    baseSize: Float,
    minSize: Float,
    availWidth: Float,
    gap: Float,
): Float {
    val need = leftWidthAtBase + rightWidthAtBase
    if (need <= 0f) return baseSize
    val room = (availWidth - gap).coerceAtLeast(1f)
    val fit = baseSize * (room / need)
    return fit.coerceIn(minSize, baseSize)
}

/**
 * 自适应课表桌面卡片渲染器。
 *
 * 桌面组件用整张位图（ImageView）承载：RemoteViews 不支持任意布局与自定义 View，
 * 而课表的「7 列 × 12 节跨行色块 + 长文本自适应」用 Canvas 才能精确控制：
 * - 任意尺寸都不裁字：文本按宽度逐字折行，按高度逐级缩字号，最后才省略；
 * - 尺寸变化即换形态：
 *   · HERO   —— 1 行高的横条 / 很小的方块：只讲清「正在上 / 下一节是哪节」；
 *   · AGENDA —— 2×2 ~ 4×2：今日课程清单（正在上置顶高亮，其次按时间往下排）；
 *   · WEEK   —— 4×3 以上：整周网格（左节次轴 + 7 天跨节色块，今天高亮）。
 *
 * 所有尺寸单位为 dp（Canvas 已按 density 缩放），便于与 App 内 UI 共用同一套视觉语言。
 */
object TimetableWidgetRenderer {

    enum class Mode { HERO, AGENDA, WEEK }

    data class SizePlan(
        val mode: Mode,
        val firstRow: Int = 0,
        val lastRow: Int = 11,
        val rowHeightDp: Float = 0f,
    )

    private const val PAD = 11f
    private const val HEADER_H = 28f
    private const val DAY_HEADER_H = 26f
    private const val GRID_GAP = 3f
    private const val WEEK_DAY_GAP = 2.5f

    /**
     * 卡片外壳圆角上限（dp）。三处保持同一数值：
     * 1）本渲染器 drawShell（App 内预览 / DUMP_PREVIEWS 带壳导出）；
     * 2）res/drawable/widget_timetable_bg.xml 与 drawable-night 的 corners（桌面组件的矢量外壳）；
     * 3）App 内预览的 Compose 壳体（ui/components/WidgetShell.kt）。
     */
    const val SHELL_MAX_RADIUS_DP = 26f

    /** 根据尺寸与课程分布决定形态与周网格可见节次窗口（纯函数，可单测）。 */
    fun plan(widthDp: Float, heightDp: Float, totalRows: Int, courses: List<WidgetCourse>): SizePlan {
        val rows = totalRows.coerceAtLeast(1)
        // 7 列网格每列至少要 ~30dp 才有可读性：宽度不足 276dp 的瘦高卡片宁可显示今日清单。
        if (widthDp >= 276f && heightDp >= 195f) {
            val gridTop = 10f + HEADER_H + DAY_HEADER_H + GRID_GAP
            val gridH = heightDp - gridTop - 10f
            var first = 0
            var last = rows - 1
            var rowH = gridH / rows
            if (rowH < 20f && courses.isNotEmpty()) {
                val minUsed = courses.minOf { it.startRow }.coerceIn(0, rows - 1)
                val maxUsed = courses.maxOf { it.endRow }.coerceIn(minUsed, rows - 1)
                val span = maxUsed - minUsed + 1
                val window = maxOf(span, min(8, rows))
                val f = (minUsed - (window - span) / 2).coerceIn(0, maxOf(0, rows - window))
                val l = min(rows - 1, f + window - 1)
                val r2 = gridH / (l - f + 1)
                if (r2 > rowH) {
                    first = f
                    last = l
                    rowH = r2
                }
            }
            if (rowH >= 13.5f) return SizePlan(Mode.WEEK, first, last, rowH)
        }
        return if (heightDp >= 142f && widthDp >= 118f) {
            SizePlan(Mode.AGENDA)
        } else {
            SizePlan(Mode.HERO)
        }
    }

    /**
     * v1.0.1：把渲染拆成「壳」和「内容」两层。
     *
     * 桌面端（[withShell] = false）只画内容、其余像素透明：宿主把这张位图以 fitCenter 等比放进
     * 带圆角玻璃背景（res/drawable/widget_timetable_bg.xml）的容器里。
     * 这样即使桌面报来的尺寸和实际格位有偏差（旧版 Android 的 minWidth/minHeight 口径、部分厂商桌面），
     * 文字和图形也只会等比缩放 / 居中留白，**绝不会被 fitXY 拉扁或拉长**；背景仍由容器铺满整个格位。
     *
     * App 内预览（[withShell] = true）仍画完整壳体，方便调试与逐张导出对比。
     */
    fun render(
        snapshot: WidgetSnapshot,
        widthDp: Float,
        heightDp: Float,
        density: Float,
        dark: Boolean,
        maxSidePx: Int = 1440,
        withShell: Boolean = true,
        /** v1.0.2：无课日第二行固定取第几个后缀（0..3）；null = 每次随机 pick()。仅验收导出用。 */
        freeSuffixIndex: Int? = null,
    ): Bitmap {
        val wDp = widthDp.coerceAtLeast(60f)
        val hDp = heightDp.coerceAtLeast(50f)
        val rawW = ceil(wDp * density).toInt().coerceAtLeast(60)
        val rawH = ceil(hDp * density).toInt().coerceAtLeast(50)
        val factor = min(1f, maxSidePx.toFloat() / max(rawW, rawH))
        // 先按比例算宽，再由宽反推高：避免两个方向各自 floor 产生 1px 的比例误差（fitCenter 下就是 1px 形变）。
        val bmpW = (rawW * factor).toInt().coerceAtLeast(60)
        val bmpH = max(50, Math.round(bmpW * (rawH.toFloat() / rawW.toFloat())))
        val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // 缩放系数由「位图宽度 / 逻辑宽度」精确反推，保证内容正好铺满 bmpW × bmpH（两轴误差 < 1/rawW）。
        canvas.scale(bmpW / wDp, bmpH / hDp)
        draw(canvas, wDp, hDp, snapshot, dark, withShell, freeSuffixIndex)
        return bitmap
    }

    fun draw(
        canvas: Canvas,
        w: Float,
        h: Float,
        s: WidgetSnapshot,
        dark: Boolean,
        withShell: Boolean = true,
        freeSuffixIndex: Int? = null,
    ) {
        val p = Palette(dark)
        if (withShell) drawShell(canvas, w, h, p)
        if (!s.hasAnyCourse) {
            drawEmpty(canvas, w, h, p)
            return
        }
        // v1.0.2：无课日的随机第二行（「好好休息 / 自由安排 / 放松一下吧 / 休息一下吧」）。
        val freeSuffix = if (freeSuffixIndex != null) WidgetNoClassCopy.suffix(freeSuffixIndex) else WidgetNoClassCopy.pick()
        val weekCourses = s.days.flatMap { it.courses }
        val plan = plan(w, h, s.periods.size, weekCourses)
        when (plan.mode) {
            Mode.WEEK -> drawWeek(canvas, w, h, s, p, plan)
            Mode.AGENDA -> drawAgenda(canvas, w, h, s, p, freeSuffix)
            Mode.HERO -> drawHero(canvas, w, h, s, p, freeSuffix)
        }
    }

    // ------------------------------------------------------------------ shell

    private class Palette(val dark: Boolean) {
        val ink: Int = if (dark) Color.rgb(0xEA, 0xF2, 0xFF) else Color.rgb(0x0B, 0x1B, 0x33)
        val inkSoft: Int = if (dark) Color.rgb(0xC3, 0xD0, 0xE4) else Color.rgb(0x33, 0x44, 0x5F)
        val label: Int = if (dark) Color.rgb(0x8F, 0xA3, 0xBE) else Color.rgb(0x5F, 0x70, 0x89)
        val accent: Int = if (dark) Color.rgb(0x6E, 0xC1, 0xFF) else Color.rgb(0x18, 0x64, 0xAB)
        val grid: Int = if (dark) Color.rgb(0x2C, 0x3B, 0x54) else Color.rgb(0xD5, 0xDF, 0xF0)
        val bgTop: Int = if (dark) Color.rgb(0x16, 0x23, 0x3A) else Color.rgb(0xFA, 0xFC, 0xFF)
        val bgBottom: Int = if (dark) Color.rgb(0x0E, 0x17, 0x28) else Color.rgb(0xEC, 0xF3, 0xFE)
        val borderStart: Int = if (dark) alpha(Color.WHITE, 0.16f) else alpha(Color.WHITE, 0.95f)
        val borderEnd: Int = if (dark) alpha(Color.rgb(0x3A, 0x4E, 0x6B), 0.85f) else alpha(Color.rgb(0xC4, 0xD8, 0xF2), 0.85f)
        val blockFill: Float = if (dark) 0.24f else 0.15f
        val blockFillCurrent: Float = if (dark) 0.36f else 0.28f
        val blockStroke: Float = if (dark) 0.55f else 0.42f
        val todayWash: Float = if (dark) 0.10f else 0.055f
    }

    private fun drawShell(canvas: Canvas, w: Float, h: Float, p: Palette) {
        val r = min(SHELL_MAX_RADIUS_DP, min(w, h) * 0.22f)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w * 0.3f, h,
                p.bgTop, p.bgBottom,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(0f, 0f, w, h, r, r, bgPaint)

        // 右上角冰蓝光晕（裁剪在圆角壳内）
        canvas.save()
        val clip = Path().apply { addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW) }
        canvas.clipPath(clip)
        val glowR = max(w, h) * 0.72f
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.94f, -h * 0.05f,
                glowR,
                intArrayOf(alpha(p.accent, if (p.dark) 0.26f else 0.14f), alpha(p.accent, 0f)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(w * 0.94f, -h * 0.05f, glowR, glowPaint)
        // 淡紫尾光
        val glow2R = max(w, h) * 0.5f
        val glow2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                -w * 0.02f, h * 1.02f,
                glow2R,
                intArrayOf(alpha(Color.rgb(0xAF, 0xC6, 0xFF), if (p.dark) 0.14f else 0.24f), alpha(Color.WHITE, 0f)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(-w * 0.02f, h * 1.02f, glow2R, glow2)
        canvas.restore()

        // 玻璃描边
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
            shader = LinearGradient(0f, 0f, w, h, p.borderStart, p.borderEnd, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, r - 0.5f, r - 0.5f, border)
    }

    // ------------------------------------------------------------------ empty

    private fun drawEmpty(canvas: Canvas, w: Float, h: Float, p: Palette) {
        val small = min(w, h) < 130f
        val cy = h / 2f
        // 小课表示意图
        val iconH = if (small) 22f else 30f
        val iconW = iconH * 1.18f
        val iconLeft = w / 2f - iconW / 2f
        val iconTop = cy - iconH * 0.5f - (if (small) 8f else 14f)
        val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(p.accent, 0.14f) }
        canvas.drawRoundRect(iconLeft, iconTop, iconLeft + iconW, iconTop + iconH, 5f, 5f, card)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.accent
            strokeWidth = 1.1f
            style = Paint.Style.STROKE
        }
        canvas.drawRoundRect(iconLeft, iconTop, iconLeft + iconW, iconTop + iconH, 5f, 5f, line)
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(p.accent, 0.75f) }
        val bars = listOf(0.30f to 0.36f, 0.62f to 0.30f, 0.44f to 0.46f, 0.30f to 0.34f)
        val bx = iconLeft + iconW * 0.2f
        val bw = iconW * 0.22f
        bars.forEachIndexed { index, (fx, fy) ->
            val x = bx + index * (bw + iconW * 0.09f)
            if (x + bw <= iconLeft + iconW - 3f) {
                canvas.drawRoundRect(x, iconTop + iconH * fy, x + bw, iconTop + iconH * 0.78f, 1.6f, 1.6f, bar)
            }
        }
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.ink
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textSize = if (small) 10.5f else 13.5f
        }
        canvas.drawText("还没有课程", w / 2f, cy + (if (small) 4f else 10f), title)
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.label
            textAlign = Paint.Align.CENTER
            textSize = if (small) 8f else 9.5f
        }
        val subText = "点一下，把课表装进来"
        val subSize = fitOneLine(sub, subText, w - 16f, if (small) 8f else 9.5f, 6.5f)
        canvas.drawText(subText, w / 2f, cy + (if (small) 18f else 28f), sub.apply { textSize = subSize })
    }

    // ------------------------------------------------------------------ hero

    private fun drawHero(canvas: Canvas, w: Float, h: Float, s: WidgetSnapshot, p: Palette, freeSuffix: String) {
        val pad = if (min(w, h) < 100f) 9f else 12f
        val current = s.current
        val next = s.next
        val primary = current ?: next
        val labelText = when {
            current != null -> "正在上课"
            next != null -> when (s.nextDayDiff) {
                0 -> "下一节"
                1 -> "下一节 · 明天"
                else -> "下一节 · ${s.nextDayLabel}"
            }
            s.todayCourses.isNotEmpty() -> "今日课程已结束"
            else -> "近期没有课"
        }
        val leftW = (w * 0.36f).coerceIn(64f, 108f)
        val rightX = pad + leftW + 6f
        val rightW = w - rightX - pad

        if (primary == null) {
            if (s.todayCourses.isEmpty()) {
                // v1.0.2：无课日 —— 「今天没有课啦，接下来的时间……」+ 随机一句，整块在卡片内水平＋垂直居中并放大。
                drawFreeBlock(canvas, pad, pad, w - pad * 2, h - pad * 2, freeSuffix, p)
                return
            }
            val tPaint = basePaint(p.ink, 13f, bold = true)
            val title = "今天的课已上完"
            val titleSize = fitOneLine(tPaint, title, w - pad * 2, 13.5f, 8.5f)
            canvas.drawText(title, w / 2f, h / 2f - 1f, tPaint.apply { textAlign = Paint.Align.CENTER; textSize = titleSize })
            val hint = "点开看看下一节是什么"
            val sPaint = basePaint(p.label, 8.6f)
            val hintSize = fitOneLine(sPaint, hint, w - pad * 2, 8.6f, 6.6f)
            canvas.drawText(hint, w / 2f, h / 2f + 13f, sPaint.apply { textAlign = Paint.Align.CENTER; textSize = hintSize })
            return
        }

        // 左列：状态 + 时间
        val labelPaint = basePaint(p.accent, 8.4f, bold = true)
        val labelSize = fitOneLine(labelPaint, labelText, leftW, 8.4f, 6.4f)
        labelPaint.textSize = labelSize
        val fmL = labelPaint.fontMetrics
        val timeText = if (current != null) {
            "${courseClock(current.endMinute)} 下课"
        } else {
            courseClock(primary.startMinute)
        }
        val timeBase = if (current != null) 11.6f else 15.5f
        val timePaint = basePaint(if (current != null) p.accent else p.ink, timeBase, bold = true)
        val timeSize = fitOneLine(timePaint, timeText, leftW, timeBase, 9f)
        timePaint.textSize = timeSize
        val fmT = timePaint.fontMetrics
        val blockH = (-fmL.ascent + fmL.descent) + 2.5f + (-fmT.ascent + fmT.descent)
        var y = h / 2f - blockH / 2f
        canvas.drawText(labelText, pad, y - fmL.ascent, labelPaint)
        y += -fmL.ascent + fmL.descent + 2.5f
        canvas.drawText(timeText, pad, y - fmT.ascent, timePaint)
        if (current != null) {
            val endPaint = basePaint(p.label, 7.6f)
            if (endPaint.measureText("至 ${courseClock(current.endMinute)}") <= leftW) {
                // 已用 "HH:mm 下课" 表达，无需重复
            }
        }

        // 右侧：课程名 + 地点/时间范围
        val top = pad + 2f
        val bottom = h - pad
        val availH = (bottom - top).coerceAtLeast(18f)
        val namePaint = basePaint(p.ink, 12.8f, bold = true)
        val fitted = fitBlockText(
            name = primary.name,
            location = heroMeta(primary, current != null, s.nextDayDiff),
            time = null,
            width = rightW,
            height = availH,
            baseName = 12.8f,
            minName = 7.6f,
            baseLoc = 8.4f,
            minLoc = 6.2f,
            gap = 1.8f,
        )
        // 横条越高（例如 6×1、7×1），右侧文字越需要垂直居中，避免顶部对齐显得头重脚轻。
        val textH = fitted.nameLines.size * fitted.nameLineH +
            (if (fitted.locLines.isNotEmpty()) fitted.gap + fitted.locLines.size * fitted.locLineH else 0f)
        var cy = top + (availH - textH).coerceAtLeast(0f) / 2f
        namePaint.textSize = fitted.nameSize
        cy = drawLines(canvas, namePaint, fitted.nameLines, rightX, cy, fitted.nameLineH)
        if (fitted.locLines.isNotEmpty()) {
            cy += fitted.gap
            val locPaint = basePaint(p.label, fitted.locSize)
            drawLines(canvas, locPaint, fitted.locLines, rightX, cy, fitted.locLineH)
        }
    }

    private fun heroMeta(course: WidgetCourse, isCurrent: Boolean, nextDayDiff: Int): String {
        val time = if (isCurrent) "至 ${courseClock(course.endMinute)}" else "${courseClock(course.startMinute)}–${courseClock(course.endMinute)}"
        val where = course.location.trim()
        val prefix = when {
            isCurrent -> ""
            nextDayDiff == 1 -> "明天 · "
            nextDayDiff > 1 -> "${WidgetSnapshotBuilder.dayLabel(course.date.dayOfWeek.value)} · "
            else -> ""
        }
        return prefix + time + if (where.isNotEmpty()) " · $where" else ""
    }

    // ------------------------------------------------------------------ agenda

    private enum class AgendaKind { CURRENT, TODAY, TOMORROW, NOTE, FREE }

    private data class AgendaItem(
        val kind: AgendaKind,
        val course: WidgetCourse?,
        val note: String = "",
    )

    private fun buildAgenda(s: WidgetSnapshot): List<AgendaItem> {
        val items = ArrayList<AgendaItem>()
        val current = s.current
        if (current != null) items += AgendaItem(AgendaKind.CURRENT, current)
        val upcomingToday = s.todayCourses.filter { it.startAtMillis > s.nowMillis }
        upcomingToday.forEach { items += AgendaItem(AgendaKind.TODAY, it) }
        val nextOtherDay = s.next?.takeIf { it.date != s.today }
        if (current == null && upcomingToday.isEmpty()) {
            // v1.0.2：今天没课 → FREE 块（「今天没有课啦，接下来的时间……」+ 随机一句，居中放大）；
            // 今天的课已上完 → 仍是 NOTE。
            if (s.todayCourses.isEmpty()) {
                items += AgendaItem(AgendaKind.FREE, null)
            } else {
                items += AgendaItem(AgendaKind.NOTE, null, note = "今天的课已上完")
            }
        }
        if (nextOtherDay != null) items += AgendaItem(AgendaKind.TOMORROW, nextOtherDay)
        if (items.isEmpty()) items += AgendaItem(AgendaKind.NOTE, null, note = "近期没有课")
        return items
    }

    private fun drawAgenda(canvas: Canvas, w: Float, h: Float, s: WidgetSnapshot, p: Palette, freeSuffix: String) {
        val pad = 12f
        // v1.0.2：顶部「日期 + 周数」等高排列 —— 两段共用同一字号（放不下时一起缩）、同一条基线、同为粗体。
        val headCenterY = pad - 1f + 9f
        val dateText = "今天 · ${s.today.monthValue}月${s.today.dayOfMonth}日 ${WidgetSnapshotBuilder.dayLabel(s.today.dayOfWeek.value)}"
        val countToday = s.todayCourses.size
        val weekText = "第 ${s.weekNumber} 周" + if (countToday > 0) " · $countToday 节" else ""
        val titlePaint = basePaint(p.ink, 12.6f, bold = true)
        val metaPaint = basePaint(p.label, 12.6f, bold = true)
        metaPaint.textAlign = Paint.Align.RIGHT
        val headGap = 8f
        val commonSize = equalHeaderTextSize(
            leftWidthAtBase = titlePaint.measureText(dateText),
            rightWidthAtBase = metaPaint.measureText(weekText),
            baseSize = 12.6f,
            minSize = 8.0f,
            availWidth = w - pad * 2,
            gap = headGap,
        )
        titlePaint.textSize = commonSize
        metaPaint.textSize = commonSize
        val fmT = titlePaint.fontMetrics
        val headBaseline = headCenterY - (fmT.ascent + fmT.descent) / 2f
        canvas.drawText(dateText, pad, headBaseline, titlePaint)
        canvas.drawText(weekText, w - pad, headBaseline, metaPaint)

        val listTop = pad + 24f
        val listBottom = h - pad
        val avail = (listBottom - listTop).coerceAtLeast(10f)
        val items = buildAgenda(s)

        // 先决定能放下几条：普通条 ≥ 30dp，备注条 ≥ 20dp，无课 FREE 块 ≥ 56dp
        val minItem = 30f
        val freeMin = 56f
        val maxRows = floor(avail / minItem).toInt().coerceAtLeast(1)
        var taken = 0
        var need = 0f
        for (item in items) {
            if (taken >= maxRows) break
            val rowMin = when (item.kind) {
                AgendaKind.NOTE -> 20f
                AgendaKind.FREE -> freeMin
                else -> minItem
            }
            if (need + rowMin > avail && taken > 0) break
            need += rowMin
            taken++
        }
        val visible = items.take(taken.coerceAtLeast(1))
        val hasFree = visible.any { it.kind == AgendaKind.FREE }
        val hasNote = visible.any { it.kind == AgendaKind.NOTE }
        val normalCount = visible.count { it.kind != AgendaKind.NOTE && it.kind != AgendaKind.FREE }
        val gap = 3.5f
        val noteH = if (hasNote) 20f else 0f
        // v1.0.2：无课 FREE 块——独占整块面板时铺满列表区（水平垂直居中、字号最大 28）；
        // 后面还有「明天/后天」课程条目时占 58% 高度（至少 46dp、至多 120dp），文字依旧居中放大。
        val freeH = when {
            !hasFree -> 0f
            normalCount == 0 && !hasNote -> avail
            else -> ((avail - noteH - (visible.size - 1) * gap) * 0.58f).coerceIn(46f, 120f)
        }
        val normalAvail = avail - freeH - noteH - (visible.size - 1) * gap
        // 卡片比 4×2 更高时把每条撑高（最多 58dp，文字随高度同步放大），而不是留一大片空白。
        val itemH = if (normalCount > 0) (normalAvail / normalCount).coerceIn(28f, 58f) else 0f
        // 还有多余高度就均分到「顶部 / 条目之间 / 底部」，整列在可用区域里均匀排布。
        val usedH = normalCount * itemH + freeH + noteH + (visible.size - 1) * gap
        val breath = ((avail - usedH).coerceAtLeast(0f)) / (visible.size + 1)
        var y = listTop + breath
        visible.forEachIndexed { index, item ->
            when (item.kind) {
                AgendaKind.FREE -> {
                    drawFreeBlock(canvas, pad, y, w - pad * 2, freeH, freeSuffix, p)
                    y += freeH + gap + breath
                }
                AgendaKind.NOTE -> {
                    drawAgendaNote(canvas, pad, y, w - pad * 2, noteH, item.note, p)
                    y += noteH + gap + breath
                }
                else -> {
                    drawAgendaCourse(canvas, pad, y, w - pad * 2, itemH, item, s, p)
                    y += itemH + gap + breath
                }
            }
        }
        // 若还有未展示的课程，在右下角画极淡的静默点（一列小圆点）提示，不占文字。
        val hidden = items.size - visible.size
        if (hidden > 0) {
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(p.label, 0.6f) }
            var dx = w - pad - 4f
            val dy = h - pad - 3f
            repeat(min(hidden, 3)) {
                canvas.drawCircle(dx, dy, 1.4f, dotPaint)
                dx -= 5.5f
            }
        }
    }

    /**
     * v1.0.2：无课日文字块。
     *
     * 第一行「今天没有课啦，接下来的时间……」（粗体墨色）+ 第二行随机一句（粗体强调色），
     * 整块在 [x, y, w, h] 区域内**水平居中 + 垂直居中**，字号随区域高度放大（基准 14–28dp，
     * 第二行 0.8 倍），超宽自动逐字换行且居中；放不下时逐级等比缩小到 50%，仍超出才压行距。
     * 4×1 横条（HERO）、4×2 今日课程（AGENDA 独占 / 与「明天」条目共存）与 4×4 大卡片共用。
     */
    private fun drawFreeBlock(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, suffix: String, p: Palette) {
        if (w <= 8f || h <= 8f) return
        val head = WidgetNoClassCopy.HEAD
        val baseTitle = (h * 0.20f).coerceIn(14f, 28f)
        val titlePaint = basePaint(p.ink, baseTitle, bold = true)
        titlePaint.textAlign = Paint.Align.CENTER
        val suffixPaint = basePaint(p.accent, baseTitle * 0.80f, bold = true)
        suffixPaint.textAlign = Paint.Align.CENTER
        var scale = 1f
        var headLines: List<String>
        var suffixLines: List<String>
        while (true) {
            val ts = baseTitle * scale
            titlePaint.textSize = ts
            suffixPaint.textSize = ts * 0.80f
            headLines = wrapText(titlePaint, head, w)
            suffixLines = wrapText(suffixPaint, suffix, w)
            val tlh = ts * 1.26f
            val slh = ts * 0.80f * 1.24f
            val g = max(2.5f, ts * 0.26f)
            val total = headLines.size * tlh + g + suffixLines.size * slh
            // 优先保证第一行不拆成 3 行以上、第二行 1 行；放得下就停。
            if ((total <= h && headLines.size <= 2 && suffixLines.size <= 1) || scale <= 0.50f) break
            scale -= 0.04f
        }
        val ts = baseTitle * scale
        titlePaint.textSize = ts
        suffixPaint.textSize = ts * 0.80f
        headLines = wrapText(titlePaint, head, w)
        suffixLines = wrapText(suffixPaint, suffix, w)
        val tlh = ts * 1.26f
        val slh = ts * 0.80f * 1.24f
        val g = max(2.5f, ts * 0.26f)
        val rawTotal = headLines.size * tlh + g + suffixLines.size * slh
        // 极小卡片仍放不下时按可用高度等比压行距（字号已在下限，尽量不裁字）。
        val lineK = if (rawTotal > h && rawTotal > 0f) (h / rawTotal).coerceIn(0.72f, 1f) else 1f
        val tlhK = tlh * lineK
        val slhK = slh * lineK
        val gK = g * lineK
        val total = headLines.size * tlhK + gK + suffixLines.size * slhK
        val cx = x + w / 2f
        var top = y + (h - total) / 2f
        val fmT = titlePaint.fontMetrics
        val th = -fmT.ascent + fmT.descent
        for (line in headLines) {
            canvas.drawText(line, cx, top + (tlhK - th) / 2f - fmT.ascent, titlePaint)
            top += tlhK
        }
        top += gK
        val fmS = suffixPaint.fontMetrics
        val sh = -fmS.ascent + fmS.descent
        for (line in suffixLines) {
            canvas.drawText(line, cx, top + (slhK - sh) / 2f - fmS.ascent, suffixPaint)
            top += slhK
        }
    }

    private fun drawAgendaNote(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, note: String, p: Palette) {
        val paint = basePaint(p.label, 9f, bold = true)
        val size = fitOneLine(paint, note, w - 8f, 9f, 7f)
        paint.textSize = size
        val fm = paint.fontMetrics
        canvas.drawText(note, x + 2f, y + h / 2f - fm.ascent + fm.descent * 0f - (fm.ascent + fm.descent) / 2f + 1f, paint)
    }

    private fun drawAgendaCourse(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        item: AgendaItem,
        s: WidgetSnapshot,
        p: Palette,
    ) {
        val course = item.course ?: return
        val isCurrent = item.kind == AgendaKind.CURRENT
        val isTomorrow = item.kind == AgendaKind.TOMORROW
        val accent = courseColor(course.colorIndex, p.dark)
        // 条目高 46dp 时 k=1；更高的大卡片按比例放大字号与间距（最高 1.26 倍）。
        val k = (h / 46f).coerceIn(0.9f, 1.26f)
        val shapeR = 11f
        if (isCurrent) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(p.accent, if (p.dark) 0.20f else 0.10f) }
            canvas.drawRoundRect(x, y, x + w, y + h, shapeR, shapeR, bg)
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = alpha(p.accent, 0.30f)
                style = Paint.Style.STROKE
                strokeWidth = 0.8f
            }
            canvas.drawRoundRect(x + 0.4f, y + 0.4f, x + w - 0.4f, y + h - 0.4f, shapeR, shapeR, stroke)
        } else if (!isTomorrow) {
            // 分隔线（不穿过文字）
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(p.grid, 0.75f) }
            canvas.drawRect(x + 48f * k, y + h + 1.4f, x + w - 2f, y + h + 2.0f, linePaint)
        }

        val timeW = 42f * k
        val left = x + (if (isCurrent) 7f else 2f)
        val startBase = 10.8f * k
        val endBase = 8.2f * k
        val startPaint = basePaint(if (isCurrent) p.accent else p.inkSoft, startBase, bold = true)
        val endPaint = basePaint(p.label, endBase)
        val startStr = courseClock(course.startMinute)
        val endStr = courseClock(course.endMinute)
        val timeTop = y + h / 2f - 9.5f * k
        val fmS = startPaint.fontMetrics
        canvas.drawText(startStr, left, timeTop - fmS.ascent, startPaint.apply { textSize = fitOneLine(startPaint, startStr, timeW - 4f, startBase, 8f * k) })
        val fmE = endPaint.fontMetrics
        canvas.drawText(endStr, left + 0.4f, timeTop + 12.6f * k - fmE.ascent + fmE.descent * 0.1f, endPaint.apply { textSize = fitOneLine(endPaint, endStr, timeW - 4f, endBase, 6.4f * k) })

        // 课程色条
        val barLeft = left + timeW - 1f
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(accent, 0.9f) }
        canvas.drawRoundRect(barLeft, y + 6f * k, barLeft + 2.6f, y + h - 6f * k, 1.3f, 1.3f, barPaint)

        // 右侧标签（今天之后：明天 / 后天 / 周几；正在上：上课中）
        val tagText = when {
            isCurrent -> "上课中"
            isTomorrow -> when (s.nextDayDiff) {
                1 -> "明天"
                2 -> "后天"
                else -> WidgetSnapshotBuilder.dayLabel(course.date.dayOfWeek.value)
            }
            else -> ""
        }
        var textRight = x + w - (if (isCurrent) 8f else 2f)
        if (tagText.isNotEmpty()) {
            val tagPaint = basePaint(if (isCurrent) p.accent else p.label, 7.6f * k, bold = true)
            val tagH = 17f * k
            val tagW = tagPaint.measureText(tagText) + 12f * k
            val tagRect = RectF(textRight - tagW, y + (h - tagH) / 2f, textRight, y + (h + tagH) / 2f)
            val tagBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = alpha(if (isCurrent) p.accent else p.label, if (p.dark) 0.20f else 0.12f)
            }
            canvas.drawRoundRect(tagRect, 8.5f * k, 8.5f * k, tagBg)
            tagPaint.textAlign = Paint.Align.CENTER
            val fmTag = tagPaint.fontMetrics
            canvas.drawText(tagText, tagRect.centerX(), tagRect.centerY() - (fmTag.ascent + fmTag.descent) / 2f, tagPaint)
            textRight -= tagW + 6f
        }

        val textLeft = barLeft + 8f
        val textW = (textRight - textLeft).coerceAtLeast(30f)
        val fitted = fitBlockText(
            name = course.name,
            location = course.location,
            time = null,
            width = textW,
            height = h - 6f,
            baseName = 11.8f * k,
            minName = 8.2f * k,
            baseLoc = 8.4f * k,
            minLoc = 6.4f * k,
            gap = 1.2f * k,
        )
        var ty = y + (h - (fitted.totalHeight)) / 2f
        ty = ty.coerceAtLeast(y + 2f)
        val namePaint = basePaint(if (isCurrent) p.ink else p.ink, fitted.nameSize, bold = true)
        ty = drawLines(canvas, namePaint, fitted.nameLines, textLeft, ty, fitted.nameLineH)
        if (fitted.locLines.isNotEmpty()) {
            ty += fitted.gap
            val locPaint = basePaint(p.label, fitted.locSize)
            drawLines(canvas, locPaint, fitted.locLines, textLeft, ty, fitted.locLineH)
        }
    }

    // ------------------------------------------------------------------ week

    private fun drawWeek(canvas: Canvas, w: Float, h: Float, s: WidgetSnapshot, p: Palette, plan: SizePlan) {
        val pad = 11f
        val top = 10f
        // v1.0.2：顶部「周数 + 日期范围」等高排列 —— 两段共用同一字号（放不下时一起缩）、同一条基线、同为粗体，
        // 垂直中心与右侧「今天」药丸对齐（同一行高 20dp）；不再是 13.6 的大号周数配 8.6 的小号日期。
        val headH = 20f
        val headCenterY = top + headH / 2f
        val titleText = "第 ${s.weekNumber} 周"
        val sun = s.monday.plusDays(6)
        val rangeText = if (s.monday.monthValue == sun.monthValue) {
            "${s.monday.monthValue}月${s.monday.dayOfMonth}日–${sun.dayOfMonth}日"
        } else {
            "${s.monday.monthValue}月${s.monday.dayOfMonth}日–${sun.monthValue}月${sun.dayOfMonth}日"
        }
        val todayPillW = 56f
        val titleGap = 7f
        val titlePaint = basePaint(p.ink, 13.6f, bold = true)
        val rangePaint = basePaint(p.label, 13.6f, bold = true)
        val headAvail = (w - pad * 2 - todayPillW - 6f).coerceAtLeast(40f)
        val commonSize = equalHeaderTextSize(
            leftWidthAtBase = titlePaint.measureText(titleText),
            rightWidthAtBase = rangePaint.measureText(rangeText),
            baseSize = 13.6f,
            minSize = 8.4f,
            availWidth = headAvail,
            gap = titleGap,
        )
        titlePaint.textSize = commonSize
        rangePaint.textSize = commonSize
        val fmHead = titlePaint.fontMetrics
        val headBaseline = headCenterY - (fmHead.ascent + fmHead.descent) / 2f
        canvas.drawText(titleText, pad, headBaseline, titlePaint)
        val titleW = titlePaint.measureText(titleText)
        canvas.drawText(rangeText, pad + titleW + titleGap, headBaseline, rangePaint)

        // 右侧「今天」药丸（与周数 / 日期同一行高、同一垂直中心）
        val todayRect = RectF(w - pad - todayPillW, top, w - pad, top + headH)
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(p.accent, if (p.dark) 0.22f else 0.13f) }
        canvas.drawRoundRect(todayRect, 10f, 10f, pillPaint)
        val pillTextPaint = basePaint(p.accent, 8.4f, bold = true)
        val pillText = "今天 ${WidgetSnapshotBuilder.dayLabel(s.today.dayOfWeek.value)}"
        pillTextPaint.textSize = fitOneLine(pillTextPaint, pillText, todayPillW - 8f, 8.4f, 6.4f)
        pillTextPaint.textAlign = Paint.Align.CENTER
        val fmPill = pillTextPaint.fontMetrics
        canvas.drawText(pillText, todayRect.centerX(), todayRect.centerY() - (fmPill.ascent + fmPill.descent) / 2f, pillTextPaint)

        // 列几何
        val gutterW = if (w < 300f) 22f else 27f
        val dayGap = WEEK_DAY_GAP
        val gridX = pad + gutterW + dayGap
        val colW = (w - pad - gridX - dayGap * 6f) / 7f
        val dayHeadTop = top + HEADER_H
        val gridTop = dayHeadTop + DAY_HEADER_H + GRID_GAP
        val gridBottom = h - 10f
        val firstRow = plan.firstRow.coerceIn(0, s.periods.size - 1)
        val lastRow = plan.lastRow.coerceIn(firstRow, s.periods.size - 1)
        val rowCount = (lastRow - firstRow + 1).coerceAtLeast(1)
        val rowH = (gridBottom - gridTop) / rowCount

        // 星期头
        val weekChars = arrayOf("一", "二", "三", "四", "五", "六", "日")
        val dayChars = s.days
        for (i in 0..6) {
            val left = gridX + i * (colW + dayGap)
            val date = dayChars[i].date
            val isToday = s.todayIndex == i
            if (isToday) {
                val rect = RectF(left, dayHeadTop, left + colW, dayHeadTop + DAY_HEADER_H - 2f)
                val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.accent }
                canvas.drawRoundRect(rect, 8f, 8f, bg)
            }
            val wdPaint = basePaint(if (isToday) Color.WHITE else p.inkSoft, 8.8f, bold = true)
            wdPaint.textAlign = Paint.Align.CENTER
            val fmW = wdPaint.fontMetrics
            val cx = left + colW / 2f
            canvas.drawText(weekChars[i], cx, dayHeadTop + 10.6f - (fmW.ascent + fmW.descent) / 2f, wdPaint)
            val dtPaint = basePaint(if (isToday) Color.WHITE else p.label, 7.6f)
            dtPaint.textAlign = Paint.Align.CENTER
            val fmD = dtPaint.fontMetrics
            val dateLabel = "${date.monthValue}/${date.dayOfMonth}"
            dtPaint.textSize = fitOneLine(dtPaint, dateLabel, colW - 1f, 7.6f, 5.8f)
            canvas.drawText(dateLabel, cx, dayHeadTop + 20.2f - (fmD.ascent + fmD.descent) / 2f, dtPaint)
        }

        // 今天列底色
        if (s.todayIndex in 0..6) {
            val left = gridX + s.todayIndex * (colW + dayGap)
            val wash = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(p.accent, p.todayWash) }
            canvas.drawRoundRect(left, gridTop, left + colW, gridBottom, 5f, 5f, wash)
        }

        // 横向网格线
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(p.grid, 0.65f) }
        for (r in 0..rowCount) {
            val yLine = gridTop + r * rowH
            canvas.drawRect(pad, yLine - 0.3f, w - pad, yLine + 0.3f, linePaint)
        }
        // 各列极淡分隔
        val sepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(p.grid, 0.32f) }
        for (i in 0..7) {
            val xLine = (gridX + i * (colW + dayGap) - dayGap / 2f).coerceIn(pad, w - pad)
            canvas.drawRect(xLine - 0.25f, gridTop, xLine + 0.25f, gridBottom, sepPaint)
        }

        // 节次轴：节号 + 起始时间（行高够才显示时间）
        val numPaint = basePaint(p.accent, 8.2f, bold = true)
        val timePaint = basePaint(p.label, 6.2f)
        val showClock = rowH >= 19.5f
        for (r in firstRow..lastRow) {
            val period = s.periods.getOrNull(r) ?: continue
            val cy = gridTop + (r - firstRow + 0.5f) * rowH
            numPaint.textAlign = Paint.Align.CENTER
            val clockPaintSize = 6.2f
            val blockH = 9f + (if (showClock) clockPaintSize + 1.2f else 0f)
            val nfm = numPaint.fontMetrics
            val nTop = cy - blockH / 2f
            canvas.drawText(period.index.toString(), pad + gutterW / 2f, nTop - nfm.ascent, numPaint)
            if (showClock) {
                timePaint.textAlign = Paint.Align.CENTER
                timePaint.textSize = fitOneLine(timePaint, period.startLabel, gutterW, clockPaintSize, 5.2f)
                val tfm = timePaint.fontMetrics
                canvas.drawText(period.startLabel, pad + gutterW / 2f, nTop + 9f + 1.2f - tfm.ascent, timePaint)
            }
        }

        // 课程块
        for (dayIndex in 0..6) {
            val day = s.days[dayIndex]
            for (c in day.courses) {
                if (c.endRow < firstRow || c.startRow > lastRow) continue
                val topRow = max(c.startRow, firstRow)
                val bottomRow = min(c.endRow, lastRow)
                val left = gridX + dayIndex * (colW + dayGap)
                val topY = gridTop + (topRow - firstRow) * rowH + 0.8f
                val bottomY = gridTop + (bottomRow - firstRow + 1) * rowH - 0.8f
                val blockH = (bottomY - topY).coerceAtLeast(14f)
                val isCurrent = s.current?.let { cur ->
                    cur.startAtMillis == c.startAtMillis && cur.name == c.name
                } == true
                drawCourseBlock(canvas, left, topY, colW, blockH, c, isCurrent, p, rowH)
            }
        }
    }

    private fun drawCourseBlock(
        canvas: Canvas,
        left: Float,
        top: Float,
        w: Float,
        h: Float,
        c: WidgetCourse,
        isCurrent: Boolean,
        p: Palette,
        rowH: Float,
    ) {
        val accent = courseColor(c.colorIndex, p.dark)
        val r = if (h >= 34f) 5.5f else 4.5f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = alpha(accent, if (isCurrent) p.blockFillCurrent else p.blockFill)
        }
        canvas.drawRoundRect(left, top, left + w, top + h, r, r, fill)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (isCurrent) 1.15f else 0.7f
            color = alpha(accent, if (isCurrent) 0.95f else p.blockStroke)
        }
        canvas.drawRoundRect(left + stroke.strokeWidth / 2f, top + stroke.strokeWidth / 2f, left + w - stroke.strokeWidth / 2f, top + h - stroke.strokeWidth / 2f, r, r, stroke)

        // 左侧色条
        if (w >= 26f && h >= 18f) {
            val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(accent, 0.92f) }
            canvas.drawRoundRect(left + 1.8f, top + 3.2f, left + 1.8f + 2.2f, top + h - 3.2f, 1.1f, 1.1f, bar)
        }

        val contentLeft = left + (if (w >= 26f) 5.4f else 2.6f)
        val contentRight = left + w - 2.6f
        val contentTop = top + 2.8f
        val contentH = (h - 5.2f).coerceAtLeast(8f)
        val contentW = (contentRight - contentLeft).coerceAtLeast(10f)
        val big = h >= 64f && w >= 46f
        val baseName = when {
            big -> 9.6f
            c.periodCount >= 2 -> 8.9f
            else -> 8.1f
        }
        val baseLoc = when {
            big -> 8.2f
            c.periodCount >= 2 -> 7.3f
            else -> 6.4f
        }
        val timeText = if (c.periodCount >= 2 && h >= 34f) "${courseClock(c.startMinute)}" else null
        val fitted = fitBlockText(
            name = c.name,
            location = c.location,
            time = timeText,
            width = contentW,
            height = contentH,
            baseName = baseName,
            minName = 6.2f,
            baseLoc = baseLoc,
            minLoc = 5.6f,
            gap = 1.0f,
            timeFirst = false,
        )
        var y = contentTop
        val namePaint = basePaint(p.ink, fitted.nameSize, bold = true)
        y = drawLines(canvas, namePaint, fitted.nameLines, contentLeft, y, fitted.nameLineH)
        if (fitted.locLines.isNotEmpty()) {
            y += fitted.gap
            val locPaint = basePaint(p.label, fitted.locSize)
            y = drawLines(canvas, locPaint, fitted.locLines, contentLeft, y, fitted.locLineH)
        }
        if (fitted.timeLine != null) {
            y += fitted.gap
            val timePaint = basePaint(p.accent, fitted.timeSize, bold = true)
            canvas.drawText(fitted.timeLine, contentLeft, y - timePaint.fontMetrics.ascent, timePaint)
        }
    }

    // ------------------------------------------------------------------ text fitting

    private class Fitted(
        val nameLines: List<String>,
        val nameSize: Float,
        val nameLineH: Float,
        val locLines: List<String>,
        val locSize: Float,
        val locLineH: Float,
        val timeLine: String?,
        val timeSize: Float,
        val gap: Float,
    ) {
        val totalHeight: Float
            get() = nameLines.size * nameLineH +
                (if (locLines.isNotEmpty()) gap + locLines.size * locLineH else 0f) +
                (if (timeLine != null) gap + timeSize * 1.16f else 0f)
    }

    /**
     * 在给定宽高内找一套「放得下全部文字」的字号：
     * 1. 从 1.0 逐级缩到 0.62（课程名最低 6.2dp，地点最低 5.6dp）；
     * 2. 每一级都对文本逐字折行并真实测量高度；
     * 3. 仍放不下时保住课程名 → 地点至少 1 行 → 时间可选；
     * 4. 极端情况才在最后一行加省略号。
     */
    private fun fitBlockText(
        name: String,
        location: String,
        time: String?,
        width: Float,
        height: Float,
        baseName: Float,
        minName: Float,
        baseLoc: Float,
        minLoc: Float,
        gap: Float,
        timeFirst: Boolean = false,
    ): Fitted {
        val safeName = name.ifBlank { "未命名课程" }
        val loc = location.trim()
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val locPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val scales = floatArrayOf(1f, 0.96f, 0.92f, 0.88f, 0.84f, 0.8f, 0.76f, 0.72f, 0.68f, 0.64f)

        var fallback: Fitted? = null
        for (scale in scales) {
            val nSize = max(minName, baseName * scale)
            val lSize = max(minLoc, baseLoc * scale)
            namePaint.textSize = nSize
            locPaint.textSize = lSize
            val nLines = wrapText(namePaint, safeName, width)
            val lLines = if (loc.isEmpty()) emptyList() else wrapText(locPaint, loc, width)
            val nLH = nSize * 1.16f
            val lLH = lSize * 1.18f

            var baseHeight = nLines.size * nLH
            if (lLines.isNotEmpty()) baseHeight += gap + lLines.size * lLH

            var tLine: String? = null
            var tSize = 0f
            if (!time.isNullOrBlank()) {
                val ts = max(5.8f, min(baseName * 0.78f, 7.0f) * scale + (baseName - 8f).coerceAtLeast(0f) * 0.2f)
                timePaint.textSize = ts
                val tLines = wrapText(timePaint, time, width)
                val first = tLines.firstOrNull()
                if (first != null && baseHeight + gap + ts * 1.16f <= height) {
                    tLine = first
                    tSize = ts
                }
            }
            val candidate = Fitted(nLines, nSize, nLH, lLines, lSize, lLH, tLine, tSize, gap)
            if (candidate.totalHeight <= height) return candidate
            fallback = candidate
        }

        // 最小字号仍放不下：手工限额 + 省略号兜底
        val fb = fallback ?: Fitted(
            listOf(safeName),
            minName,
            minName * 1.16f,
            if (loc.isEmpty()) emptyList() else listOf(loc),
            minLoc,
            minLoc * 1.18f,
            null,
            0f,
            gap,
        )
        val nLH = fb.nameLineH
        val lLH = fb.locLineH
        val hasLoc = fb.locLines.isNotEmpty()
        val reservedLoc = if (hasLoc) gap + lLH else 0f
        val maxNameLines = max(1, floor((height - reservedLoc) / nLH).toInt())
        val nameLines: List<String>
        if (fb.nameLines.size > maxNameLines) {
            namePaint.textSize = fb.nameSize
            val keep = fb.nameLines.take(maxNameLines).toMutableList()
            keep[keep.lastIndex] = ellipsize(namePaint, keep.last(), width)
            nameLines = keep
        } else {
            nameLines = fb.nameLines
        }
        val remaining = height - nameLines.size * nLH - gap
        val maxLocLines = if (hasLoc) max(1, floor(remaining / lLH).toInt()) else 0
        val locLines: List<String>
        if (hasLoc && fb.locLines.size > maxLocLines) {
            locPaint.textSize = fb.locSize
            val keep = fb.locLines.take(maxLocLines.coerceAtLeast(1)).toMutableList()
            keep[keep.lastIndex] = ellipsize(locPaint, keep.last(), width)
            locLines = keep
        } else {
            locLines = if (hasLoc) fb.locLines.take(maxLocLines.coerceAtLeast(1)) else emptyList()
        }
        return Fitted(nameLines, fb.nameSize, nLH, locLines, fb.locSize, lLH, null, 0f, gap)
    }

    /** 逐字折行（中文按字、英文尽量按空格/标点），返回去掉首尾空白的行列表。 */
    internal fun wrapText(paint: Paint, text: String, maxWidth: Float): List<String> {
        if (text.isEmpty()) return emptyList()
        val result = ArrayList<String>()
        var start = 0
        val length = text.length
        while (start < length) {
            if (text[start].isWhitespace()) {
                start++
                continue
            }
            var end = start + 1
            var lastBreak = -1
            while (end <= length) {
                val w = paint.measureText(text, start, end)
                if (w > maxWidth) break
                if (end < length) {
                    val ch = text[end - 1]
                    if (ch.isWhitespace() || ch in BREAK_AFTER) lastBreak = end
                }
                end++
            }
            var take = (end - 1 - start).coerceAtLeast(1)
            if (end <= length && lastBreak > start + take / 2) {
                take = lastBreak - start
            }
            // 避免行首标点：下一字符是标点时尽量带上（允许极小溢出）
            if (start + take < length) {
                val next = text[start + take]
                if (next in NO_LINE_START) {
                    val withPunct = min(start + take + 1, length)
                    if (paint.measureText(text, start, withPunct) <= maxWidth + paint.textSize * 0.7f) {
                        take = withPunct - start
                    }
                }
            }
            val line = text.substring(start, start + take).trim()
            if (line.isNotEmpty()) result += line
            start += take
        }
        return result
    }

    private fun ellipsize(paint: Paint, text: String, maxWidth: Float): String {
        val ellipsis = "…"
        var t = text
        while (t.isNotEmpty() && paint.measureText(t + ellipsis) > maxWidth) {
            t = t.dropLast(1)
        }
        return if (t.isEmpty()) ellipsis else t + ellipsis
    }

    private fun drawLines(canvas: Canvas, paint: Paint, lines: List<String>, x: Float, top: Float, lineH: Float): Float {
        val fm = paint.fontMetrics
        var y = top
        for (line in lines) {
            canvas.drawText(line, x, y - fm.ascent, paint)
            y += lineH
        }
        return y
    }

    private fun fitOneLine(paint: Paint, text: String, maxWidth: Float, baseSize: Float, minSize: Float): Float {
        var size = baseSize
        paint.textSize = size
        while (size > minSize && paint.measureText(text) > maxWidth) {
            size -= 0.35f
            paint.textSize = size
        }
        return size
    }

    private fun basePaint(color: Int, size: Float, bold: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun courseClock(minuteOfDay: Int): String {
        val h = (minuteOfDay / 60).coerceIn(0, 23)
        val m = (minuteOfDay % 60).coerceIn(0, 59)
        return "%02d:%02d".format(h, m)
    }

    private fun courseColor(index: Int, dark: Boolean): Int {
        val light = intArrayOf(
            0xFF2F7C8C.toInt(), 0xFF4F6FAE.toInt(), 0xFF7A5A9E.toInt(),
            0xFFB06A3D.toInt(), 0xFFB04E6A.toInt(), 0xFF3D7858.toInt(),
        )
        val darkPalette = intArrayOf(
            0xFF66D7C6.toInt(), 0xFF9DBBFF.toInt(), 0xFFC3A8FF.toInt(),
            0xFFFFBD82.toInt(), 0xFFFF9AB6.toInt(), 0xFF8CD9A8.toInt(),
        )
        val palette = if (dark) darkPalette else light
        return palette[((index % palette.size) + palette.size) % palette.size]
    }

    private fun alpha(color: Int, a: Float): Int =
        Color.argb((a.coerceIn(0f, 1f) * 255f).toInt(), Color.red(color), Color.green(color), Color.blue(color))

    private val BREAK_AFTER = charArrayOf(' ', '，', '。', '、', '；', '：', ',', '.', ';', ':', '!', '?', '！', '？', '）', ')')
    private val NO_LINE_START = charArrayOf('，', '。', '、', '；', '：', ',', '.', ';', ':', '!', '?', '！', '？', '）', ')', '】', '》', '」', '”')
}