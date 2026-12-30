package com.lelv.timetable.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * v1.0.2：无课日文案 + 顶部日期/周数等高排列的纯函数测试。
 */
class WidgetNoClassCopyTest {

    @Test
    fun headLine_matchesSpec() {
        assertEquals("今天没有课啦，接下来的时间……", WidgetNoClassCopy.HEAD)
    }

    @Test
    fun suffixes_areExactlyTheFourPhrases() {
        assertEquals(listOf("好好休息", "自由安排", "放松一下吧", "休息一下吧"), WidgetNoClassCopy.SUFFIXES)
    }

    @Test
    fun suffix_byIndex_wrapsAround() {
        assertEquals("好好休息", WidgetNoClassCopy.suffix(0))
        assertEquals("自由安排", WidgetNoClassCopy.suffix(1))
        assertEquals("放松一下吧", WidgetNoClassCopy.suffix(2))
        assertEquals("休息一下吧", WidgetNoClassCopy.suffix(3))
        assertEquals("好好休息", WidgetNoClassCopy.suffix(4))
        assertEquals("休息一下吧", WidgetNoClassCopy.suffix(7))
        assertEquals("休息一下吧", WidgetNoClassCopy.suffix(-1))
        assertEquals("放松一下吧", WidgetNoClassCopy.suffix(-2))
    }

    @Test
    fun pick_alwaysReturnsOneOfTheSuffixes() {
        val random = Random(20261230)
        val seen = HashSet<String>()
        repeat(200) {
            val picked = WidgetNoClassCopy.pick(random)
            assertTrue("意外的后缀：$picked", picked in WidgetNoClassCopy.SUFFIXES)
            seen += picked
        }
        // 200 次随机应能覆盖到全部 4 句（不是写死一句）。
        assertEquals(WidgetNoClassCopy.SUFFIXES.toSet(), seen)
    }

    @Test
    fun pick_isDeterministicForSameSeed() {
        assertEquals(WidgetNoClassCopy.pick(Random(42)), WidgetNoClassCopy.pick(Random(42)))
    }

    @Test
    fun equalHeader_bothFitAtBaseSize() {
        // 4×2 卡片（360dp 宽）：日期 + 周数在 12.6dp 下都放得下 → 两段都保持 12.6，等高。
        val size = equalHeaderTextSize(
            leftWidthAtBase = 118f,
            rightWidthAtBase = 78f,
            baseSize = 12.6f,
            minSize = 8.0f,
            availWidth = 336f,
            gap = 8f,
        )
        assertEquals(12.6f, size, 1e-4f)
    }

    @Test
    fun equalHeader_shrinksBothTogetherWhenOverflow() {
        // 可用宽度不够时两段共用同一个更小字号：need=196@12.6，room=150-8=142 → 12.6×142/196。
        val size = equalHeaderTextSize(
            leftWidthAtBase = 118f,
            rightWidthAtBase = 78f,
            baseSize = 12.6f,
            minSize = 8.0f,
            availWidth = 150f,
            gap = 8f,
        )
        assertEquals(12.6f * 142f / 196f, size, 1e-3f)
        assertTrue(size < 12.6f)
    }

    @Test
    fun equalHeader_neverBelowMinSize() {
        val size = equalHeaderTextSize(
            leftWidthAtBase = 300f,
            rightWidthAtBase = 300f,
            baseSize = 12.6f,
            minSize = 8.0f,
            availWidth = 120f,
            gap = 8f,
        )
        assertEquals(8.0f, size, 1e-4f)
    }

    @Test
    fun equalHeader_weekHeaderKeepsBaseOn360dp() {
        // 4×3 周视图顶栏：276dp 可用宽度，「第 17 周」45dp + 「12月28日–1月3日」131dp @13.6 → 放得下不缩。
        val size = equalHeaderTextSize(
            leftWidthAtBase = 45f,
            rightWidthAtBase = 131f,
            baseSize = 13.6f,
            minSize = 8.4f,
            availWidth = 276f,
            gap = 7f,
        )
        assertEquals(13.6f, size, 1e-4f)
    }

    @Test
    fun equalHeader_weekHeaderShrinksOnNarrowWidth() {
        // 250dp 窄卡片：headAvail=166，room=159，need=176 → 13.6×159/176 ≈ 12.29，两段一起缩。
        val size = equalHeaderTextSize(
            leftWidthAtBase = 45f,
            rightWidthAtBase = 131f,
            baseSize = 13.6f,
            minSize = 8.4f,
            availWidth = 166f,
            gap = 7f,
        )
        assertEquals(13.6f * 159f / 176f, size, 1e-3f)
    }

    @Test
    fun equalHeader_zeroWidthFallsBackToBase() {
        assertEquals(12.6f, equalHeaderTextSize(0f, 0f, 12.6f, 8f, 300f, 8f), 1e-4f)
    }
}
