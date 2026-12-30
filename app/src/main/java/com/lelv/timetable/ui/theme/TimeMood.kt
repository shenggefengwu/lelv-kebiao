package com.lelv.timetable.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.delay
import java.time.LocalDateTime

// ─────────────────────────────────────────────────────────────────────────────
// v1.0.2 · 时光色律（Time Mood）· 冷调天蓝 → 墨蓝星夜
// —— 逐行移植自乐律管家 `ui/theme/TimeMood.kt`（v2.00.x 现役），纯函数与单测口径一致。
//
// 乐律课表始终开启「随时间变化」：软件内的色调与背景装饰特效随现实时间连续流转，
// 不管浅色还是深色模式，都以柔和冷调天蓝为主体：
//   晨光（06–10）浅雾天青 + 晨露光尘 + 清透光束
//   晴昼（10–16）晴空澄蓝 + 流云浮光 + 轻盈日光
//   暮色（16–19）暮岚蔚蓝 + 晚风星屑 + 冰蓝流萤
//   星夜（19–06）墨海深蓝 + 月辉 + 星屑 / 流星（深色模式压到黑蓝）
//
// 四段之间用与 HomeAmbient 相同的锚点（0 / 5 / 7.5 / 13 / 17.5 / 21 / 24）线性插值，
// 避免整点跳色。这里只放纯函数：色板、特效强度、标题渐变、卡片光环调色与 mote 位置，
// 全部可单测；真正的绘制在 LyAuroraDecor 与各页主题 token 里。
// ─────────────────────────────────────────────────────────────────────────────

/** 当前是否提供时光色律方案；关闭开关或未注入时为 null，全部组件回退静态基线。 */
val LocalTimeMood = staticCompositionLocalOf<TimeMoodScheme?> { null }

enum class TimeMoodPhase(
    /** 关闭开关时首页时段胶囊沿用的常规标签。 */
    val label: String,
    /** 开启时光色律后首页时段胶囊显示的意境标签。 */
    val moodLabel: String,
    /** 设置页与验收文案里的短描述。 */
    val tagline: String,
) {
    MORNING("晨间", "晨光", "浅雾天青 · 晨露与微光"),
    NOON("午间", "晴昼", "晴空澄蓝 · 流云与浮光"),
    DUSK("黄昏", "暮色", "暮岚蔚蓝 · 晚风与星屑"),
    NIGHT("夜晚", "星夜", "墨海深蓝 · 星河与月辉"),
}

/**
 * 一个时刻的全局色调 + 时段特效参数（已按小时插值，颜色分浅 / 深色两套）。
 */
data class TimeMoodScheme(
    val phase: TimeMoodPhase,
    val hour: Float,
    val dark: Boolean,
    /** 主情绪强调色（标题、Dock 镜头、卡片光环调色）。 */
    val accent: Color,
    /** 副情绪强调色（冷 / 紫 / 玫瑰互补色）。 */
    val accent2: Color,
    /** 高光色（日 / 月 / 余晖 / 露珠）。 */
    val glow: Color,
    /** 玻璃纸底染色（只叠在卡片 tint 上，保持正文对比度）。 */
    val paper: Color,
    /** 控件用深色版强调色（浅色模式下保证按钮 / 开关 / 标签对比度）。 */
    val control: Color,
    /** 星屑亮度倍率 0..1。 */
    val starAlpha: Float,
    /** 日光 / 余晖光束强度 0..1。 */
    val rayAlpha: Float,
    /** 光尘 / 草露 / 浮光粒子强度 0..1。 */
    val moteAlpha: Float,
    /** 流萤强度 0..1（黄昏最高）。 */
    val fireflyAlpha: Float,
    /** 流星强度 0..1（夜晚最高）。 */
    val meteorAlpha: Float,
    /** 律动环 / 轨道珠速度倍率 0.8..1.2。 */
    val orbitScale: Float,
    /** 日 / 月光晕的位置（宽 / 高比例）。 */
    val orbX: Float,
    val orbY: Float,
    /** 日 / 月光晕强度 0..1。 */
    val orbAlpha: Float,
)

object TimeMood {

    private data class Knot(
        val hour: Float,
        val accentLight: Color,
        val accentDark: Color,
        val accent2Light: Color,
        val accent2Dark: Color,
        val glowLight: Color,
        val glowDark: Color,
        val paperLight: Color,
        val paperDark: Color,
        val controlLight: Color,
        val controlDark: Color,
        val star: Float,
        val ray: Float,
        val mote: Float,
        val firefly: Float,
        val meteor: Float,
        val orbit: Float,
        val orbX: Float,
        val orbY: Float,
        val orbAlpha: Float,
    )

    private val nightKnot = Knot(
        0f,
        // 墨蓝深夜：所有颜色都压在冷蓝家族里，绝不混入暖橙 / 紫红。
        Color(0xFF3A62B0), Color(0xFF6F9FF2),
        Color(0xFF4C82CC), Color(0xFF6F9BE0),
        Color(0xFFC9DCFF), Color(0xFFB8D2FF),
        Color(0xFFE7F0FC), Color(0xFFCFE0FF),
        Color(0xFF34599C), Color(0xFFA9C6FF),
        star = 1.00f, ray = 0.06f, mote = 0.32f, firefly = 0.50f, meteor = 0.85f,
        orbit = 0.90f, orbX = 0.82f, orbY = 0.10f, orbAlpha = 0.62f,
    )

    private val knots = listOf(
        // 夜（00–05）与（21–24）：墨海深蓝 + 月辉冰蓝，星屑满格、流星偶发
        nightKnot,
        nightKnot.copy(hour = 5f),
        // 晨（07:30 锚点）：浅雾天青 + 清透天蓝，光束与晨露最盛
        Knot(
            7.5f,
            Color(0xFF2F8BD8), Color(0xFF8CCBFF),
            Color(0xFF3CB5DD), Color(0xFF7FD9F2),
            Color(0xFFD6EEFF), Color(0xFFCFE8FF),
            Color(0xFFF0F8FF), Color(0xFFD9EBFF),
            Color(0xFF1E74C2), Color(0xFFB9DEFF),
            star = 0.18f, ray = 1.00f, mote = 1.00f, firefly = 0.10f, meteor = 0.00f,
            orbit = 1.05f, orbX = 0.84f, orbY = 0.12f, orbAlpha = 0.78f,
        ),
        // 午（13:00 锚点）：晴空澄蓝 + 冰青副色，星屑收淡、光束清透
        Knot(
            13f,
            Color(0xFF1684E4), Color(0xFF67C8FF),
            Color(0xFF1FA6E8), Color(0xFF5DD2F2),
            Color(0xFFE0F4FF), Color(0xFFDCF2FF),
            Color(0xFFF2FAFF), Color(0xFFE0F1FF),
            Color(0xFF0F70C8), Color(0xFFA6D9FF),
            star = 0.10f, ray = 0.62f, mote = 0.56f, firefly = 0.00f, meteor = 0.00f,
            orbit = 1.12f, orbX = 0.80f, orbY = 0.04f, orbAlpha = 0.55f,
        ),
        // 昏（17:30 锚点）：暮岚蔚蓝 + 灰蓝副色，冰蓝流萤最亮、日轮压低
        Knot(
            17.5f,
            Color(0xFF4C7FC6), Color(0xFFA7B9F5),
            Color(0xFF5BA7D6), Color(0xFF8FB6F2),
            Color(0xFFCBE0FF), Color(0xFFC4D6FF),
            Color(0xFFE9F2FE), Color(0xFFD3E2FF),
            Color(0xFF2D63A6), Color(0xFFB7CFFF),
            star = 0.48f, ray = 0.92f, mote = 0.86f, firefly = 0.95f, meteor = 0.12f,
            orbit = 0.98f, orbX = 0.78f, orbY = 0.42f, orbAlpha = 0.85f,
        ),
        // 夜（21:00 起）：回到墨海深蓝
        nightKnot.copy(hour = 21f),
        nightKnot.copy(hour = 24f),
    )

    /** 小时（可带分钟小数）→ 时段；边界与 HomeAmbient 一致：6 / 10 / 16 / 19。 */
    fun phaseOf(hour: Float): TimeMoodPhase {
        val h = normalizeHour(hour)
        return when {
            h >= 6f && h < 10f -> TimeMoodPhase.MORNING
            h >= 10f && h < 16f -> TimeMoodPhase.NOON
            h >= 16f && h < 19f -> TimeMoodPhase.DUSK
            else -> TimeMoodPhase.NIGHT
        }
    }

    /**
     * 取 [hour]（24 小时制，可带小数）的时光色律方案。
     * 锚点间分段线性插值：一小时内连续过渡，不会整点突然换色。
     */
    fun scheme(hour: Float, dark: Boolean): TimeMoodScheme {
        val h = normalizeHour(hour)
        val lower = knots.lastOrNull { it.hour <= h } ?: knots.first()
        val upper = knots.firstOrNull { it.hour >= h } ?: knots.last()
        val span = (upper.hour - lower.hour).takeIf { it > 0.001f } ?: 1f
        val t = ((h - lower.hour) / span).coerceIn(0f, 1f)
        return TimeMoodScheme(
            phase = phaseOf(h),
            hour = h,
            dark = dark,
            accent = lerp(if (dark) lower.accentDark else lower.accentLight, if (dark) upper.accentDark else upper.accentLight, t),
            accent2 = lerp(if (dark) lower.accent2Dark else lower.accent2Light, if (dark) upper.accent2Dark else upper.accent2Light, t),
            glow = lerp(if (dark) lower.glowDark else lower.glowLight, if (dark) upper.glowDark else upper.glowLight, t),
            paper = lerp(if (dark) lower.paperDark else lower.paperLight, if (dark) upper.paperDark else upper.paperLight, t),
            control = lerp(if (dark) lower.controlDark else lower.controlLight, if (dark) upper.controlDark else upper.controlLight, t),
            starAlpha = lerpF(lower.star, upper.star, t),
            rayAlpha = lerpF(lower.ray, upper.ray, t),
            moteAlpha = lerpF(lower.mote, upper.mote, t),
            fireflyAlpha = lerpF(lower.firefly, upper.firefly, t),
            meteorAlpha = lerpF(lower.meteor, upper.meteor, t),
            orbitScale = lerpF(lower.orbit, upper.orbit, t),
            orbX = lerpF(lower.orbX, upper.orbX, t),
            orbY = lerpF(lower.orbY, upper.orbY, t),
            orbAlpha = lerpF(lower.orbAlpha, upper.orbAlpha, t),
        )
    }

    /** 把本页基础强调色向当前时段情绪色靠拢（默认 58%，保留页面原有语义记忆）。 */
    fun mixAccent(base: Color, mood: TimeMoodScheme?, amount: Float = 0.58f): Color {
        if (mood == null) return base
        return lerp(base, mood.accent, amount.coerceIn(0f, 1f))
    }

    /**
     * 卡片语义色向时段高光轻混，让每张卡仍能辨认，但整体落在同一套冷调天蓝 / 墨蓝色温里。
     */
    fun tintAura(base: Color, mood: TimeMoodScheme?, amount: Float = 0.16f): Color {
        if (mood == null) return base
        val moodTone = lerp(mood.accent, mood.glow, 0.35f)
        return lerp(base, moodTone, amount.coerceIn(0f, 0.40f))
    }

    /** 光环强度微调：黄昏流萤时段略提亮，白天保持基准。 */
    fun auraStrengthMultiplier(mood: TimeMoodScheme?): Float =
        if (mood == null) 1f else 1f + 0.08f * mood.fireflyAlpha.coerceIn(0f, 1f)

    /** 双色 / 三色渐变标题。 */
    fun titleColors(mood: TimeMoodScheme, dark: Boolean): List<Color> {
        return if (dark) {
            listOf(
                Color(0xFFF3F9FF),
                lerp(Color(0xFFD9EEFF), mood.glow, 0.72f),
                lerp(Color(0xFFC7E2FF), mood.accent2, 0.78f),
            )
        } else {
            val ink = Color(0xFF0B1E3A)
            listOf(
                ink,
                lerp(ink, mood.control, 0.72f),
                lerp(ink, mood.accent2, 0.78f),
            )
        }
    }

    /** 白字小徽标的双色渐变。 */
    fun badgeColors(mood: TimeMoodScheme, dark: Boolean): List<Color> {
        return if (dark) {
            listOf(mood.accent, mood.accent2)
        } else {
            listOf(mood.control, lerp(mood.accent2, mood.control, 0.32f))
        }
    }

    /** 把 M3 配色方案里的控件 / 容器 / 描边向时段色温靠拢（错误色等语义色保持不动）。 */
    fun tintColorScheme(base: ColorScheme, mood: TimeMoodScheme, dark: Boolean): ColorScheme {
        return base.copy(
            primary = lerp(base.primary, mood.control, if (dark) 0.72f else 0.76f),
            secondary = lerp(base.secondary, mood.accent2, 0.68f),
            tertiary = lerp(base.tertiary, mood.glow, 0.60f),
            primaryContainer = lerp(base.primaryContainer, mood.accent, 0.56f),
            secondaryContainer = lerp(base.secondaryContainer, mood.accent2, 0.52f),
            surfaceTint = lerp(base.surfaceTint, mood.accent, 0.74f),
            outline = lerp(base.outline, mood.accent, 0.36f),
            outlineVariant = lerp(base.outlineVariant, mood.accent2, 0.34f),
        )
    }

    /**
     * 第 i 颗光尘 / 流萤的位置（宽 / 高比例，半径 dp）。
     * 与 LyAurora.star 采用不同的黄金比例序列，避免粒子与星屑重叠成网格。
     */
    fun mote(i: Int): Triple<Float, Float, Float> {
        val fx = frac(i * 0.7548776f + 0.219f)
        val fy = frac(i * 0.5698403f + 0.083f + (i * i) * 0.0071f)
        val r = 1.1f + (i % 4) * 0.35f
        return Triple(fx, 0.06f + fy * 0.86f, r)
    }

    fun nowHour(now: LocalDateTime = LocalDateTime.now()): Float =
        now.hour + now.minute / 60f + now.second / 3600f

    private fun normalizeHour(hour: Float): Float = ((hour % 24f) + 24f) % 24f

    private fun frac(v: Float): Float = ((v % 1f) + 1f) % 1f

    private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

/**
 * 全局共用的分钟级时间状态：每 30 秒刷新一次（跨分钟更及时，跨小时也能平滑插值）。
 * 不持有任何协程状态，不依赖网络；页面不可见时随组合生命周期自动停。
 */
@Composable
fun rememberTimeMoodHour(): Float {
    val state = remember { mutableFloatStateOf(TimeMood.nowHour()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            state.floatValue = TimeMood.nowHour()
        }
    }
    return state.floatValue
}
