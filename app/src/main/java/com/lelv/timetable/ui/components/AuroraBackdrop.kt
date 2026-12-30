package com.lelv.timetable.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.lelv.timetable.R
import com.lelv.timetable.ui.theme.HomeAmbient
import com.lelv.timetable.ui.theme.LocalIsDark
import com.lelv.timetable.ui.theme.LocalTimeMood
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
// v1.0.2 · 乐律课表 App 内全局背景 = 乐律管家同款「生成式极光动画界面」
//
// 逐层对照乐律管家 `ui/MainActivity.kt` 的全局背景（v2.00.11 现役），去掉本应用没有的
// 真背景模糊（frost）采样层，其余图层与数值逐项保持一致：
//   ① 生成式极光丝带底图（gen_bg_light / gen_bg_dark，1080×2400 WebP，Cover 铺满）
//   ①-b 可读性珠光薄纱（顶部略厚、底部略薄，丝带退成柔光底纹）
//   ② 时段色罩（顺「时光色律」时段情绪色轻微染色）
//   ③ 两团缓慢漂移的大气光斑 + 第三团时段点睛光（28s 往返呼吸漂移 + 整层 ±2% 幅度平移）
//   ④ LyAuroraDecor：日 / 月光晕与光束、48s 斜向流光、右上律动环弧与轨道珠、
//      星屑闪烁、光尘 / 流萤、夜间流星、底部地平线渐变
//
// 减动画（系统关动画 / 省电）时全部定格成一张干净的光影静帧；退后台由 LocalFxRunning 冻结。
// ─────────────────────────────────────────────────────────────────────────────

object LyBackdropArt {
    val BG_LIGHT: Int = R.drawable.gen_bg_light
    val BG_DARK: Int = R.drawable.gen_bg_dark
}

/** 乐律蓝主题原始极光 token（取自乐律管家 GlassTokens BlueLightTok / BlueDarkTok）。 */
private val LightBgStops = listOf(Color(0xFFEAF4FF), Color(0xFFDFECFF), Color(0xFFD2DBFB))
private val DarkBgStops = listOf(Color(0xFF070F20), Color(0xFF0B1630), Color(0xFF111E3A))
private val LightBlobA = Color(0x4A3D9BFF)
private val LightBlobB = Color(0x40847CF5)
private val DarkBlobA = Color(0x4D3D9BFF)
private val DarkBlobB = Color(0x407F6CF5)

/** 把任意比例 ImageBitmap 以 Cover 方式铺满当前绘制区域（不拉伸）。 */
fun DrawScope.drawGenCover(image: ImageBitmap) {
    if (size.width <= 0f || size.height <= 0f) return
    val iw = image.width.toFloat()
    val ih = image.height.toFloat()
    if (iw <= 0f || ih <= 0f) return
    val boxRatio = size.width / size.height
    val imgRatio = iw / ih
    var sx = 0f
    var sy = 0f
    var sw = iw
    var sh = ih
    if (boxRatio > imgRatio) {
        sh = iw / boxRatio
        sy = (ih - sh) / 2f
    } else {
        sw = ih * boxRatio
        sx = (iw - sw) / 2f
    }
    drawImage(
        image = image,
        srcOffset = IntOffset(sx.roundToInt(), sy.roundToInt()),
        srcSize = IntSize(sw.roundToInt(), sh.roundToInt()),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        filterQuality = FilterQuality.High,
    )
}

/**
 * 全局动画背景。放在根 Box 的第一层，铺满整屏；不拦截点击（无 pointer 处理），
 * 页面内容叠在它上面（页面根布局透明）。
 */
@Composable
fun LyAuroraBackdrop(modifier: Modifier = Modifier) {
    val dark = LocalIsDark.current
    val mood = LocalTimeMood.current
    val ambientScheme = remember(mood?.hour, dark) {
        mood?.let { HomeAmbient.scheme(it.hour, dark = dark) }
    }
    val baseStops = if (dark) DarkBgStops else LightBgStops
    val baseBlobA = if (dark) DarkBlobA else LightBlobA
    val baseBlobB = if (dark) DarkBlobB else LightBlobB
    val ambientStops: List<Color>
    val ambientBlobA: Color
    val ambientBlobB: Color
    val ambientAccent: Color
    if (ambientScheme != null) {
        val tri = HomeAmbient.applyToBackground(
            baseStops, baseBlobA, baseBlobB, ambientScheme, intensity = 1f,
        )
        ambientStops = tri.first
        ambientBlobA = tri.second
        ambientBlobB = tri.third
        ambientAccent = ambientScheme.accent
    } else {
        ambientStops = baseStops
        ambientBlobA = baseBlobA
        ambientBlobB = baseBlobB
        ambientAccent = Color(0xFFFFC08A)
    }
    val blobScale = ambientScheme?.blobAlpha ?: 1f
    val genBg = ImageBitmap.imageResource(if (dark) LyBackdropArt.BG_DARK else LyBackdropArt.BG_LIGHT)

    // 与乐律管家同一节奏：28s 往返一次，位移只有屏宽的 2% 左右，肉眼不觉得“在动”但静止时不是死图。
    val ambientTransition = rememberInfiniteTransition(label = "appAmbient")
    val ambientPhase by ambientTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(28_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "appAmbientPhase",
    )
    val ambientRunning = LocalFxRunning.current &&
        LocalLightFxEnabled.current &&
        !LocalReduceMotion.current

    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    val phase = if (ambientRunning) ambientPhase else 0f
                    val wave = phase * 6.2831855f
                    translationX = sin(wave) * size.width * 0.020f
                    translationY = cos(wave) * size.height * 0.012f
                    scaleX = 1.045f
                    scaleY = 1.045f
                }
                .drawBehind {
                    // ① 生成式极光背景：浅色=珠光蓝丝带 / 乐符水晶，深色=星夜紫蓝丝带 / 月环星图。
                    drawGenCover(genBg)
                    // ①-b 可读性珠光薄纱
                    val veilTop = if (dark) Color(0xFF0B1220).copy(alpha = 0.40f)
                    else Color(0xFFF4F7FC).copy(alpha = 0.64f)
                    val veilMid = if (dark) Color(0xFF0B1220).copy(alpha = 0.24f)
                    else Color(0xFFF4F7FC).copy(alpha = 0.46f)
                    val veilBottom = if (dark) Color(0xFF0B1220).copy(alpha = 0.18f)
                    else Color(0xFFF4F7FC).copy(alpha = 0.42f)
                    drawRect(
                        Brush.verticalGradient(
                            0f to veilTop,
                            0.38f to veilMid,
                            1f to veilBottom,
                        ),
                    )
                    // ② 时段色罩
                    val moodVeil = if (dark) 0.30f else 0.16f
                    drawRect(
                        Brush.linearGradient(
                            ambientStops.map { it.copy(alpha = it.alpha * moodVeil) },
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        ),
                    )
                    // ③ 两团缓慢漂移的大气光斑 + 第三团时段点睛光
                    val phase = if (ambientRunning) ambientPhase else 0f
                    val wave = phase * 6.2831855f
                    val driftX = size.width * 0.030f
                    val driftY = size.height * 0.020f
                    val blobK = 0.36f * blobScale
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(ambientBlobA.copy(alpha = ambientBlobA.alpha * blobK), Color.Transparent),
                        ),
                        radius = size.width * (0.56f + 0.018f * sin(wave)),
                        center = Offset(
                            size.width * 0.10f + driftX * sin(wave),
                            size.height * 0.20f + driftY * cos(wave * 0.7f),
                        ),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(ambientBlobB.copy(alpha = ambientBlobB.alpha * blobK), Color.Transparent),
                        ),
                        radius = size.width * (0.56f + 0.012f * cos(wave)),
                        center = Offset(
                            size.width * 0.90f + driftX * cos(wave * 0.8f),
                            size.height * 0.80f + driftY * sin(wave * 1.1f),
                        ),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(
                                ambientAccent.copy(
                                    alpha = (if (dark) 0.30f else 0.40f) * blobK * ambientAccent.alpha,
                                ),
                                Color.Transparent,
                            ),
                        ),
                        radius = size.width * (0.42f + 0.014f * sin(wave * 0.9f)),
                        center = Offset(
                            size.width * 0.74f + driftX * 0.9f * cos(wave * 0.65f),
                            size.height * 0.50f + driftY * 1.3f * sin(wave * 0.75f),
                        ),
                    )
                },
        )
        // ④ 生成式极光动态层（夹在背景与内容之间，只负责好看，不拦截任何点击）
        LyAuroraDecor(
            primary = ambientBlobA.copy(alpha = 1f),
            secondary = ambientBlobB.copy(alpha = 1f),
            warm = ambientAccent.copy(alpha = 1f),
            modifier = Modifier.matchParentSize(),
            mood = mood,
        )
    }
}
