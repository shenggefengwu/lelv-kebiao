package com.lelv.timetable.core.timetable

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * v1.0.2：弹窗提醒文案与协议测试。
 */
class ReminderPopupSpecTest {

    @Test
    fun kicker_soon_showsMinutes() {
        assertEquals("课前提醒 · 30 分钟后上课", ReminderPopupSpec.kicker(ReminderPopupSpec.KIND_SOON, 30))
        assertEquals("课前提醒 · 1 分钟后上课", ReminderPopupSpec.kicker(ReminderPopupSpec.KIND_SOON, 1))
        assertEquals("课前提醒 · 马上上课", ReminderPopupSpec.kicker(ReminderPopupSpec.KIND_SOON, 0))
    }

    @Test
    fun kicker_start_end_test() {
        assertEquals("上课了", ReminderPopupSpec.kicker(ReminderPopupSpec.KIND_START, 0))
        assertEquals("下课了", ReminderPopupSpec.kicker(ReminderPopupSpec.KIND_END, 0))
        assertEquals("课前提醒 · 1 分钟后上课（测试）", ReminderPopupSpec.kicker(ReminderPopupSpec.KIND_TEST, 1))
        assertEquals("上课提醒", ReminderPopupSpec.kicker("unknown", 0))
    }

    @Test
    fun badge_mapsEachKind() {
        assertEquals("即将上课", ReminderPopupSpec.badge(ReminderPopupSpec.KIND_SOON))
        assertEquals("正在上课", ReminderPopupSpec.badge(ReminderPopupSpec.KIND_START))
        assertEquals("已下课", ReminderPopupSpec.badge(ReminderPopupSpec.KIND_END))
        assertEquals("测试通知", ReminderPopupSpec.badge(ReminderPopupSpec.KIND_TEST))
    }

    @Test
    fun timeRange_combinesOrFallsBack() {
        assertEquals("18:30 – 21:05", ReminderPopupSpec.timeRange("18:30", "21:05"))
        assertEquals("18:30", ReminderPopupSpec.timeRange("18:30", ""))
        assertEquals("", ReminderPopupSpec.timeRange("", ""))
        assertEquals("", ReminderPopupSpec.timeRange("", "21:05"))
    }

    @Test
    fun locationLine_blankFallsBackToPlaceholder() {
        assertEquals("教室未填", ReminderPopupSpec.locationLine(""))
        assertEquals("教室未填", ReminderPopupSpec.locationLine("   "))
        assertEquals("同心楼402-计算机专业实验室", ReminderPopupSpec.locationLine("同心楼402-计算机专业实验室"))
    }

    @Test
    fun note_reflectsState() {
        assertEquals(
            "已按设置尝试开启课堂模式（勿扰）；如未静音请检查勿扰权限",
            ReminderPopupSpec.note(ReminderPopupSpec.KIND_START, autoMode = true, restored = false),
        )
        assertEquals(
            "自动课堂模式未开启，可点开课表手动进入课堂模式",
            ReminderPopupSpec.note(ReminderPopupSpec.KIND_START, autoMode = false, restored = false),
        )
        assertEquals(
            "课堂模式已结束，勿扰已恢复",
            ReminderPopupSpec.note(ReminderPopupSpec.KIND_END, autoMode = true, restored = true),
        )
        assertEquals(
            "课堂模式已结束，请确认手机是否仍在静音",
            ReminderPopupSpec.note(ReminderPopupSpec.KIND_END, autoMode = true, restored = false),
        )
        assertEquals(
            "这是一条测试弹窗，用于确认上课提醒能正常弹出",
            ReminderPopupSpec.note(ReminderPopupSpec.KIND_TEST, autoMode = false, restored = false),
        )
        assertNotEquals(
            ReminderPopupSpec.note(ReminderPopupSpec.KIND_SOON, false, false),
            ReminderPopupSpec.note(ReminderPopupSpec.KIND_START, false, false),
        )
    }

    @Test
    fun confirmLabel_endVsOthers() {
        assertEquals("好的", ReminderPopupSpec.confirmLabel(ReminderPopupSpec.KIND_END))
        assertEquals("知道了", ReminderPopupSpec.confirmLabel(ReminderPopupSpec.KIND_SOON))
        assertEquals("知道了", ReminderPopupSpec.confirmLabel(ReminderPopupSpec.KIND_START))
        assertEquals("知道了", ReminderPopupSpec.confirmLabel(ReminderPopupSpec.KIND_TEST))
    }

    @Test
    fun extrasKeys_areStableStrings() {
        // 这些 key 同时写进 Receiver 的 Intent 与 Popup Activity 的读取端，改动会直接导致弹窗空白，锁死。
        assertEquals("reminder_kind", ReminderPopupSpec.EXTRA_KIND)
        assertEquals("reminder_course", ReminderPopupSpec.EXTRA_COURSE)
        assertEquals("reminder_location", ReminderPopupSpec.EXTRA_LOCATION)
        assertEquals("reminder_start_clock", ReminderPopupSpec.EXTRA_START_CLOCK)
        assertEquals("reminder_end_clock", ReminderPopupSpec.EXTRA_END_CLOCK)
        assertEquals("reminder_minutes", ReminderPopupSpec.EXTRA_MINUTES)
        assertEquals("reminder_auto_mode", ReminderPopupSpec.EXTRA_AUTO_MODE)
        assertEquals("reminder_restored", ReminderPopupSpec.EXTRA_RESTORED)
        assertEquals("reminder_notif_id", ReminderPopupSpec.EXTRA_NOTIF_ID)
    }
}
