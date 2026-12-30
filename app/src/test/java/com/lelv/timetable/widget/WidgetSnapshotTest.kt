package com.lelv.timetable.widget

import com.lelv.timetable.core.timetable.Course
import com.lelv.timetable.core.timetable.TimetableData
import com.lelv.timetable.core.timetable.TimetablePeriods
import com.lelv.timetable.core.timetable.TimetableSemester
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 自适应课表卡片的数据快照 + 形态判定 + 刷新时刻计算。
 * 全部纯 JVM：给定固定时间即可断言「今天上什么 / 下一节是谁 / 某尺寸画成哪种形态」。
 */
class WidgetSnapshotTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    // 2026-12-30 周三，属于 2026-09-07 开学学期的第 17 周。
    private val today = LocalDate.of(2026, 12, 30)

    private val semester = TimetableSemester(id = "s1", name = "2026 秋季学期", startDate = "2026-09-07")

    // 时间全部按默认的广财佛山校区作息：1-2 节 08:30–10:00、3-4 节 10:20–11:50、5-6 节 14:00–15:30。
    private val math = Course(
        id = "c-math",
        name = "高等数学（上）",
        teacher = "李可",
        location = "励学楼302",
        dayOfWeek = 3,
        startMinute = 8 * 60 + 30,
        endMinute = 10 * 60,
        colorIndex = 0,
        semesterId = "s1",
    )
    private val english = Course(
        id = "c-eng",
        name = "大学英语",
        teacher = "李梅",
        location = "厚德楼 302",
        dayOfWeek = 3,
        startMinute = 14 * 60,
        endMinute = 15 * 60 + 30,
        colorIndex = 1,
        semesterId = "s1",
    )
    private val dataStruct = Course(
        id = "c-ds",
        name = "数据结构",
        teacher = "张伟",
        location = "实验楼 A101",
        dayOfWeek = 4,
        startMinute = 10 * 60 + 20,
        endMinute = 11 * 60 + 50,
        colorIndex = 2,
        semesterId = "s1",
    )

    private val data = TimetableData(
        courses = listOf(math, english, dataStruct),
        semesters = listOf(semester),
        activeSemesterId = "s1",
    )

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `snapshot during a class exposes current next and today courses`() {
        val now = at(2026, 12, 30, 8, 30)
        val snap = WidgetSnapshotBuilder.build(data, now, zone)

        assertEquals(today, snap.today)
        assertEquals(2, snap.todayIndex)
        assertEquals(17, snap.weekNumber)
        assertEquals(LocalDate.of(2026, 12, 28), snap.monday)
        assertEquals(7, snap.days.size)
        assertEquals(listOf("高等数学（上）", "大学英语"), snap.todayCourses.map { it.name })
        assertEquals("高等数学（上）", snap.current?.name)
        assertEquals("大学英语", snap.next?.name)
        assertEquals(0, snap.nextDayDiff)
        assertEquals("数据结构", snap.tomorrowFirst?.name)
        assertTrue(snap.hasAnyCourse)
        assertTrue(snap.inSemesterWeek)
        assertEquals("2026 秋季学期", snap.semesterName)

        // 08:30–10:00 → 第 1-2 节（0-based 行 0..1）
        val current = snap.current!!
        assertEquals(0, current.startRow)
        assertEquals(1, current.endRow)
        assertEquals(2, current.periodCount)

        // 周三列（第 3 列）网格里同样有两门课，按开始时间排序
        assertEquals(listOf("高等数学（上）", "大学英语"), snap.days[2].courses.map { it.name })
        // 周四列有一门课
        assertEquals(listOf("数据结构"), snap.days[3].courses.map { it.name })
        assertTrue(snap.days[0].courses.isEmpty())
    }

    @Test
    fun `snapshot after school day points next to tomorrow first class`() {
        val now = at(2026, 12, 30, 16, 30)
        val snap = WidgetSnapshotBuilder.build(data, now, zone)

        assertNull(snap.current)
        assertEquals("数据结构", snap.next?.name)
        assertEquals(1, snap.nextDayDiff)
        assertEquals("明天", snap.nextDayLabel)
        assertEquals("数据结构", snap.tomorrowFirst?.name)
        assertEquals(2, snap.todayCourses.size)
    }

    @Test
    fun `snapshot before class morning exposes next today`() {
        val now = at(2026, 12, 30, 7, 10)
        val snap = WidgetSnapshotBuilder.build(data, now, zone)

        assertNull(snap.current)
        assertEquals("高等数学（上）", snap.next?.name)
        assertEquals(0, snap.nextDayDiff)
        assertEquals("今天", snap.nextDayLabel)
    }

    @Test
    fun `empty timetable has no courses but still a valid week`() {
        val snap = WidgetSnapshotBuilder.build(TimetableData(), at(2026, 12, 30, 9, 0), zone)
        assertFalse(snap.hasAnyCourse)
        assertTrue(snap.todayCourses.isEmpty())
        assertNull(snap.current)
        assertNull(snap.next)
        assertEquals(7, snap.days.size)
        assertEquals(12, snap.periods.size)
    }

    // ------------------------------------------------------------------ 形态判定

    private val allCourses: List<WidgetCourse> =
        WidgetSnapshotBuilder.build(data, at(2026, 12, 30, 8, 30), zone).days.flatMap { it.courses }

    private fun plan(w: Float, h: Float, courses: List<WidgetCourse> = allCourses) =
        TimetableWidgetRenderer.plan(w, h, TimetablePeriods.Default.size, courses)

    @Test
    fun `small sizes fall back to hero`() {
        assertEquals(TimetableWidgetRenderer.Mode.HERO, plan(320f, 76f).mode)
        assertEquals(TimetableWidgetRenderer.Mode.HERO, plan(80f, 80f).mode)
        assertEquals(TimetableWidgetRenderer.Mode.HERO, plan(320f, 120f).mode)
        assertEquals(TimetableWidgetRenderer.Mode.HERO, plan(110f, 200f).mode)
    }

    @Test
    fun `medium sizes show today agenda`() {
        assertEquals(TimetableWidgetRenderer.Mode.AGENDA, plan(320f, 158f).mode)
        assertEquals(TimetableWidgetRenderer.Mode.AGENDA, plan(150f, 150f).mode)
        assertEquals(TimetableWidgetRenderer.Mode.AGENDA, plan(320f, 190f).mode)
    }

    @Test
    fun `week grid appears when there is room and trims rows for short widgets`() {
        val square = plan(320f, 250f)
        assertEquals(TimetableWidgetRenderer.Mode.WEEK, square.mode)
        // 12 节全放会太挤：收窄到已用节次范围（0..3 共 4 节）并至少保留 8 行窗口
        assertTrue(square.firstRow == 0)
        assertTrue(square.lastRow >= 3)
        assertTrue(square.lastRow - square.firstRow + 1 == 8)
        assertTrue(square.rowHeightDp >= 13.5f)

        val tall = plan(320f, 500f)
        assertEquals(TimetableWidgetRenderer.Mode.WEEK, tall.mode)
        assertEquals(0, tall.firstRow)
        assertEquals(11, tall.lastRow)
        assertTrue(tall.rowHeightDp >= 30f)

        val big = plan(420f, 388f)
        assertEquals(TimetableWidgetRenderer.Mode.WEEK, big.mode)
        assertEquals(0, big.firstRow)
        assertEquals(11, big.lastRow)
    }

    @Test
    fun `week grid window slides to evening courses`() {
        // 只有晚上 11-12 节的课（周四晚，避开 2027-01-01 元旦假期）：窗口应下移到末尾几行，而不是永远从第 1 节开始
        val evening = Course(
            id = "c-night",
            name = "晚间选修",
            dayOfWeek = 4,
            startMinute = 20 * 60 + 20,
            endMinute = 21 * 60 + 50,
        )
        val nightData = TimetableData(courses = listOf(evening))
        val snap = WidgetSnapshotBuilder.build(nightData, at(2026, 12, 30, 9, 0), zone)
        val courses = snap.days.flatMap { it.courses }
        assertTrue(courses.isNotEmpty())
        val p = TimetableWidgetRenderer.plan(320f, 250f, TimetablePeriods.Default.size, courses)
        assertEquals(TimetableWidgetRenderer.Mode.WEEK, p.mode)
        assertTrue("窗口应覆盖课程所在行", p.firstRow <= courses.first().startRow && p.lastRow >= courses.first().endRow)
        assertTrue("窗口应下移到晚间", p.firstRow >= 4)
        assertEquals(11, p.lastRow)
    }

    @Test
    fun `narrow tall widget uses agenda instead of squeezed week columns`() {
        // 250dp 宽放 7 列每列只剩 ~26dp，读不了：退回今日清单；≥276dp 才恢复整周网格。
        assertEquals(TimetableWidgetRenderer.Mode.AGENDA, plan(250f, 330f).mode)
        assertEquals(TimetableWidgetRenderer.Mode.AGENDA, plan(270f, 300f).mode)
        assertEquals(TimetableWidgetRenderer.Mode.WEEK, plan(280f, 330f).mode)
    }

    @Test
    fun `week grid degrades to agenda when even trimmed rows cannot fit`() {
        // 高度只够 4×3 的「刚好够」下限附近：如果行高连 13.5dp 都到不了就退回今日清单
        val p = plan(320f, 196f)
        assertTrue(p.mode == TimetableWidgetRenderer.Mode.WEEK || p.mode == TimetableWidgetRenderer.Mode.AGENDA)
        if (p.mode == TimetableWidgetRenderer.Mode.WEEK) {
            assertTrue(p.rowHeightDp >= 13.5f)
        }
    }

    // ------------------------------------------------------------------ 刷新时刻

    @Test
    fun `next tick is nearest class boundary or midnight`() {
        // 08:30 正在上高数（08:30–10:00）→ 下一个边界是 10:00 下课
        val duringClass = TimetableWidgetUpdater.nextTickAt(data, at(2026, 12, 30, 8, 30), zone)
        assertEquals(at(2026, 12, 30, 10, 0) + 1_500L, duringClass)

        // 13:00 → 下一个边界是 14:00 英语开始
        val beforeEnglish = TimetableWidgetUpdater.nextTickAt(data, at(2026, 12, 30, 13, 0), zone)
        assertEquals(at(2026, 12, 30, 14, 0) + 1_500L, beforeEnglish)

        // 16:30 今天已结束 → 下一个边界是零点
        val afterSchool = TimetableWidgetUpdater.nextTickAt(data, at(2026, 12, 30, 16, 30), zone)
        assertEquals(at(2026, 12, 31, 0, 0) + 1_500L, afterSchool)

        // 23:59:59.999 → 零点（+1.5s 安全余量）
        val lateNight = at(2026, 12, 30, 23, 59) + 59_999L
        assertEquals(at(2026, 12, 31, 0, 0) + 1_500L, TimetableWidgetUpdater.nextTickAt(data, lateNight, zone))
    }

    @Test
    fun `next tick with no courses falls back to midnight`() {
        val tick = TimetableWidgetUpdater.nextTickAt(TimetableData(), at(2026, 12, 30, 8, 0), zone)
        assertEquals(at(2026, 12, 31, 0, 0) + 1_500L, tick)
    }

    @Test
    fun `widget course rows map periods and day index`() {
        val snap = WidgetSnapshotBuilder.build(data, at(2026, 12, 30, 8, 30), zone)
        val ds = snap.days[3].courses.single()
        assertNotNull(ds)
        assertEquals(3, ds.dayIndex)
        // 10:20–11:50 → 第 3 节 10:20 起、第 4 节 11:50 止 → 行 2..3
        assertEquals(2, ds.startRow)
        assertEquals(3, ds.endRow)
        assertEquals(LocalDate.of(2026, 12, 31), ds.date)
    }

    @Test
    fun `picks the current-orientation size from launcher multi-orientation candidates`() {
        // Pixel 桌面在 Android 16 上对 4×2 卡片给出的真实数据（顺序：竖、竖、横、横）。
        val pixel = listOf(360.38f to 224.0f, 360.38f to 224.0f, 624.76f to 135.62f, 624.76f to 135.62f)
        assertEquals(360.38f to 224.0f, TimetableWidgetUpdater.pickWidgetSizeDp(pixel, portrait = true))
        assertEquals(624.76f to 135.62f, TimetableWidgetUpdater.pickWidgetSizeDp(pixel, portrait = false))
        // 即使厂商把顺序打乱，也按「竖屏取窄、横屏取宽」挑，不依赖列表顺序。
        val shuffled = listOf(624.76f to 135.62f, 360.38f to 224.0f, 624.76f to 135.62f, 360.38f to 224.0f)
        assertEquals(360.38f to 224.0f, TimetableWidgetUpdater.pickWidgetSizeDp(shuffled, portrait = true))
        assertEquals(624.76f to 135.62f, TimetableWidgetUpdater.pickWidgetSizeDp(shuffled, portrait = false))
        // 脏数据（0 尺寸）会被忽略；全空时返回 null 走旧口径回退。
        assertEquals(300f to 150f, TimetableWidgetUpdater.pickWidgetSizeDp(listOf(0f to 0f, 300f to 150f), true))
        assertNull(TimetableWidgetUpdater.pickWidgetSizeDp(listOf(0f to 0f), true))
        assertNull(TimetableWidgetUpdater.pickWidgetSizeDp(emptyList(), false))
    }

    @Test
    fun `launcher reported 4x2 size shows today agenda for a full day timetable`() {
        // 桌面报 360×224：对「早八到晚十」的满课表，把 12 节收窄到已用的 1..11 节，行高也只有
        // 13.36dp（< 13.5dp 可读下限）→ 应显示今日课程清单，而不是被压扁的整周网格或「下一节」横条。
        val evening = Course(
            id = "c-night",
            name = "Python程序设计实验",
            location = "同心楼402-计算机专业实验室",
            dayOfWeek = 3,
            // 广财佛山校区 9-11 节：18:30–21:05。
            startMinute = 18 * 60 + 30,
            endMinute = 21 * 60 + 5,
        )
        val courses = WidgetSnapshotBuilder.build(
            data.copy(courses = data.courses + evening),
            at(2026, 12, 30, 12, 0),
            zone,
        ).days.flatMap { it.courses }
        assertEquals(TimetableWidgetRenderer.Mode.AGENDA, plan(360f, 224f, courses).mode)
        // 同一份数据在更宽松的 4×3（360×347）下就应该能画整周网格。
        assertEquals(TimetableWidgetRenderer.Mode.WEEK, plan(360f, 347f, courses).mode)
    }
}