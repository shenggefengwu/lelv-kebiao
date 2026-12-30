package com.lelv.timetable.core.timetable

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 乐律课表 v1.0 新增的「课前提醒总开关」兼容性：
 * 乐律管家导出的旧课表 JSON 没有 reminderEnabled 字段，读入后必须默认开启；
 * 用户手动关掉后要能原样写入再读回 false。
 */
class TimetableSettingsCompatTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `old json without reminderEnabled defaults to true`() {
        val raw = """
            {"settings":{"reminderLeadMinutes":15,"autoClassMode":false,"includeWeather":true,
            "semesterStart":"","periods":[],"classLocationLinkMigrated":true}}
        """.trimIndent()
        val data = json.decodeFromString<TimetableData>(raw)
        assertTrue(data.settings.reminderEnabled)
        assertEquals(15, data.settings.reminderLeadMinutes)
        assertTrue(data.settings.periods.isEmpty())
    }

    @Test
    fun `reminderEnabled false round trips through json`() {
        val data = TimetableData(settings = TimetableSettings(reminderEnabled = false, reminderLeadMinutes = 10))
        val encoded = json.encodeToString(TimetableData.serializer(), data)
        val decoded = json.decodeFromString<TimetableData>(encoded)
        assertFalse(decoded.settings.reminderEnabled)
        assertEquals(10, decoded.settings.reminderLeadMinutes)
        assertTrue(decoded.settings.autoClassMode.not())
    }

    @Test
    fun `default settings keep reminder on and lead at thirty minutes`() {
        val settings = TimetableSettings()
        assertTrue(settings.reminderEnabled)
        assertEquals(30, settings.reminderLeadMinutes)
        assertEquals(12, TimetablePeriods.normalize(settings.periods).size)
        // v1.0.1：未显式指定节次时，默认就是广财佛山校区作息（第 1 节 08:30 开始，而不是旧版的 08:00）。
        assertEquals(TimetablePeriods.GdufeFoshan, settings.periods)
        assertEquals(8 * 60 + 30, settings.periods.first().startMinute)
        assertEquals(21 * 60 + 50, settings.periods.last().endMinute)
    }

    @Test
    fun `v1_0_0 json carries no gdufe flag and is recognized as the legacy default schedule`() {
        // 模拟 v1.0.0 写出的文件：老版本 Json 不会写 gdufePeriodsMigrated 字段。
        val legacyJson = Json { encodeDefaults = false }
        val legacySettings = TimetableSettings(periods = TimetablePeriods.LegacyDefault)
        val encoded = legacyJson.encodeToString(TimetableSettings.serializer(), legacySettings)
        assertTrue(!encoded.contains("gdufePeriodsMigrated"))

        val decoded = json.decodeFromString(TimetableSettings.serializer(), encoded)
        assertFalse(decoded.gdufePeriodsMigrated)
        assertTrue(TimetablePeriods.looksLikeLegacyDefault(decoded.periods))

        val migrated = TimetablePeriodMigration.migrate(TimetableData(settings = decoded))
        assertTrue(migrated.settings.gdufePeriodsMigrated)
        assertEquals(TimetablePeriods.GdufeFoshan, migrated.settings.periods)
    }
}