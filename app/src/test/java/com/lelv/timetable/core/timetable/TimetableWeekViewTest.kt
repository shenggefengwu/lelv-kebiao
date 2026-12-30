package com.lelv.timetable.core.timetable

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TimetableWeekViewTest {

    @Test
    fun `space separated example parses all fields`() {
        val courses = TimetableParser.parse(
            "高等数学2 单周 周一 第三四节 同心楼402 李可老师",
        )
        assertEquals(1, courses.size)
        val course = courses.single()
        assertEquals("高等数学2", course.name)
        assertEquals(1, course.dayOfWeek)
        // 默认作息 = 广财佛山校区：第三四节 10:20–11:50。
        assertEquals(10 * 60 + 20, course.startMinute)
        assertEquals(11 * 60 + 50, course.endMinute)
        assertEquals("同心楼402", course.location)
        assertEquals("李可", course.teacher)
        assertEquals((1..29 step 2).toList(), course.weeks)
        assertEquals("单周", TimetableWeeks.label(course.weeks))
    }

    @Test
    fun `pasted week explanation with monday attached still parses`() {
        val courses = TimetableParser.parse(
            "高等数学2 单周（单双周或指定第1，2，3，4....周）周一 第三四节 同心楼402 李可老师",
        )
        val course = courses.single()
        assertEquals("高等数学2", course.name)
        assertEquals(1, course.dayOfWeek)
        assertEquals(10 * 60 + 20, course.startMinute)
        assertEquals(11 * 60 + 50, course.endMinute)
        assertEquals("同心楼402", course.location)
        assertEquals("李可", course.teacher)
        assertEquals((1..29 step 2).toList(), course.weeks)
    }

    @Test
    fun `space separated double week and period labels`() {
        val courses = TimetableParser.parse(
            "大学物理 双周 周三 第五六节 实验楼302 李四老师",
        )
        assertEquals(1, courses.size)
        val course = courses.single()
        assertEquals("大学物理", course.name)
        assertEquals(3, course.dayOfWeek)
        // 广财佛山校区：第五六节 14:00–15:30（两小节之间不设课间）。
        assertEquals(14 * 60, course.startMinute)
        assertEquals(15 * 60 + 30, course.endMinute)
        assertEquals("实验楼302", course.location)
        assertEquals("李四", course.teacher)
        assertEquals((2..30 step 2).toList(), course.weeks)
    }

    @Test
    fun `specified weeks parse without range markers`() {
        val courses = TimetableParser.parse(
            "线性代数 第1，2，3，4周 周二 1-2节 A101 王五",
        )
        assertEquals(1, courses.size)
        val course = courses.single()
        assertEquals("线性代数", course.name)
        assertEquals(listOf(1, 2, 3, 4), course.weeks)
        assertEquals("A101", course.location)
        assertEquals("王五", course.teacher)
        assertEquals("1-4周", TimetableWeeks.label(course.weeks))
    }

    @Test
    fun `space separated numeric day also parses`() {
        val courses = TimetableParser.parse("Math 1 08:00-09:40 A101")
        assertEquals(1, courses.size)
        val course = courses.single()
        assertEquals("Math", course.name)
        assertEquals(1, course.dayOfWeek)
        assertEquals(8 * 60, course.startMinute)
        assertEquals(9 * 60 + 40, course.endMinute)
        assertEquals("A101", course.location)
    }

    @Test
    fun `week parser supports odd even and ranges`() {
        assertEquals((1..30 step 2).toList(), TimetableWeeks.parse("单周"))
        assertEquals((2..30 step 2).toList(), TimetableWeeks.parse("双周"))
        assertEquals((1..16).toList(), TimetableWeeks.parse("1-16周"))
        assertEquals((1..16 step 2).toList(), TimetableWeeks.parse("1-16周(单)"))
        assertEquals((1..30 step 2).toList(), TimetableWeeks.parse("单周（单双周或指定第1，2，3，4....周）"))
        assertEquals((2..30 step 2).toList(), TimetableWeeks.parse("双周（单双周或指定第1，2，3，4....周）"))
        assertEquals(listOf(1, 3, 7), TimetableWeeks.parse("1,3,7周"))
        assertTrue(TimetableWeeks.parse("每周").isEmpty())
        assertEquals("1-4、6-8周", TimetableWeeks.label(listOf(1, 2, 3, 4, 6, 7, 8)))
    }

    @Test
    fun `custom period times drive parser and label`() {
        val periods = TimetablePeriods.Default.map {
            when (it.index) {
                3 -> it.copy(startMinute = 10 * 60, endMinute = 10 * 60 + 45)
                4 -> it.copy(startMinute = 10 * 60 + 50, endMinute = 11 * 60 + 35)
                else -> it
            }
        }
        val courses = TimetableParser.parse("高数 周一 第三四节 A101", periods)
        assertEquals(10 * 60, courses.single().startMinute)
        assertEquals(11 * 60 + 35, courses.single().endMinute)
        assertEquals("3-4节", TimetableParser.periodLabel(10 * 60, 11 * 60 + 35, periods))
    }

    @Test
    fun `active semester scopes courses and week starts`() {
        val semesterA = TimetableSemester(
            id = "a",
            name = "秋季",
            startDate = "2026-09-07",
        )
        val semesterB = TimetableSemester(
            id = "b",
            name = "春季",
            startDate = "2027-02-22",
        )
        val courseA = Course(
            name = "高数",
            dayOfWeek = 1,
            startMinute = 8 * 60,
            endMinute = 9 * 60 + 40,
            semesterId = "a",
        )
        val courseB = Course(
            name = "大物",
            dayOfWeek = 1,
            startMinute = 10 * 60,
            endMinute = 11 * 60 + 40,
            semesterId = "b",
        )
        val data = TimetableData(
            courses = listOf(courseA, courseB),
            semesters = listOf(semesterA, semesterB),
            activeSemesterId = "a",
        )
        assertEquals(listOf("高数"), data.activeCourses().map { it.name })
        assertEquals(LocalDate.of(2026, 9, 7), TimetableMath.semesterStart(data))
        assertEquals(1, TimetableMath.weekOf(data, LocalDate.of(2026, 9, 7)))
        assertEquals(2, TimetableMath.weekOf(data, LocalDate.of(2026, 9, 14)))
        assertEquals(1, TimetableMath.occurrencesOn(data, LocalDate.of(2026, 9, 7)).size)
        assertNotNull(TimetableMath.occurrencesOn(data, LocalDate.of(2026, 9, 7)).firstOrNull())
    }

    @Test
    fun `legacy blank semester course belongs to active semester`() {
        val semester = TimetableSemester(id = "a", name = "本学期", startDate = "2026-09-07")
        val legacy = Course(name = "旧课", dayOfWeek = 2, startMinute = 8 * 60, endMinute = 9 * 60 + 40)
        val data = TimetableData(
            courses = listOf(legacy),
            semesters = listOf(semester),
            activeSemesterId = "a",
        )
        assertEquals(listOf("旧课"), data.activeCourses().map { it.name })
        assertEquals("a", data.scopedToActive().courses.single().semesterId)
    }

    @Test
    fun `future semester anchors week one on its own monday`() {
        val semester = TimetableSemester(id = "spring", name = "2027 春季学期", startDate = "2027-02-01")
        val data = TimetableData(
            semesters = listOf(semester),
            activeSemesterId = "spring",
        )
        val today = LocalDate.of(2026, 12, 4)
        assertEquals(1, TimetableMath.clampedWeekOf(data, today))
        assertEquals(LocalDate.of(2027, 2, 1), TimetableMath.weekMonday(data, today, 0))
        assertEquals(LocalDate.of(2027, 2, 8), TimetableMath.weekMonday(data, today, 1))
        assertTrue(!TimetableMath.isCurrentWeek(data, today, 0))
    }

    @Test
    fun `finished semester stops at the twentieth week`() {
        val semester = TimetableSemester(id = "old", name = "旧学期", startDate = "2025-09-01")
        val data = TimetableData(
            semesters = listOf(semester),
            activeSemesterId = "old",
        )
        val today = LocalDate.of(2026, 12, 4)
        assertEquals(20, TimetableMath.clampedWeekOf(data, today))
        assertEquals(LocalDate.of(2026, 1, 12), TimetableMath.weekMonday(data, today, 0))
        assertTrue(!TimetableMath.isCurrentWeek(data, today, 0))
    }
}
