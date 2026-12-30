package com.lelv.timetable.core.timetable

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class TimetableHolidayTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private val thursdayCourse = Course(
        id = "c-thu",
        name = "大学英语",
        dayOfWeek = 4,
        startMinute = 8 * 60,
        endMinute = 9 * 60 + 35,
    )

    private val mondayCourse = Course(
        id = "c-mon",
        name = "高等数学",
        dayOfWeek = 1,
        startMinute = 8 * 60,
        endMinute = 9 * 60 + 35,
    )

    private fun at(y: Int, m: Int, d: Int, h: Int = 7): Long =
        LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `regular course is hidden on statutory holiday`() {
        val data = TimetableData(courses = listOf(thursdayCourse))
        // 2026-10-01 周四，国庆假期第一天
        assertTrue(TimetableMath.occurrencesOn(data, LocalDate.of(2026, 10, 1), zone).isEmpty())
        // 假期前后正常周四照常上课
        assertEquals(1, TimetableMath.occurrencesOn(data, LocalDate.of(2026, 9, 24), zone).size)
        assertEquals(1, TimetableMath.occurrencesOn(data, LocalDate.of(2026, 10, 8), zone).size)
    }

    @Test
    fun `explicit moved class still appears on holiday`() {
        val data = TimetableData(
            courses = listOf(thursdayCourse),
            exceptions = listOf(
                CourseException(
                    courseId = thursdayCourse.id,
                    fromDate = "2026-09-30",
                    kind = CourseException.KIND_MOVE,
                    toDate = "2026-10-01",
                    newStartMinute = 14 * 60,
                    newEndMinute = 15 * 60 + 35,
                ),
            ),
        )
        val moved = TimetableMath.occurrencesOn(data, LocalDate.of(2026, 10, 1), zone)
        assertEquals("显式调课/补课不能因假期被吞掉", 1, moved.size)
        assertEquals(thursdayCourse.id, moved.single().course.id)
    }

    @Test
    fun `room change on holiday does not resurrect regular course`() {
        val data = TimetableData(
            courses = listOf(thursdayCourse),
            exceptions = listOf(
                CourseException(
                    courseId = thursdayCourse.id,
                    fromDate = "2026-10-01",
                    kind = CourseException.KIND_ROOM,
                    newLocation = "A101",
                ),
            ),
        )
        assertTrue(TimetableMath.occurrencesOn(data, LocalDate.of(2026, 10, 1), zone).isEmpty())
    }

    @Test
    fun `adjusted workday does not auto swap weekend timetable`() {
        val saturdayCourse = Course(
            id = "c-sat",
            name = "选修课",
            dayOfWeek = 6,
            startMinute = 10 * 60,
            endMinute = 11 * 60 + 35,
        )
        val data = TimetableData(courses = listOf(saturdayCourse))
        // 2026-10-10 周六是调休上班日：不擅自把周六课表改成工作日课表，也不清掉周六已有课程。
        val hits = TimetableMath.occurrencesOn(data, LocalDate.of(2026, 10, 10), zone)
        assertEquals(1, hits.size)
        // 同一周周五（10-09）不会凭空多出周六课程。
        assertTrue(TimetableMath.occurrencesOn(data, LocalDate.of(2026, 10, 9), zone).isEmpty())
    }

    @Test
    fun `unconfirmed year is never suppressed as holiday`() {
        val data = TimetableData(courses = listOf(thursdayCourse))
        // 2025-10-01 周三不在已收录年份里：不做节假日推断，只按星期匹配。
        val wednesday = Course(
            id = "c-wed",
            name = "专业课",
            dayOfWeek = 3,
            startMinute = 8 * 60,
            endMinute = 9 * 60 + 35,
        )
        val hit = TimetableMath.occurrencesOn(TimetableData(courses = listOf(wednesday)), LocalDate.of(2025, 10, 1), zone)
        assertEquals(1, hit.size)
        assertEquals(0, TimetableMath.occurrencesOn(data, LocalDate.of(2025, 10, 1), zone).size)
    }

    @Test
    fun `next course looks past a nine-day spring festival`() {
        val data = TimetableData(courses = listOf(mondayCourse))
        // 2026-02-16 周一处于春节 9 天假期中（2/15–2/23），下一个周一 2/23 仍是假期，3/2 才上课。
        val next = TimetableMath.next(data, at(2026, 2, 16), zone)
        requireNotNull(next)
        assertEquals(LocalDate.of(2026, 3, 2), next.date)
    }
}