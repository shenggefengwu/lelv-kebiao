package com.lelv.timetable.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.lelv.timetable.ui.theme.LocalIsDark
import com.lelv.timetable.ui.theme.TimeMood
import com.lelv.timetable.ui.theme.TimeMoodPhase
import com.lelv.timetable.ui.theme.TimeMoodScheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
// v1.0.2 · 生成式极光动态层（逐行移植自乐律管家 `ui/components/Aurora.kt` v2.00.11）
//
// 静态极光带 / 星屑 / 音律弧 / 律动环的主体美术，来自乐律管家同两张 1080×2400
// 生成式极光丝带背景（gen_bg_light / gen_bg_dark，见 AuroraBackdrop.kt）。
//
// 本文件保留乐律课表背景用到的两件：
// - [LyAurora]：星屑位置的纯函数（可单测）；
// - [LyAuroraDecor]：叠加在生成式背景之上的轻量动态层——时段日月光晕与光束、
//   斜向流光扫掠、右上律动环滑行弧、闪烁星屑、光尘 / 流萤 / 流星。
//
// 降级：LocalFxRunning=false / LocalLightFxEnabled=false / LocalReduceMotion=true 时全部静止。
// ─────────────────────────────────────────────────────────────────────────────

object LyAurora {

    val Sky = Color(0xFF3D9BFF)
    val Indigo = Color(0xFF5B6CF5)
    val Violet = Color(0xFF8B6CF6)
    val Mint = Color(0xFF17B596)
    val Jade = Color(0xFF1E9E73)
    val Amber = Color(0xFFE9A23B)
    val Gold = Color(0xFFF2B544)
    val Peach = Color(0xFFFF8558)
    val Rose = Color(0xFFED5F8C)
    val Cyan = Color(0xFF1FB6D8)

    /**
     * 第 i 颗星屑的位置（宽 / 高比例，半径 dp）。
     * 用黄金比例序列保证 26 颗星在页面上半区均匀散开又不呈网格，纯函数可单测。
     */
    fun star(i: Int): Triple<Float, Float, Float> {
        val fx = frac(i * 0.6180339f + 0.137f)
        val fy = frac(i * 0.3819660f + 0.071f + (i * i) * 0.0113f) * 0.76f
        val r = 0.7f + (i % 4) * 0.28f
        return Triple(fx, fy, r)
    }

    private fun frac(v: Float): Float = ((v % 1f) + 1f) % 1f
}

/**
 * 生成式极光动态层：静态丝带 / 星空主体来自 gen_bg_light / gen_bg_dark（画在壁纸层），
 * 这里只叠加会动的光：时段日月光晕、4 道柔光束、48s 斜向流光扫掠、右上律动环滑行弧、
 * 星屑闪烁、光尘 / 流萤 / 流星。
 *
 * 不参与布局、不拦截点击；位置全部用比例表达，720×1600 到平板都自适应。
 * 关闭交互光效 / 降低动效时定格成一张干净的光影静帧。
 */
@Composable
fun LyAuroraDecor(
    primary: Color,
    secondary: Color,
    warm: Color,
    modifier: Modifier = Modifier,
    /**
     * 时光色律：非空时在原有极光装饰上叠加时段光效——
     * 晨 / 午 / 昏 / 夜的日月光晕与光束、光尘 / 草露 / 流萤粒子、夜晚流星，
     * 并按 mood.starAlpha 增减星屑、mood.orbitScale 调轨道速度。
     * 为空时回退固定观感。
     */
    mood: TimeMoodScheme? = null,
) {
    val dark = LocalIsDark.current
    val fx = LocalFxRunning.current && LocalLightFxEnabled.current && !LocalReduceMotion.current
    val tr = rememberInfiniteTransition(label = "auroraDecor")
    val animatedPhase by tr.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(48000, easing = LinearEasing), RepeatMode.Restart),
        label = "auroraDecorPhase",
    )
    val fallback = remember { mutableFloatStateOf(0.18f) }
    val phase = if (fx) animatedPhase else fallback.value
    val p = phase * 2f * PI.toFloat()
    val orbitDeg = phase * 360f * (mood?.orbitScale ?: 1f)
    val orbitP = p * (mood?.orbitScale ?: 1f)
    val lightK = if (dark) 0.86f else 1f
    // 基础极光层仍沿用页面背景色，但向时段情绪色靠拢，避免与时段特效各唱各的。
    val accentA = if (mood != null) lerp(primary, mood.accent, 0.55f) else primary
    val accentB = if (mood != null) lerp(secondary, mood.accent2, 0.55f) else secondary
    val accentW = if (mood != null) lerp(warm, mood.glow, 0.60f) else warm
    val starK = mood?.starAlpha ?: 1f

    Canvas(modifier) {
        val w = size.width
        val h = size.height

        // ⓪ 时段主光晕：晨 / 午的日轮、黄昏的落日光团、夜晚的月辉。
        // 位置由 mood.orbX / orbY 决定，正好落在生成式背景右上唱片环的圆心附近。
        val orbCenter = if (mood != null) Offset(w * mood.orbX, h * mood.orbY) else Offset.Zero
        if (mood != null && mood.orbAlpha > 0.01f) {
            val pulse = if (fx) 1f + 0.04f * sin(p * 0.8f) else 1f
            val haloR = w * (0.20f + 0.16f * mood.orbAlpha) * pulse
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        mood.glow.copy(alpha = (0.42f * mood.orbAlpha * lightK).coerceAtMost(0.55f)),
                        mood.accent.copy(alpha = 0.16f * mood.orbAlpha * lightK),
                        Color.Transparent,
                    ),
                    center = orbCenter,
                    radius = haloR,
                ),
                radius = haloR,
                center = orbCenter,
            )
            val discR = (if (mood.phase == TimeMoodPhase.NOON) 10f else 13f).dp.toPx()
            drawCircle(
                color = mood.glow.copy(alpha = 0.26f * mood.orbAlpha * lightK),
                radius = discR * 2.6f,
                center = orbCenter,
            )
            drawCircle(
                color = lerp(mood.glow, Color.White, 0.55f).copy(alpha = 0.62f * mood.orbAlpha * lightK),
                radius = discR,
                center = orbCenter,
            )
        }

        // ⓪b 时段光束：从日 / 月位置向画面左下方扇开 4 道柔光，随呼吸轻微摆动。
        if (mood != null && mood.rayAlpha > 0.02f) {
            val rayAngles = floatArrayOf(-76f, -56f, -36f, -20f)
            val rayBase = floatArrayOf(0.15f, 0.12f, 0.10f, 0.07f)
            rayAngles.forEachIndexed { i, deg ->
                val sway = if (fx) sin(p * 0.45f + i * 1.2f) * 2.2f else 0f
                val breathe = if (fx) 0.72f + 0.28f * sin(p * 0.9f + i * 1.5f) else 0.86f
                rotate(degrees = deg + sway, pivot = orbCenter) {
                    val rayH = (10f + i * 3.5f).dp.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                mood.glow.copy(alpha = rayBase[i] * mood.rayAlpha * lightK * breathe),
                                mood.accent.copy(alpha = rayBase[i] * 0.55f * mood.rayAlpha * lightK * breathe),
                                Color.Transparent,
                            ),
                            startX = orbCenter.x - w * 0.95f,
                            endX = orbCenter.x + w * 0.30f,
                        ),
                        topLeft = Offset(orbCenter.x - w * 0.95f, orbCenter.y - rayH * 0.5f - i * 2.dp.toPx()),
                        size = Size(w * 1.25f, rayH),
                    )
                }
            }
        }

        // ① 斜向流光扫掠：一束很淡的极光薄纱每 48s 从左下扫到右上，
        // 与生成式背景的静态丝带形成「静中有动」的层次，不遮挡任何卡片文字。
        val sweepX = (phase * 1.7f - 0.35f) * w
        rotate(degrees = -24f, pivot = Offset(w * 0.5f, h * 0.30f)) {
            val bandW = w * 0.62f
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        accentB.copy(alpha = 0.085f * lightK),
                        accentW.copy(alpha = 0.115f * lightK),
                        accentA.copy(alpha = 0.075f * lightK),
                        Color.Transparent,
                    ),
                    startX = sweepX - bandW * 0.5f,
                    endX = sweepX + bandW * 0.5f,
                ),
                topLeft = Offset(0f, h * 0.02f),
                size = Size(w, h * 0.62f),
            )
        }

        // ② 右上「律动环」动态化：沿生成式背景已有的唱片纹，叠加两道缓慢滑行的柔光弧与 5 颗轨道珠。
        val ringCenter = Offset(w * 0.80f, h * 0.125f)
        val radii = floatArrayOf(w * 0.30f, w * 0.43f)
        listOf(0, 1).forEachIndexed { k, idx ->
            val r = radii[idx]
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(
                        Color.Transparent,
                        accentA.copy(alpha = 0.34f * lightK),
                        accentW.copy(alpha = 0.26f * lightK),
                        Color.Transparent,
                    ),
                    center = ringCenter,
                ),
                startAngle = orbitDeg * (if (k == 0) 1f else -0.72f) + k * 150f,
                sweepAngle = 46f,
                useCenter = false,
                topLeft = Offset(ringCenter.x - r, ringCenter.y - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        repeat(5) { i ->
            val ang = orbitP + i * (2f * PI.toFloat() / 5f)
            val r = radii[1]
            drawCircle(
                color = (if (i % 2 == 0) accentW else accentA).copy(alpha = 0.42f * lightK),
                radius = 1.6.dp.toPx(),
                center = Offset(ringCenter.x + cos(ang) * r, ringCenter.y + sin(ang) * r),
            )
        }

        // ③ 星屑：散在页面上半区慢速闪烁（位置来自纯函数 star(i)，与单测一致）。
        val starCount = if (mood != null) (22f * starK).roundToInt().coerceIn(4, 28) else 22
        val starGain = if (mood != null) 0.32f + 0.68f * starK else 1f
        repeat(starCount) { i ->
            val (fxp, fyp, rDp) = LyAurora.star(i)
            val twinkle = if (fx) 0.5f + 0.5f * sin(p * 1.4f + i * 1.7f) else 0.55f
            val col = when (i % 4) {
                0 -> accentW
                1 -> accentA
                2 -> Color.White
                else -> accentB
            }
            drawCircle(
                color = col.copy(alpha = (0.14f + 0.22f * twinkle) * lightK * starGain),
                radius = rDp.dp.toPx(),
                center = Offset(w * fxp, h * fyp),
            )
        }
        val sparkles = listOf(
            Triple(0.085f, 0.145f, accentW),
            Triple(0.705f, 0.045f, Color.White),
            Triple(0.955f, 0.295f, accentA),
            Triple(0.115f, 0.545f, accentB),
            Triple(0.80f, 0.66f, accentW),
        )
        val sparkleGain = if (mood != null) 0.45f + 0.55f * starK else 1f
        sparkles.forEachIndexed { i, (sx, sy, col) ->
            val breathe = if (fx) 0.65f + 0.35f * sin(p * 1.6f + i * 1.3f) else 0.8f
            val c = Offset(w * sx, h * sy)
            val arm = (4.2f + 1.6f * breathe).dp.toPx()
            val a = 0.32f * breathe * lightK * sparkleGain
            drawLine(col.copy(alpha = a), Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), strokeWidth = 1.1.dp.toPx(), cap = StrokeCap.Round)
            drawLine(col.copy(alpha = a), Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), strokeWidth = 1.1.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(col.copy(alpha = 0.55f * breathe * lightK * sparkleGain), radius = 1.25.dp.toPx(), center = c)
        }

        // ③b 时段粒子：晨露 / 浮尘 / 流萤与夜晚流星。
        if (mood != null) {
            val moteA = mood.moteAlpha
            if (moteA > 0.02f) {
                val moteCore = when (mood.phase) {
                    TimeMoodPhase.MORNING -> lerp(Color.White, mood.glow, 0.55f)
                    TimeMoodPhase.NOON -> lerp(Color.White, mood.glow, 0.40f)
                    TimeMoodPhase.DUSK -> lerp(Color.White, mood.glow, 0.65f)
                    TimeMoodPhase.NIGHT -> lerp(Color.White, mood.glow, 0.25f)
                }
                val count = (14f * (0.35f + 0.65f * moteA)).roundToInt().coerceIn(4, 16)
                for (i in 0 until count) {
                    val (mx, my, mr) = TimeMood.mote(i)
                    val driftX = if (fx) sin(p * 0.55f + i * 1.31f) * 12.dp.toPx() else 0f
                    val driftY = if (fx) cos(p * 0.42f + i * 0.93f) * 9.dp.toPx() else 0f
                    val tw = if (fx) 0.5f + 0.5f * sin(p * 2.1f + i * 1.7f) else 0.78f
                    val c = Offset(w * mx + driftX, h * my + driftY)
                    val r = mr.dp.toPx()
                    val a = moteA * (0.42f + 0.58f * tw) * lightK
                    drawCircle(
                        color = moteCore.copy(alpha = (0.16f * a).coerceAtMost(0.40f)),
                        radius = r * 3.4f,
                        center = c,
                    )
                    drawCircle(
                        color = moteCore.copy(alpha = (0.70f * a).coerceAtMost(0.90f)),
                        radius = r,
                        center = c,
                    )
                }
            }
            val flyA = mood.fireflyAlpha
            if (flyA > 0.03f) {
                val flyCount = (9f * flyA).roundToInt().coerceIn(1, 9)
                val flyCol = lerp(Color(0xFFFFE38A), mood.glow, 0.72f)
                val flyCore = lerp(Color(0xFFFFF6C8), Color.White, 0.55f).let { lerp(it, mood.glow, 0.22f) }
                for (i in 0 until flyCount) {
                    val (fxp, fyp, fr) = TimeMood.mote(i + 40)
                    val driftX = if (fx) sin(p * 0.75f + i * 2.13f) * 28.dp.toPx() else 0f
                    val driftY = if (fx) cos(p * 0.58f + i * 1.71f) * 20.dp.toPx() else 0f
                    val blink = if (fx) 0.35f + 0.65f * (0.5f + 0.5f * sin(p * 3.4f + i * 2.6f)) else 0.72f
                    val c = Offset(w * fxp + driftX, h * (0.30f + fyp * 0.60f) + driftY)
                    val r = (fr * 0.9f).dp.toPx()
                    drawCircle(
                        color = flyCol.copy(alpha = (0.20f * flyA * blink * lightK).coerceAtMost(0.35f)),
                        radius = r * 5.5f,
                        center = c,
                    )
                    drawCircle(
                        color = flyCol.copy(alpha = (0.55f * flyA * blink * lightK).coerceAtMost(0.75f)),
                        radius = r * 2.2f,
                        center = c,
                    )
                    drawCircle(
                        color = flyCore.copy(alpha = (0.88f * flyA * blink * lightK).coerceAtMost(0.95f)),
                        radius = r * 0.75f,
                        center = c,
                    )
                }
            }
            if (fx && mood.meteorAlpha > 0.02f) {
                val meteorCol = lerp(Color.White, mood.glow, 0.35f)
                repeat(3) { i ->
                    val prog = ((phase * (3f + i * 0.7f) + i * 0.31f + 0.07f) % 1f + 1f) % 1f
                    if (prog < 0.13f) {
                        val t = prog / 0.13f
                        val headX = w * (0.92f - i * 0.15f) - w * 0.30f * t
                        val headY = h * (0.055f + i * 0.065f) + h * 0.13f * t
                        val tailLen = w * (0.16f + i * 0.03f)
                        val dirX = -w * 0.30f
                        val dirY = h * 0.13f
                        val norm = kotlin.math.hypot(dirX.toDouble(), dirY.toDouble()).toFloat().coerceAtLeast(1f)
                        val tx = headX - (dirX / norm) * tailLen
                        val ty = headY - (dirY / norm) * tailLen
                        val fade = sin(t * PI.toFloat()).coerceIn(0f, 1f) * mood.meteorAlpha * lightK
                        drawLine(
                            brush = Brush.linearGradient(
                                listOf(
                                    Color.Transparent,
                                    meteorCol.copy(alpha = 0.55f * fade),
                                    Color.White.copy(alpha = 0.85f * fade),
                                ),
                                start = Offset(tx, ty),
                                end = Offset(headX, headY),
                            ),
                            start = Offset(tx, ty),
                            end = Offset(headX, headY),
                            strokeWidth = 1.8.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.90f * fade),
                            radius = 1.6.dp.toPx(),
                            center = Offset(headX, headY),
                        )
                    }
                }
            }
        }

        // ④ 底部极淡的暖色地平线渐变，托一下底部内容（黄昏 / 晨光时略提亮）。
        val horizonAlpha = if (mood != null) (0.07f + 0.07f * mood.rayAlpha) * lightK else 0.07f * lightK
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color.Transparent, accentW.copy(alpha = horizonAlpha), Color.Transparent),
                startY = h * 0.80f,
                endY = h,
            ),
            topLeft = Offset(0f, h * 0.80f),
            size = Size(w, h * 0.20f),
        )
    }
}
