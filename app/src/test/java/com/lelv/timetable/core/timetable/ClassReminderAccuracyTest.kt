package com.lelv.timetable.core.timetable

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class ClassReminderAccuracyTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val day = LocalDate.of(2026, 12, 15) // 周二

    private fun at(hour: Int, minute: Int, second: Int = 0, nano: Int = 0): Long =
        day.atTime(LocalTime.of(hour, minute, second, nano)).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `minutes before rounds up and returns zero once class started`() {
        val start = at(10, 0)
        assertEquals(10, ClassReminderCopy.minutesBefore(start, start - 10 * 60_000L))
        assertEquals(11, ClassReminderCopy.minutesBefore(start, start - 10 * 60_000L - 1))
        assertEquals(10, ClassReminderCopy.minutesBefore(start, start - 10 * 60_000L + 1))
        assertEquals(1, ClassReminderCopy.minutesBefore(start, start - 1))
        assertEquals(0, ClassReminderCopy.minutesBefore(start, start))
        assertEquals(0, ClassReminderCopy.minutesBefore(start, start + 10 * 60_000L + 30_000L))
        // 原 bug：上课十分钟后仍按固定 leadMinutes 生成“10 分钟后上课”
        assertEquals(0, ClassReminderCopy.minutesBefore(start, start + 10 * 60_000L))
    }

    @Test
    fun `soon copy uses actual remaining minutes instead of configured lead`() {
        val start = at(10, 0)
        val now = start - 3 * 60_000L - 20_000L // 还剩 3 分 20 秒
        val remaining = ClassReminderCopy.minutesBefore(start, now)
        assertEquals(4, remaining)
        assertEquals("4 分钟后上课：高等数学", ClassReminderCopy.soonTitle("高等数学", remaining))
        assertEquals(
            "4 分钟后上课 · 10:00 · 博学楼 A101 · 建议带伞",
            ClassReminderCopy.soonBody(remaining, "10:00", "博学楼 A101", "建议带伞"),
        )
    }

    @Test
    fun `next skips ongoing class and points to following course`() {
        val first = Course(
            id = "c-1",
            name = "高等数学",
            dayOfWeek = 2,
            startMinute = 10 * 60,
            endMinute = 11 * 60 + 35,
            location = "A101",
        )
        val second = Course(
            id = "c-2",
            name = "大学英语",
            dayOfWeek = 2,
            startMinute = 14 * 60,
            endMinute = 15 * 60 + 35,
            location = "B202",
        )
        val data = TimetableData(courses = listOf(first, second))

        // 10:10 正在上第一节课
        val during = at(10, 10)
        assertEquals("c-1", TimetableMath.current(data, during, zone)?.course?.id)
        assertEquals("c-2", TimetableMath.next(data, during, zone)?.course?.id)

        // 第一节课结束后，next 也不会回退到已结束的第一节
        val afterFirst = at(12, 0)
        assertNull(TimetableMath.current(data, afterFirst, zone))
        assertEquals("c-2", TimetableMath.next(data, afterFirst, zone)?.course?.id)

        // 第二节课正在进行时，next 不能返回正在上的第二节，而是跨到下一周的第一节；
        // 这样课堂中不会把当前课程当成“即将上课”并生成“X 分钟后上课”。
        val duringSecond = at(14, 10)
        assertEquals("c-2", TimetableMath.current(data, duringSecond, zone)?.course?.id)
        val nextAfterSecond = TimetableMath.next(data, duringSecond, zone)
        assertNotNull(nextAfterSecond)
        assertEquals("c-1", nextAfterSecond?.course?.id)
        assertEquals(day.plusDays(7), nextAfterSecond?.date)
        assertEquals(true, (nextAfterSecond?.startAtMillis ?: 0L) > duringSecond)
    }

    @Test
    fun `class already started at trigger time never formats a positive soon title`() {
        val start = at(10, 0)
        val delayed = start + 10 * 60_000L
        val remaining = ClassReminderCopy.minutesBefore(start, delayed)
        assertEquals(0, remaining)
        // 调用方在 remaining == 0 时直接丢弃并取消旧通知，不会走到文案生成
        assertEquals(true, remaining <= 0)
    }
}
