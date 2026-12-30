package com.lelv.timetable.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * v1.0.2：时光色律（TimeMood）+ 时段氛围（HomeAmbient）纯函数测试。
 * 数值口径与乐律管家 `ui/theme/TimeMood.kt`、`ui/home/HomeAmbient.kt` 一致。
 */
class TimeMoodTest {

    @Test
    fun phase_boundaries_matchHomeAmbient() {
        assertEquals(TimeMoodPhase.NIGHT, TimeMood.phaseOf(0f))
        assertEquals(TimeMoodPhase.NIGHT, TimeMood.phaseOf(5.99f))
        assertEquals(TimeMoodPhase.MORNING, TimeMood.phaseOf(6f))
        assertEquals(TimeMoodPhase.MORNING, TimeMood.phaseOf(9.99f))
        assertEquals(TimeMoodPhase.NOON, TimeMood.phaseOf(10f))
        assertEquals(TimeMoodPhase.NOON, TimeMood.phaseOf(15.99f))
        assertEquals(TimeMoodPhase.DUSK, TimeMood.phaseOf(16f))
        assertEquals(TimeMoodPhase.DUSK, TimeMood.phaseOf(18.99f))
        assertEquals(TimeMoodPhase.NIGHT, TimeMood.phaseOf(19f))
        assertEquals(TimeMoodPhase.NIGHT, TimeMood.phaseOf(23.5f))
        // 越界 / 负数小时按 24 取模回绕。
        assertEquals(TimeMoodPhase.NIGHT, TimeMood.phaseOf(24f))
        assertEquals(TimeMoodPhase.MORNING, TimeMood.phaseOf(30f))
        assertEquals(TimeMoodPhase.NIGHT, TimeMood.phaseOf(-1f))
    }

    @Test
    fun phaseLabels_areTheFourColdBlueMoods() {
        assertEquals(listOf("晨光", "晴昼", "暮色", "星夜"), TimeMoodPhase.entries.map { it.moodLabel })
        assertEquals(listOf("晨间", "午间", "黄昏", "夜晚"), TimeMoodPhase.entries.map { it.label })
    }

    @Test
    fun scheme_atKnotHours_equalsKnotPalette() {
        val morning = TimeMood.scheme(7.5f, dark = false)
        assertColorEquals(Color(0xFF2F8BD8), morning.accent)
        assertColorEquals(Color(0xFF3CB5DD), morning.accent2)
        assertColorEquals(Color(0xFFD6EEFF), morning.glow)
        assertColorEquals(Color(0xFF1E74C2), morning.control)
        assertEquals(1.0f, morning.rayAlpha, 1e-4f)
        assertEquals(1.0f, morning.moteAlpha, 1e-4f)
        assertEquals(0.18f, morning.starAlpha, 1e-4f)

        val noon = TimeMood.scheme(13f, dark = false)
        assertColorEquals(Color(0xFF1684E4), noon.accent)
        assertEquals(TimeMoodPhase.NOON, noon.phase)
        assertEquals(0.10f, noon.starAlpha, 1e-4f)
        assertEquals(0f, noon.fireflyAlpha, 1e-4f)

        val dusk = TimeMood.scheme(17.5f, dark = true)
        assertColorEquals(Color(0xFFA7B9F5), dusk.accent)
        assertEquals(0.95f, dusk.fireflyAlpha, 1e-4f)
        assertEquals(0.42f, dusk.orbY, 1e-4f)
    }

    @Test
    fun scheme_darkVariantUsesDarkPalette() {
        val light = TimeMood.scheme(13f, dark = false)
        val dark = TimeMood.scheme(13f, dark = true)
        assertNotEquals(light.accent, dark.accent)
        assertColorEquals(Color(0xFF67C8FF), dark.accent)
        assertColorEquals(Color(0xFFE0F1FF), dark.paper)
        // 同一时刻两套色板的特效强度一致（只换颜色，不换节奏）。
        assertEquals(light.starAlpha, dark.starAlpha, 1e-5f)
        assertEquals(light.rayAlpha, dark.rayAlpha, 1e-5f)
        assertEquals(light.orbitScale, dark.orbitScale, 1e-5f)
    }

    @Test
    fun scheme_isContinuousAcrossHours() {
        val a = TimeMood.scheme(10.0f, false)
        val b = TimeMood.scheme(10.01f, false)
        assertTrue("跨小时不应跳色", kotlin.math.abs(a.accent.red - b.accent.red) < 0.01f)
        assertTrue(kotlin.math.abs(a.accent.blue - b.accent.blue) < 0.01f)
        assertTrue(kotlin.math.abs(a.starAlpha - b.starAlpha) < 0.01f)
        // 16:00 与 17:30 之间的中点应该落在两者之间（分段线性插值）。
        val mid = TimeMood.scheme(16.75f, false).accent
        val at16 = TimeMood.scheme(16f, false).accent
        val at175 = TimeMood.scheme(17.5f, false).accent
        val lo = minOf(at16.red, at175.red)
        val hi = maxOf(at16.red, at175.red)
        assertTrue(mid.red in (lo - 0.001f)..(hi + 0.001f))
    }

    @Test
    fun scheme_allNumericRangesAreSane() {
        var h = 0f
        while (h < 24f) {
            for (dark in listOf(false, true)) {
                val m = TimeMood.scheme(h, dark)
                assertTrue(m.starAlpha in 0f..1f)
                assertTrue(m.rayAlpha in 0f..1f)
                assertTrue(m.moteAlpha in 0f..1f)
                assertTrue(m.fireflyAlpha in 0f..1f)
                assertTrue(m.meteorAlpha in 0f..1f)
                assertTrue(m.orbitScale in 0.8f..1.2f)
                assertTrue(m.orbX in 0f..1f)
                assertTrue(m.orbY in 0f..1f)
                assertTrue(m.orbAlpha in 0f..1f)
            }
            h += 0.25f
        }
    }

    @Test
    fun meteorAndFireflyPeaks() {
        // 流星只在夜晚最强，白天为 0；流萤黄昏最高。
        assertEquals(0f, TimeMood.scheme(13f, true).meteorAlpha, 1e-4f)
        assertTrue(TimeMood.scheme(23f, true).meteorAlpha > 0.8f)
        val fireflies = listOf(7.5f, 13f, 17.5f, 23f).map { TimeMood.scheme(it, false).fireflyAlpha }
        assertEquals(fireflies.maxOrNull(), TimeMood.scheme(17.5f, false).fireflyAlpha)
    }

    @Test
    fun mixAccent_nullMoodReturnsBase_otherwiseMovesTowardMood() {
        val base = Color(0xFF1864AB)
        val mood = TimeMood.scheme(13f, false)
        assertEquals(base, TimeMood.mixAccent(base, null))
        assertNotEquals(base, TimeMood.mixAccent(base, mood))
        assertEquals(base, TimeMood.mixAccent(base, mood, 0f))
    }

    @Test
    fun tintColorScheme_movesControlsButKeepsError() {
        val baseLight = lightColorScheme(
            primary = Color(0xFF1864AB),
            error = Color(0xFFB3261E),
            outline = Color(0xFF60708C),
        )
        val moodLight = TimeMood.scheme(17.5f, dark = false)
        val tintedLight = TimeMood.tintColorScheme(baseLight, moodLight, dark = false)
        assertNotEquals(baseLight.primary, tintedLight.primary)
        assertEquals(baseLight.error, tintedLight.error)
        assertEquals(baseLight.onPrimary, tintedLight.onPrimary)
        // 浅色模式的控件主色向 mood.control 靠拢（黄昏 #2D63A6）。
        val expected = androidx.compose.ui.graphics.lerp(baseLight.primary, moodLight.control, 0.76f)
        assertEquals(expected, tintedLight.primary)

        val baseDark = darkColorScheme(
            primary = Color(0xFF6EC1FF),
            error = Color(0xFFFFB4AB),
            outline = Color(0xFF9AA9B8),
        )
        val moodDark = TimeMood.scheme(23f, dark = true)
        val tintedDark = TimeMood.tintColorScheme(baseDark, moodDark, dark = true)
        assertNotEquals(baseDark.primary, tintedDark.primary)
        assertEquals(baseDark.error, tintedDark.error)
        assertEquals(androidx.compose.ui.graphics.lerp(baseDark.primary, moodDark.control, 0.72f), tintedDark.primary)
        // 深色模式的表面色 / 背景保持原样（M3 的 surface 由背景与表层决定，不在这里染）。
        assertEquals(baseDark.surface, tintedDark.surface)
    }

    @Test
    fun titleAndBadgeColors_haveExpectedSize() {
        val mood = TimeMood.scheme(9f, false)
        assertEquals(3, TimeMood.titleColors(mood, dark = false).size)
        assertEquals(3, TimeMood.titleColors(mood, dark = true).size)
        assertEquals(2, TimeMood.badgeColors(mood, dark = false).size)
        assertEquals(2, TimeMood.badgeColors(mood, dark = true).size)
    }

    @Test
    fun mote_positionsAndRadiusAreBounded() {
        for (i in 0 until 60) {
            val (x, y, r) = TimeMood.mote(i)
            assertTrue("x=$x", x in 0f..1f)
            assertTrue("y=$y", y in 0.06f..0.92f)
            assertTrue("r=$r", r in 1.0f..3.0f)
        }
        assertNotEquals(TimeMood.mote(0), TimeMood.mote(1))
    }

    @Test
    fun nowHour_includesMinutesAsFraction() {
        assertEquals(8.5f, TimeMood.nowHour(LocalDateTime.of(2026, 12, 30, 8, 30, 0)), 1e-4f)
        assertEquals(17.9986f, TimeMood.nowHour(LocalDateTime.of(2026, 12, 30, 17, 59, 55)), 0.01f)
        assertEquals(0f, TimeMood.nowHour(LocalDateTime.of(2026, 12, 30, 0, 0, 0)), 1e-4f)
    }

    // ------------------------------------------------------------------ HomeAmbient

    @Test
    fun homeAmbient_periodBoundaries() {
        assertEquals(HomeAmbientPeriod.NIGHT, HomeAmbient.periodOf(0f))
        assertEquals(HomeAmbientPeriod.NIGHT, HomeAmbient.periodOf(5.99f))
        assertEquals(HomeAmbientPeriod.MORNING, HomeAmbient.periodOf(6f))
        assertEquals(HomeAmbientPeriod.MORNING, HomeAmbient.periodOf(9.99f))
        assertEquals(HomeAmbientPeriod.NOON, HomeAmbient.periodOf(10f))
        assertEquals(HomeAmbientPeriod.NOON, HomeAmbient.periodOf(15.99f))
        assertEquals(HomeAmbientPeriod.DUSK, HomeAmbient.periodOf(16f))
        assertEquals(HomeAmbientPeriod.DUSK, HomeAmbient.periodOf(18.99f))
        assertEquals(HomeAmbientPeriod.NIGHT, HomeAmbient.periodOf(19f))
        assertEquals(HomeAmbientPeriod.NIGHT, HomeAmbient.periodOf(-2f))
    }

    @Test
    fun homeAmbient_schemeAtNoonAndNight() {
        val noon = HomeAmbient.scheme(13f, dark = false)
        assertEquals(HomeAmbientPeriod.NOON, noon.period)
        assertColorEquals(Color(0xFFE4F3FF), noon.bgWash)
        assertEquals(1f, noon.blobAlpha, 1e-4f)

        val nightLight = HomeAmbient.scheme(23f, dark = false)
        assertEquals(HomeAmbientPeriod.NIGHT, nightLight.period)
        assertColorEquals(Color(0xFFD3E1F4), nightLight.bgWash)
        assertEquals(0.8f, nightLight.blobAlpha, 1e-4f)

        val nightDark = HomeAmbient.scheme(23f, dark = true)
        assertColorEquals(Color(0xFF050B17), nightDark.bgWash)
        // 浅色夜晚是月白蓝（亮），深色夜晚压到黑蓝（暗）。
        assertTrue(nightLight.bgWash.red > nightDark.bgWash.red + 0.5f)
    }

    @Test
    fun homeAmbient_dawnTransitionBetweenMidnightAndMorning() {
        // 03:00 仍在夜锚点（0 与 5 完全相同）→ 与 0 点同色；07:30 正是晨色。
        assertColorEquals(HomeAmbient.scheme(0f, false).bgWash, HomeAmbient.scheme(3f, false).bgWash)
        assertColorEquals(HomeAmbient.scheme(3f, false).bgWash, HomeAmbient.scheme(5f, false).bgWash)
        assertColorEquals(Color(0xFFEBF5FF), HomeAmbient.scheme(7.5f, false).bgWash)
        assertColorEquals(Color(0xFF0A1B30), HomeAmbient.scheme(7.5f, true).bgWash)
        // 07:30 与 13:00 之间的中点：bgWash 落在两者之间。
        val mid = HomeAmbient.scheme(10.25f, false).bgWash
        val a = HomeAmbient.scheme(7.5f, false).bgWash
        val b = HomeAmbient.scheme(13f, false).bgWash
        assertTrue(mid.red in (minOf(a.red, b.red) - 0.002f)..(maxOf(a.red, b.red) + 0.002f))
    }

    @Test
    fun homeAmbient_applyToBackground_zeroIntensityKeepsBase() {
        val stops = listOf(Color(0xFFEAF4FF), Color(0xFFDFECFF), Color(0xFFD2DBFB))
        val a = Color(0x4A3D9BFF)
        val b = Color(0x40847CF5)
        val scheme = HomeAmbient.scheme(13f, dark = false)
        val (outStops, outA, outB) = HomeAmbient.applyToBackground(stops, a, b, scheme, intensity = 0f)
        assertEquals(stops, outStops)
        assertEquals(a, outA)
        assertEquals(b, outB)
    }

    @Test
    fun homeAmbient_applyToBackground_preservesStopCountAndBlobAlpha() {
        val lightStops = listOf(Color(0xFFEAF4FF), Color(0xFFDFECFF), Color(0xFFD2DBFB))
        val baseBlobA = Color(0x4A3D9BFF) // alpha ≈ 0.290
        val baseBlobB = Color(0x40847CF5) // alpha ≈ 0.251
        val noon = HomeAmbient.scheme(13f, dark = false)
        val (stops, blobA, blobB) = HomeAmbient.applyToBackground(lightStops, baseBlobA, baseBlobB, noon, intensity = 1f)
        assertEquals(3, stops.size)
        assertEquals(baseBlobA.alpha, blobA.alpha, 1e-4f)
        assertEquals(baseBlobB.alpha, blobB.alpha, 1e-4f)
        // 换色后不再是原来的蓝紫光斑，也不是底色本身。
        assertNotEquals(baseBlobA, blobA)
        assertNotEquals(baseBlobB, blobB)
        // 顶部 / 底部都仍在冷蓝家族（蓝通道最大）。
        stops.forEach { c ->
            assertTrue("stop=$c", c.blue >= c.red && c.blue >= c.green)
        }
    }

    @Test
    fun homeAmbient_applyToBackground_darkStaysDarkBlue() {
        val darkStops = listOf(Color(0xFF070F20), Color(0xFF0B1630), Color(0xFF111E3A))
        val nightDark = HomeAmbient.scheme(23f, dark = true)
        val (stops, _, _) = HomeAmbient.applyToBackground(
            darkStops, Color(0x4D3D9BFF), Color(0x407F6CF5), nightDark, intensity = 1f,
        )
        stops.forEach { c ->
            val lum = c.red * 0.2126f + c.green * 0.7152f + c.blue * 0.0722f
            assertTrue("深色背景应保持墨蓝深夜亮度，实际 lum=$lum", lum < 0.18f)
            assertTrue("深色背景应偏蓝，实际 $c", c.blue >= c.red)
        }
    }

    // ------------------------------------------------------------------ LyAurora.star

    @Test
    fun auroraStars_areBoundedAndDistinct() {
        val seen = HashSet<Pair<Int, Int>>()
        for (i in 0 until 26) {
            val (fx, fy, r) = com.lelv.timetable.ui.components.LyAurora.star(i)
            assertTrue(fx in 0f..1f)
            assertTrue(fy in 0f..0.76f)
            assertTrue(r in 0.7f..1.7f)
            seen += (fx * 1000).toInt() to (fy * 1000).toInt()
        }
        assertFalse("星屑位置不应重叠", seen.size < 24)
        assertEquals(
            com.lelv.timetable.ui.components.LyAurora.star(7),
            com.lelv.timetable.ui.components.LyAurora.star(7),
        )
    }

    private fun assertColorEquals(expected: Color, actual: Color, eps: Float = 0.002f) {
        assertTrue(
            "expected=$expected actual=$actual",
            kotlin.math.abs(expected.red - actual.red) <= eps &&
                kotlin.math.abs(expected.green - actual.green) <= eps &&
                kotlin.math.abs(expected.blue - actual.blue) <= eps &&
                kotlin.math.abs(expected.alpha - actual.alpha) <= eps,
        )
    }
}
