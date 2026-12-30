package com.lelv.timetable.core.timetable

import com.lelv.timetable.core.ocr.OcrLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 表格兜底的核心验收：不依赖 OCR 行顺序，只靠坐标还原「星期 × 节次 × 课程」。
 * 坐标取自真实课表截图的本机 OCR 输出量级。
 */
class TimetableTableParserTest {

    private fun line(text: String, left: Int, top: Int, charWidth: Int = 22): OcrLine {
        val width = text.length * charWidth
        return OcrLine(text = text, left = left, top = top, right = left + width, bottom = top + 26)
    }

    private fun sample(): List<OcrLine> = listOf(
        line("2026-2027学年第一学期课程表", 70, 50, 18),
        line("节次", 120, 208),
        line("周一", 380, 205),
        line("周二", 700, 205),
        line("周三", 1020, 205),
        line("1-2节", 120, 331),
        line("08:00-09:40", 96, 377, 12),
        line("3-4节", 120, 561),
        line("10:00-11:40", 96, 603, 12),
        line("9-105", 118, 1251),
        line("19:00-20:40", 96, 1294, 12),
        line("高等数学", 360, 298),
        line("张伟·教学楼A201", 324, 352, 13),
        line("1-16", 378, 389),
        line("大学英语", 700, 298),
        line("李娜·教学楼B305", 655, 350, 13),
        line("1-16周(单)", 715, 391, 12),
        line("计算机组成原理", 323, 530),
        line("王强,实验楼C305", 324, 582, 13),
        line("1-16", 383, 618),
        line("数据结构", 1040, 1220),
        line("陈明·实验楼C402", 1004, 1272, 13),
        line("9-16周", 1059, 1309),
        line("注: 本表仅用于课表识别功能测试。", 71, 1445, 14),
    )

    @Test
    fun `table parser rebuilds courses from coordinates`() {
        assertEquals((1..16).toList(), TimetableImageRecognizer.parseWeeksText("1-16"))
        val courses = TimetableImageRecognizer.parseTableCourses(sample())
        assertEquals(4, courses.size)
        val math = courses.first { it.name == "高等数学" }
        assertEquals(1, math.dayOfWeek)
        assertEquals(8 * 60, math.startMinute)
        assertEquals(9 * 60 + 40, math.endMinute)
        assertEquals("张伟", math.teacher)
        assertEquals("教学楼A201", math.location)
        assertEquals((1..16).toList(), math.weeks)

        val english = courses.first { it.name == "大学英语" }
        assertEquals(2, english.dayOfWeek)
        assertEquals("李娜", english.teacher)
        assertEquals("教学楼B305", english.location)
        assertEquals((1..15 step 2).toList(), english.weeks)

        val compiler = courses.first { it.name == "计算机组成原理" }
        assertEquals(1, compiler.dayOfWeek)
        assertEquals(10 * 60, compiler.startMinute)
        assertEquals(11 * 60 + 40, compiler.endMinute)
        assertEquals("王强", compiler.teacher)
        assertEquals("实验楼C305", compiler.location)

        val structure = courses.first { it.name == "数据结构" }
        assertEquals(3, structure.dayOfWeek)
        assertEquals(19 * 60, structure.startMinute)
        assertEquals("陈明", structure.teacher)
        assertEquals("实验楼C402", structure.location)
        assertEquals((9..16).toList(), structure.weeks)
    }

    @Test
    fun `headers title notes and week column never become courses`() {
        val courses = TimetableImageRecognizer.parseTableCourses(sample())
        val names = courses.map { it.name }
        assertTrue(names.none { it == "节次" || it == "周一" || it == "1-16" || it.startsWith("2026") })
        assertTrue(names.none { it.startsWith("注") })
    }
}
