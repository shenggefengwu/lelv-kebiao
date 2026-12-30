package com.lelv.timetable.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// ─────────────────────────────────────────────────────────────────────────────
// v1.0.2 · HomeAmbient 时段色温（移植自乐律管家 `ui/home/HomeAmbient.kt` 的「时段氛围」段）
//
// 只保留乐律课表背景需要的纯函数：按小时映射 4 段背景与光斑色温，全部收进柔和冷调天蓝家族——
//   晨 06–10 浅雾天青；午 10–16 晴空澄蓝；昏 16–19 暮岚蔚蓝；夜 19–06 浅色模式月白蓝 / 深色模式黑蓝。
// 相邻时段之间按小时线性插值，避免“整点跳色”。天气氛围部分乐律课表用不到，未移植。
// ─────────────────────────────────────────────────────────────────────────────

enum class HomeAmbientPeriod(val label: String) {
    MORNING("晨"),
    NOON("午"),
    DUSK("昏"),
    NIGHT("夜"),
}

/** 一个时刻对应的背景色温方案；颜色已按需求向时段色插值，alpha 为光斑整体倍率。 */
data class HomeAmbientScheme(
    val period: HomeAmbientPeriod,
    val bgWash: Color,
    val blobA: Color,
    val blobB: Color,
    val blobAlpha: Float,
    /** 第三团「点睛」光斑：同样属于冷调天蓝家族，只负责柔化层次，不再引入暖橙 / 玫瑰。 */
    val accent: Color = Color.Transparent,
)

object HomeAmbient {

    private data class Knot(
        val hour: Float,
        val period: HomeAmbientPeriod,
        val washLight: Color,
        val washDark: Color,
        val blobALight: Color,
        val blobADark: Color,
        val blobBLight: Color,
        val blobBDark: Color,
        val alpha: Float,
        val accentLight: Color,
        val accentDark: Color,
    )

    private val knots = listOf(
        // 夜（19–06）：浅色模式是月白蓝（保持深色字可读），深色模式压到接近黑蓝的深夜墨蓝
        Knot(
            0f, HomeAmbientPeriod.NIGHT,
            Color(0xFFD3E1F4), Color(0xFF050B17),
            Color(0xFF86ABE8), Color(0xFF2E5FA8),
            Color(0xFFA3C4F2), Color(0xFF3B78C4),
            0.80f,
            Color(0xFF5E9BE8), Color(0xFF6AA8FF),
        ),
        // 凌晨 0–5 点保持夜深色（光斑 ×0.8），5 点后再向晨色过渡
        Knot(
            5f, HomeAmbientPeriod.NIGHT,
            Color(0xFFD3E1F4), Color(0xFF050B17),
            Color(0xFF86ABE8), Color(0xFF2E5FA8),
            Color(0xFFA3C4F2), Color(0xFF3B78C4),
            0.80f,
            Color(0xFF5E9BE8), Color(0xFF6AA8FF),
        ),
        // 晨（06–10）：浅雾天青底 + 清透天蓝光斑 + 冰青点睛
        Knot(
            7.5f, HomeAmbientPeriod.MORNING,
            Color(0xFFEBF5FF), Color(0xFF0A1B30),
            Color(0xFF8CC6FF), Color(0xFF3F7BC2),
            Color(0xFFB7D9FF), Color(0xFF5A9BE0),
            1.00f,
            Color(0xFF7AB8FF), Color(0xFF7FC2FF),
        ),
        // 午（10–16）：晴空澄蓝底 + 天空蓝 / 冰青光斑
        Knot(
            13f, HomeAmbientPeriod.NOON,
            Color(0xFFE4F3FF), Color(0xFF0D2342),
            Color(0xFF6FB9FF), Color(0xFF4A8ADB),
            Color(0xFF8FD6FF), Color(0xFF5BB5E8),
            1.00f,
            Color(0xFF5AB8FF), Color(0xFF7CCBFF),
        ),
        // 昏（16–19）：暮岚蔚蓝底 + 灰蓝 / 浅靛蓝光斑，为切入墨蓝夜空做铺垫
        Knot(
            17.5f, HomeAmbientPeriod.DUSK,
            Color(0xFFD8E7FA), Color(0xFF09172B),
            Color(0xFF7FA7E8), Color(0xFF3B6CB8),
            Color(0xFF9DC3F0), Color(0xFF5B8FD4),
            0.95f,
            Color(0xFF6F9FE8), Color(0xFF86B4F2),
        ),
        // 夜（19–24）：回到墨蓝星夜
        Knot(
            21f, HomeAmbientPeriod.NIGHT,
            Color(0xFFD3E1F4), Color(0xFF050B17),
            Color(0xFF86ABE8), Color(0xFF2E5FA8),
            Color(0xFFA3C4F2), Color(0xFF3B78C4),
            0.80f,
            Color(0xFF5E9BE8), Color(0xFF6AA8FF),
        ),
        Knot(
            24f, HomeAmbientPeriod.NIGHT,
            Color(0xFFD3E1F4), Color(0xFF050B17),
            Color(0xFF86ABE8), Color(0xFF2E5FA8),
            Color(0xFFA3C4F2), Color(0xFF3B78C4),
            0.80f,
            Color(0xFF5E9BE8), Color(0xFF6AA8FF),
        ),
    )

    /** 小时（可带分钟小数，如 17.5）→ 时段；用于文案/调试与单测。 */
    fun periodOf(hour: Float): HomeAmbientPeriod {
        val h = ((hour % 24f) + 24f) % 24f
        return when {
            h >= 6f && h < 10f -> HomeAmbientPeriod.MORNING
            h >= 10f && h < 16f -> HomeAmbientPeriod.NOON
            h >= 16f && h < 19f -> HomeAmbientPeriod.DUSK
            else -> HomeAmbientPeriod.NIGHT
        }
    }

    /**
     * 取 [hour]（24 小时制，可带小数）时刻的色温方案。
     * 用 5 个锚点做分段线性插值：1 小时内自然过渡，不会整点突然跳色。
     */
    fun scheme(hour: Float, dark: Boolean): HomeAmbientScheme {
        val h = ((hour % 24f) + 24f) % 24f
        val lower = knots.lastOrNull { it.hour <= h } ?: knots.first()
        val upper = knots.firstOrNull { it.hour >= h } ?: knots.last()
        val span = (upper.hour - lower.hour).takeIf { it > 0.001f } ?: 1f
        val t = ((h - lower.hour) / span).coerceIn(0f, 1f)
        return HomeAmbientScheme(
            period = periodOf(h),
            bgWash = lerp(if (dark) lower.washDark else lower.washLight, if (dark) upper.washDark else upper.washLight, t),
            blobA = lerp(if (dark) lower.blobADark else lower.blobALight, if (dark) upper.blobADark else upper.blobALight, t),
            blobB = lerp(if (dark) lower.blobBDark else lower.blobBLight, if (dark) upper.blobBDark else upper.blobBLight, t),
            blobAlpha = lower.alpha + (upper.alpha - lower.alpha) * t,
            accent = lerp(if (dark) lower.accentDark else lower.accentLight, if (dark) upper.accentDark else upper.accentLight, t),
        )
    }

    /**
     * 把时段方案叠到主题原始极光 token 上：只改参数，不新增 View。
     * 时光色律以冷调天蓝为主体，所以覆盖力度到 0.90：
     * 三段背景各自取色（顶部提亮 / 中部底色 / 底部偏第二光斑），光斑只换色相、保留 token 原 alpha。
     */
    fun applyToBackground(
        baseStops: List<Color>,
        baseBlobA: Color,
        baseBlobB: Color,
        scheme: HomeAmbientScheme,
        intensity: Float = 1f,
    ): Triple<List<Color>, Color, Color> {
        val kk = intensity.coerceIn(0f, 1f)
        if (kk <= 0f) return Triple(baseStops, baseBlobA, baseBlobB)
        val k = 0.90f * kk
        val wash = scheme.bgWash
        val lum = wash.red * 0.2126f + wash.green * 0.7152f + wash.blue * 0.0722f
        val bright = lum > 0.55f
        val top = if (bright) lerp(wash, Color.White, 0.24f) else lerp(wash, Color(0xFF03060E), 0.28f)
        val bottom = lerp(wash, scheme.blobB, if (bright) 0.26f else 0.18f)
        val n = baseStops.size
        val stops = baseStops.mapIndexed { i, base ->
            val f = if (n <= 1) 0.5f else i.toFloat() / (n - 1).toFloat()
            val target = if (f < 0.5f) lerp(top, wash, f * 2f) else lerp(wash, bottom, (f - 0.5f) * 2f)
            lerp(base, target, k)
        }
        val blobA = blendHue(baseBlobA, scheme.blobA, 0.84f * kk)
        val blobB = blendHue(baseBlobB, scheme.blobB, 0.84f * kk)
        return Triple(stops, blobA, blobB)
    }

    /** 只换色相、保留底色自己的 alpha：光斑透明度由主题 token 统一掌控。 */
    private fun blendHue(base: Color, target: Color, t: Float): Color {
        if (t <= 0f) return base
        val tt = t.coerceIn(0f, 1f)
        return Color(
            red = base.red + (target.red - base.red) * tt,
            green = base.green + (target.green - base.green) * tt,
            blue = base.blue + (target.blue - base.blue) * tt,
            alpha = base.alpha,
        )
    }
}
