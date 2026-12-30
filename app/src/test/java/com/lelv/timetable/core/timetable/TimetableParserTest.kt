package com.lelv.timetable.core.timetable

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 乐律课表 · 文本课表解析测试（从乐律管家 TimetableParserTest 移植；
 * 去掉了依赖云端 AI 输出解析的用例——独立课表版不再接入任何 AI）。
 */
class TimetableParserTest {

    @Test
    fun `parse clock format`() {
        val courses = TimetableParser.parse("周一 08:00-09:40 高等数学 A101")
        assertEquals(1, courses.size)
        assertEquals(1, courses[0].dayOfWeek)
        assertEquals(8 * 60, courses[0].startMinute)
        assertEquals(9 * 60 + 40, courses[0].endMinute)
        assertTrue(courses[0].name.contains("高等数学"))
        assertEquals("A101", courses[0].location)
    }

    @Test
    fun `parse period format`() {
        val courses = TimetableParser.parse("周三 3-4节 大学物理 B203")
        assertEquals(1, courses.size)
        assertEquals(3, courses[0].dayOfWeek)
        // 广财佛山校区默认作息：3-4 节 10:20–11:50。
        assertEquals(10 * 60 + 20, courses[0].startMinute)
        assertEquals(11 * 60 + 50, courses[0].endMinute)
    }

    @Test
    fun `header line then time line`() {
        val courses = TimetableParser.parse("高等数学\n周二 14:00-15:40 A201")
        assertEquals(1, courses.size)
        assertEquals("高等数学", courses[0].name)
        assertEquals(2, courses[0].dayOfWeek)
    }

    @Test
    fun `blank and garbage returns empty`() {
        assertTrue(TimetableParser.parse("").isEmpty())
        assertTrue(TimetableParser.parse("hello world").isEmpty())
    }

    @Test
    fun `dedupe same course`() {
        val courses = TimetableParser.parse(
            "周一 08:00-09:40 高数 A101\n周一 08:00-09:40 高数 A101",
        )
        assertEquals(1, courses.size)
    }

    @Test
    fun `next occurrence picks future`() {
        val data = TimetableData(courses = listOf(Course(name = "高数", dayOfWeek = 1, startMinute = 480, endMinute = 580)))
        val monday8 = java.time.LocalDate.of(2026, 11, 30).atTime(7, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val next = TimetableMath.next(data, monday8)
        assertEquals("高数", next?.course?.name)
    }

    @Test
    fun `numeric weekday prefix is not part of course name`() {
        val courses = TimetableParser.parse("5 10:00-11:40 Math A101")
        assertEquals(1, courses.size)
        assertEquals(5, courses[0].dayOfWeek)
        assertEquals("Math", courses[0].name)
        assertEquals("A101", courses[0].location)
    }

    @Test
    fun `trailing room is stripped from course name`() {
        val courses = TimetableParser.parse("周五 18:00-19:40 物理实验 B202")
        assertEquals(1, courses.size)
        assertEquals("物理实验", courses[0].name)
        assertEquals("B202", courses[0].location)
    }

    @Test
    fun `timetable parser exposes day and range helpers`() {
        assertEquals(1, TimetableParser.dayOfWeek("星期一"))
        assertEquals(7, TimetableParser.dayOfWeek("周日"))
        assertEquals(1, TimetableParser.dayOfWeek("1 高等数学"))
        assertEquals(1, TimetableParser.dayOfWeek("1"))
        // 节次/时间里的数字不能被当成星期一，这是表格 OCR 最容易踩的坑。
        assertNull(TimetableParser.dayOfWeek("1-2节"))
        assertNull(TimetableParser.dayOfWeek("08:00-09:40"))
        assertEquals(8 * 60 to 9 * 60 + 40, TimetableParser.parseTimeRange("08:00-09:40"))
        // v1.0.1 起默认作息为广财佛山校区：3-4 节 10:20–11:50。
        assertEquals(10 * 60 + 20 to 11 * 60 + 50, TimetableParser.parseTimeRange("3-4节"))
        // 显式传入旧版通用作息时，同一段文字仍按旧作息换算。
        assertEquals(
            9 * 60 + 55 to 11 * 60 + 30,
            TimetableParser.parseTimeRange("3-4节", TimetablePeriods.LegacyDefault),
        )
    }

    @Test
    fun `ocr line without spaces is split into name location teacher weeks`() {
        val courses = TimetableParser.parse("周一 08:00-09:35 高等数学(上)励学楼302张老师1-16周")
        assertEquals(1, courses.size)
        val course = courses[0]
        assertEquals("高等数学(上)", course.name)
        assertEquals("励学楼302", course.location)
        assertEquals("张", course.teacher)
        assertEquals((1..16).toList(), course.weeks)
        assertEquals(8 * 60, course.startMinute)
        assertEquals(9 * 60 + 35, course.endMinute)
    }

    @Test
    fun `ocr glued long course name keeps every character`() {
        val courses = TimetableParser.parse("周二 14:00-15:35 毛泽东思想和中国特色社会主义理论体系概论笃行楼101 1-16周")
        assertEquals(1, courses.size)
        val course = courses[0]
        assertEquals("毛泽东思想和中国特色社会主义理论体系概论", course.name)
        assertEquals(20, course.name.length)
        assertEquals("笃行楼101", course.location)
        assertEquals((1..16).toList(), course.weeks)
    }

    @Test
    fun `ocr line with leading pipe and orphan teacher word is cleaned`() {
        val courses = TimetableParser.parse("周三 19:00-21:40 | Python程序设计实验同心楼402-计算机专业实验室 老师1-16周")
        assertEquals(1, courses.size)
        val course = courses[0]
        assertEquals("Python程序设计实验", course.name)
        assertEquals("同心楼402-计算机专业实验室", course.location)
        assertEquals("", course.teacher)
        assertEquals((1..16).toList(), course.weeks)
    }

    @Test
    fun `ocr glued english prefix course keeps letters and location`() {
        val courses = TimetableParser.parse("周二 08:00-09:35 Web前端开发技术同心楼406王老师1-16周")
        assertEquals(1, courses.size)
        assertEquals("Web前端开发技术", courses[0].name)
        assertEquals("同心楼406", courses[0].location)
        assertEquals("王", courses[0].teacher)
        assertEquals((1..16).toList(), courses[0].weeks)
    }

    @Test
    fun `ocr spaced name room teacher and weeks stay clean`() {
        val courses = TimetableParser.parse("周一 14:00-15:35 大学英语 厚德楼302 李老师 1-16周")
        assertEquals(1, courses.size)
        assertEquals("大学英语", courses[0].name)
        assertEquals("厚德楼302", courses[0].location)
        assertEquals("李", courses[0].teacher)
        assertEquals((1..16).toList(), courses[0].weeks)
    }

    @Test
    fun `ocr misread teacher suffix is still recognised`() {
        val courses = TimetableParser.parse("周四 10:00-11:35 操作系统原理与实践励学楼302刘者师1-16周")
        assertEquals(1, courses.size)
        assertEquals("操作系统原理与实践", courses[0].name)
        assertEquals("励学楼302", courses[0].location)
        assertEquals("刘", courses[0].teacher)
        assertEquals((1..16).toList(), courses[0].weeks)
    }

    @Test
    fun `glued room number without building name is still split`() {
        val courses = TimetableParser.parse("周一 08:00-09:40 高数A101")
        assertEquals(1, courses.size)
        assertEquals("高数", courses[0].name)
        assertEquals("A101", courses[0].location)
    }

    @Test
    fun `table headers and time column do not become courses`() {
        val text = """
            节次 周一 周二 周三 周四 周五
            1-2节 08:00-09:40
            3-4节 10:00-11:40
            周一 08:00-09:40 高等数学 张伟 教学楼A201
        """.trimIndent()
        val courses = TimetableParser.parse(text)
        assertEquals(1, courses.size)
        assertEquals("高等数学", courses[0].name)
        assertTrue(courses.none { it.name == "节次" })
    }
}