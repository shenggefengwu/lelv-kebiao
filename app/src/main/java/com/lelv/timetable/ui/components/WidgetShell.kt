package com.lelv.timetable.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import com.lelv.timetable.ui.theme.LocalIsDark
import com.lelv.timetable.widget.TimetableWidgetRenderer

/**
 * 乐律课表 v1.0.1 · 桌面卡片「矢量外壳」的 Compose 版本（App 内预览用）。
 *
 * 与桌面端 res/drawable/widget_timetable_bg.xml（+ drawable-night）和
 * TimetableWidgetRenderer.drawShell 是同一套配方，改色 / 改圆角必须三处一起改：
 *   · 底色渐变  bgTop #FAFCFF → bgBottom #ECF3FE（深色 #16233A → #0E1728）
 *   · 右上光晕  accent #1864AB 14%（深色 #6EC1FF 26%）
 *   · 左下尾光  #AFC6FF 24%（深色 14%）
 *   · 圆角      SHELL_MAX_RADIUS_DP = 26dp
 *   · 描边      1dp，white 95% → #C4D8F2 85%（深色 white 16% → #3A4E6B 85%）
 *
 * 预览时把渲染器输出的「透明底内容位图」用 fitCenter 叠在这层壳上，
 * 和真机桌面组件的结构（矢量壳 + fitCenter 内容位图）完全一致。
 */
@Composable
fun WidgetShell(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val dark = LocalIsDark.current
    Box(modifier = modifier.drawBehind { drawWidgetShell(dark) }, content = content)
}

/** 画一遍桌面卡片外壳（与 TimetableWidgetRenderer.drawShell 同一几何）。 */
fun DrawScope.drawWidgetShell(dark: Boolean) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val r = minOf(TimetableWidgetRenderer.SHELL_MAX_RADIUS_DP.dp.toPx(), minOf(w, h) * 0.22f)
    val bgTop = if (dark) Color(0xFF16233A) else Color(0xFFFAFCFF)
    val bgBottom = if (dark) Color(0xFF0E1728) else Color(0xFFECF3FE)
    val accent = if (dark) Color(0xFF6EC1FF) else Color(0xFF1864AB)
    val borderStart = if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.95f)
    val borderEnd = if (dark) Color(0xFF3A4E6B).copy(alpha = 0.85f) else Color(0xFFC4D8F2).copy(alpha = 0.85f)

    val path = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(r, r))) }
    drawPath(
        path = path,
        brush = Brush.linearGradient(listOf(bgTop, bgBottom), start = Offset.Zero, end = Offset(w * 0.3f, h)),
    )
    clipPath(path) {
        // 右上角冰蓝光晕
        val glowR = maxOf(w, h) * 0.72f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = if (dark) 0.26f else 0.14f), accent.copy(alpha = 0f)),
                center = Offset(w * 0.94f, -h * 0.05f),
                radius = glowR,
            ),
            radius = glowR,
            center = Offset(w * 0.94f, -h * 0.05f),
        )
        // 左下角淡紫尾光
        val glow2R = maxOf(w, h) * 0.5f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFAFC6FF).copy(alpha = if (dark) 0.14f else 0.24f),
                    Color(0xFFAFC6FF).copy(alpha = 0f),
                ),
                center = Offset(-w * 0.02f, h * 1.02f),
                radius = glow2R,
            ),
            radius = glow2R,
            center = Offset(-w * 0.02f, h * 1.02f),
        )
    }
    // 1dp 玻璃描边（内缩 0.5dp，与渲染器 inset 0.5 的居中描边一致）
    val inset = 0.5.dp.toPx()
    drawRoundRect(
        brush = Brush.linearGradient(listOf(borderStart, borderEnd), start = Offset.Zero, end = Offset(w, h)),
        topLeft = Offset(inset, inset),
        size = Size(w - inset * 2f, h - inset * 2f),
        cornerRadius = CornerRadius(r - inset, r - inset),
        style = Stroke(width = 1.dp.toPx()),
    )
}