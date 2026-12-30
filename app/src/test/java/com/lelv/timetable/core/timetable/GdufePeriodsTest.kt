package com.lelv.timetable.core.timetable

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 乐律课表 v1.0.1：默认作息改为广东财经大学（佛山校区）作息 + 老数据一次性迁移。
 *
 * 官方口径（三处一致，2022 起执行）：
 * - 2022 新生问答 Q10：1、2 节 8:30–10:00；3、4 节 10:20–11:50；5、6 节 14:00–15:30；
 *   7、8 节 15:50–17:20；9、10 节 18:30–20:00；11、12 节 20:20–21:50。
 * - 学校官方《上课时间表》（佛山校区）：两小节连上不设课间（第 1 节 08:30–09:15、第 2 节 09:15–10:00 …），
 *   两个大节之间休息 20 分钟。
 */
class GdufePeriodsTest {

    @Test
    fun `default periods follow gdufe foshan schedule`() {
        assertEquals(TimetablePeriods.GdufeFoshan, TimetablePeriods.Default)
        assertEquals(12, TimetablePeriods.Default.size)
        assertEquals(
            listOf(
                8 * 60 + 30 to 9 * 60 + 15, 9 * 60 + 15 to 10 * 60, // 1、2 节 08:30–10:00
                10 * 60 + 20 to 11 * 60 + 5, 11 * 60 + 5 to 11 * 60 + 50, // 3、4 节 10:20–11:50
                14 * 60 to 14 * 60 + 45, 14 * 60 + 45 to 15 * 60 + 30, // 5、6 节 14:00–15:30
                15 * 60 + 50 to 16 * 60 + 35, 16 * 60 + 35 to 17 * 60 + 20, // 7、8 节 15:50–17:20
                18 * 60 + 30 to 19 * 60 + 15, 19 * 60 + 15 to 20 * 60, // 9、10 节 18:30–20:00
                20 * 60 + 20 to 21 * 60 + 5, 21 * 60 + 5 to 21 * 60 + 50, // 11、12 节 20:20–21:50
            ),
            TimetablePeriods.Default.map { it.startMinute to it.endMinute },
        )
        // 每节 45 分钟；同一大节的两小节首尾相接（不设课间），大节之间休息 20 分钟。
        TimetablePeriods.Default.forEachIndexed { i, period ->
            assertEquals(i + 1, period.index)
            assertEquals(45, period.endMinute - period.startMinute)
        }
        listOf(1 to 2, 3 to 4, 5 to 6, 7 to 8, 9 to 10, 11 to 12).forEach { (a, b) ->
            assertEquals(
                "第 $a 节结束应紧接第 $b 节开始",
                TimetablePeriods.Default[a - 1].endMinute,
                TimetablePeriods.Default[b - 1].startMinute,
            )
        }
        // 大节之间的间隔：上午 2→3、下午 6→7、晚上 10→11 各 20 分钟；午休 4→5 为 2 小时 10 分；晚饭 8→9 为 1 小时 10 分。
        listOf(
            Triple(2, 3, 20),
            Triple(4, 5, 130),
            Triple(6, 7, 20),
            Triple(8, 9, 70),
            Triple(10, 11, 20),
        ).forEach { (a, b, gap) ->
            assertEquals(
                "第 $a 节到第 $b 节之间应间隔 $gap 分钟",
                gap,
                TimetablePeriods.Default[b - 1].startMinute - TimetablePeriods.Default[a - 1].endMinute,
            )
        }
    }

    @Test
    fun `new settings and default parser use gdufe schedule`() {
        val settings = TimetableSettings()
        assertEquals(TimetablePeriods.GdufeFoshan, settings.periods)
        // 新构造的数据标记保持 false（由 Store 统一置 true），这样旧文件才能被识别出来。
        assertFalse(settings.gdufePeriodsMigrated)
        val courses = TimetableParser.parse("周三 3-4节 大学物理 B203")
        assertEquals(1, courses.size)
        assertEquals(10 * 60 + 20, courses.single().startMinute)
        assertEquals(11 * 60 + 50, courses.single().endMinute)
        assertEquals("3-4节", TimetableParser.periodLabel(10 * 60 + 20, 11 * 60 + 50))
    }

    @Test
    fun `legacy default data is migrated to gdufe and course times remapped by period`() {
        val legacy12 = Course(name = "高数", dayOfWeek = 1, startMinute = 8 * 60, endMinute = 9 * 60 + 35) // 1-2 节
        val legacy34 = Course(name = "英语", dayOfWeek = 2, startMinute = 9 * 60 + 55, endMinute = 11 * 60 + 30) // 3-4 节
        val legacy56 = Course(name = "思政", dayOfWeek = 2, startMinute = 14 * 60, endMinute = 15 * 60 + 35) // 5-6 节
        val legacy78 = Course(name = "体育", dayOfWeek = 3, startMinute = 15 * 60 + 55, endMinute = 17 * 60 + 30) // 7-8 节
        val legacy910 = Course(name = "选修", dayOfWeek = 4, startMinute = 19 * 60, endMinute = 20 * 60 + 35) // 9-10 节
        val legacy911 = Course(name = "Python", dayOfWeek = 3, startMinute = 19 * 60, endMinute = 21 * 60 + 40) // 9-11 节
        val legacy1112 = Course(name = "晚自习", dayOfWeek = 5, startMinute = 20 * 60 + 55, endMinute = 22 * 60 + 30) // 11-12 节
        val custom = Course(name = "社团", dayOfWeek = 4, startMinute = 12 * 60, endMinute = 13 * 60) // 不在节次边界上
        val data = TimetableData(
            courses = listOf(legacy12, legacy34, legacy56, legacy78, legacy910, legacy911, legacy1112, custom),
            settings = TimetableSettings(periods = TimetablePeriods.LegacyDefault),
        )

        val migrated = TimetablePeriodMigration.migrate(data)
        assertTrue(migrated.settings.gdufePeriodsMigrated)
        assertEquals(TimetablePeriods.GdufeFoshan, migrated.settings.periods)
        fun span(i: Int) = migrated.courses[i].startMinute to migrated.courses[i].endMinute
        assertEquals(8 * 60 + 30 to 10 * 60, span(0))
        assertEquals(10 * 60 + 20 to 11 * 60 + 50, span(1))
        assertEquals(14 * 60 to 15 * 60 + 30, span(2))
        assertEquals(15 * 60 + 50 to 17 * 60 + 20, span(3))
        assertEquals(18 * 60 + 30 to 20 * 60, span(4))
        assertEquals(18 * 60 + 30 to 21 * 60 + 5, span(5))
        assertEquals(20 * 60 + 20 to 21 * 60 + 50, span(6))
        // 非旧作息边界的时间原样保留。
        assertEquals(12 * 60 to 13 * 60, span(7))
    }

    @Test
    fun `legacy move exception times are remapped too but cancel exceptions stay untouched`() {
        val move = CourseException(
            courseId = "c1",
            fromDate = "2026-12-30",
            kind = CourseException.KIND_MOVE,
            toDate = "2026-12-31",
            newStartMinute = 14 * 60,
            newEndMinute = 15 * 60 + 35,
        )
        val cancel = CourseException(
            courseId = "c2",
            fromDate = "2026-12-30",
            kind = CourseException.KIND_CANCEL,
            note = "停课",
        )
        val data = TimetableData(
            exceptions = listOf(move, cancel),
            settings = TimetableSettings(periods = TimetablePeriods.LegacyDefault),
        )
        val migrated = TimetablePeriodMigration.migrate(data)
        assertEquals(14 * 60 to 15 * 60 + 30, migrated.exceptions[0].newStartMinute to migrated.exceptions[0].newEndMinute)
        assertEquals(cancel, migrated.exceptions[1])
    }

    @Test
    fun `custom periods are preserved and only flagged`() {
        val custom = TimetablePeriods.LegacyDefault.map { if (it.index == 1) it.copy(startMinute = 7 * 60 + 30) else it }
        val course = Course(name = "高数", dayOfWeek = 1, startMinute = 8 * 60, endMinute = 9 * 60 + 35)
        val data = TimetableData(courses = listOf(course), settings = TimetableSettings(periods = custom))

        val migrated = TimetablePeriodMigration.migrate(data)
        assertTrue(migrated.settings.gdufePeriodsMigrated)
        assertEquals(custom, migrated.settings.periods)
        assertEquals(8 * 60 to 9 * 60 + 35, migrated.courses.single().startMinute to migrated.courses.single().endMinute)
    }

    @Test
    fun `empty periods migrate to gdufe and already migrated data never changes again`() {
        val once = TimetablePeriodMigration.migrate(TimetableData(settings = TimetableSettings(periods = emptyList())))
        assertEquals(TimetablePeriods.GdufeFoshan, once.settings.periods)
        assertTrue(once.settings.gdufePeriodsMigrated)

        // 已迁移数据：用户后来手动把节次改回旧版通用作息 → 不能再次被替换，也不能重映射课程。
        val userReverted = TimetableData(
            courses = listOf(Course(name = "高数", dayOfWeek = 1, startMinute = 8 * 60, endMinute = 9 * 60 + 35)),
            settings = TimetableSettings(periods = TimetablePeriods.LegacyDefault, gdufePeriodsMigrated = true),
        )
        assertEquals(userReverted, TimetablePeriodMigration.migrate(userReverted))
    }

    @Test
    fun `migration is idempotent`() {
        val data = TimetableData(
            courses = listOf(
                Course(name = "高数", dayOfWeek = 1, startMinute = 8 * 60, endMinute = 9 * 60 + 35),
                Course(name = "社团", dayOfWeek = 4, startMinute = 12 * 60, endMinute = 13 * 60),
            ),
            settings = TimetableSettings(periods = TimetablePeriods.LegacyDefault),
        )
        val once = TimetablePeriodMigration.migrate(data)
        val twice = TimetablePeriodMigration.migrate(once)
        assertEquals(once, twice)
    }

    @Test
    fun `remap range only matches legacy boundaries`() {
        assertEquals(8 * 60 + 30 to 10 * 60, TimetablePeriodMigration.remapRange(8 * 60, 9 * 60 + 35))
        assertEquals(8 * 60 + 30 to 9 * 60 + 15, TimetablePeriodMigration.remapRange(8 * 60, 8 * 60 + 45))
        assertEquals(10 * 60 + 20 to 11 * 60 + 50, TimetablePeriodMigration.remapRange(9 * 60 + 55, 11 * 60 + 30))
        // 不落在旧作息边界上的时间不映射。
        assertNull(TimetablePeriodMigration.remapRange(8 * 60, 9 * 60 + 40))
        assertNull(TimetablePeriodMigration.remapRange(9 * 60 + 35, 10 * 60))
        assertNull(TimetablePeriodMigration.remapRange(12 * 60, 13 * 60))
    }

    @Test
    fun `preset labels distinguish gdufe legacy and custom`() {
        assertEquals(TimetablePeriods.PRESET_LABEL_GDUFE_FOSHAN, TimetablePeriods.presetLabel(TimetablePeriods.GdufeFoshan))
        assertEquals(TimetablePeriods.PRESET_LABEL_GDUFE_FOSHAN, TimetablePeriods.presetLabel(emptyList()))
        assertEquals(TimetablePeriods.PRESET_LABEL_LEGACY, TimetablePeriods.presetLabel(TimetablePeriods.LegacyDefault))
        val edited = TimetablePeriods.GdufeFoshan.map { if (it.index == 3) it.copy(startMinute = 10 * 60 + 10) else it }
        assertEquals(TimetablePeriods.PRESET_LABEL_CUSTOM, TimetablePeriods.presetLabel(edited))
        assertFalse(TimetablePeriods.looksLikeLegacyDefault(edited))
        assertTrue(TimetablePeriods.looksLikeLegacyDefault(TimetablePeriods.LegacyDefault))
    }

    @Test
    fun `v1_0_0 encoded settings decode as not yet migrated`() {
        val legacyJson = Json { encodeDefaults = false }
        val encoded = legacyJson.encodeToString(
            TimetableSettings.serializer(),
            TimetableSettings(periods = TimetablePeriods.LegacyDefault),
        )
        assertFalse(encoded.contains("gdufePeriodsMigrated"))
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString(TimetableSettings.serializer(), encoded)
        assertFalse(decoded.gdufePeriodsMigrated)
        assertTrue(TimetablePeriods.looksLikeLegacyDefault(decoded.periods))
        val migrated = TimetablePeriodMigration.migrate(TimetableData(settings = decoded))
        assertEquals(TimetablePeriods.GdufeFoshan, migrated.settings.periods)
    }
}