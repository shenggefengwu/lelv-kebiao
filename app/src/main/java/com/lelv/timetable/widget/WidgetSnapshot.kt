package com.lelv.timetable.widget

import com.lelv.timetable.core.timetable.CourseOccurrence
import com.lelv.timetable.core.timetable.TimetableData
import com.lelv.timetable.core.timetable.TimetableMath
import com.lelv.timetable.core.timetable.TimetablePeriod
import com.lelv.timetable.core.timetable.TimetablePeriods
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** 桌面卡片渲染用的一节课（已按节次换算好行号，绘制层不再做业务计算）。 */
data class WidgetCourse(
    val name: String,
    val location: String,
    val teacher: String,
    val colorIndex: Int,
    val date: LocalDate,
    /** 0=周一 … 6=周日（相对当前显示周的列）。 */
    val dayIndex: Int,
    val startMinute: Int,
    val endMinute: Int,
    /** 0-based 节次行号（相对 periods 列表）。 */
    val startRow: Int,
    val endRow: Int,
    val startAtMillis: Long,
    val endAtMillis: Long,
) {
    val periodCount: Int get() = (endRow - startRow + 1).coerceAtLeast(1)
}

data class WidgetDay(
    val date: LocalDate,
    val courses: List<WidgetCourse>,
)

/**
 * 自适应课表卡片在某一刻的完整快照。
 *
 * 纯数据、无 Android 依赖，方便 JVM 单测：给定固定 [nowMillis] 与时区就能断言
 * 「今天上什么 / 下一节是谁 / 本周网格怎么画」。
 */
data class WidgetSnapshot(
    val nowMillis: Long,
    val today: LocalDate,
    /** 0..6，今天在显示周里的列；显示周被夹到学期边界时可能为 -1。 */
    val todayIndex: Int,
    val weekNumber: Int,
    val monday: LocalDate,
    val days: List<WidgetDay>,
    val periods: List<TimetablePeriod>,
    /** 当前正在上的课（仅今天）。 */
    val current: WidgetCourse?,
    /** 下一节尚未开始的课（可能不在今天）。 */
    val next: WidgetCourse?,
    /** 下一节相对今天的天数差（0=今天，1=明天…）。 */
    val nextDayDiff: Int,
    /** 今天的全部课程（按开始时间排序）。 */
    val todayCourses: List<WidgetCourse>,
    /** 今天之后第一节（今天没有或今天上完了时展示）。 */
    val tomorrowFirst: WidgetCourse?,
    val hasAnyCourse: Boolean,
    /** 当前日期是否真的落在学期 1..20 周内（否则周网格为边界周）。 */
    val inSemesterWeek: Boolean,
    val semesterName: String,
) {
    val nextDayLabel: String
        get() = when (nextDayDiff) {
            0 -> "今天"
            1 -> "明天"
            2 -> "后天"
            else -> TimetableMath.dayLabel(next?.date?.dayOfWeek?.value ?: 1)
        }
}

object WidgetSnapshotBuilder {

    fun build(
        data: TimetableData,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): WidgetSnapshot {
        val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val periods = TimetablePeriods.normalize(data.settings.periods)
        val weekNumber = TimetableMath.clampedWeekOf(data, nowDate)
        val monday = TimetableMath.weekMonday(data, nowDate, 0)
        val rawWeek = TimetableMath.weekOf(data, nowDate)
        val inSemesterWeek = rawWeek != null && rawWeek in 1..20

        val days = (0..6).map { offset ->
            val date = monday.plusDays(offset.toLong())
            val courses = TimetableMath.occurrencesOn(data, date, zone)
                .map { occurrence -> toWidgetCourse(occurrence, offset, periods) }
                .sortedBy { it.startAtMillis }
            WidgetDay(date = date, courses = courses)
        }
        val todayIndex = days.indexOfFirst { it.date == nowDate }

        val todayOccurrences = TimetableMath.occurrencesOn(data, nowDate, zone)
        val todayCourses = todayOccurrences.map { occurrence ->
            toWidgetCourse(occurrence, (occurrence.date.dayOfWeek.value - 1).coerceIn(0, 6), periods)
        }.sortedBy { it.startAtMillis }

        val currentOccurrence = TimetableMath.current(data, nowMillis, zone)
        val nextOccurrence = TimetableMath.next(data, nowMillis, zone)

        val current = currentOccurrence?.let {
            toWidgetCourse(it, (it.date.dayOfWeek.value - 1).coerceIn(0, 6), periods)
        }
        val next = nextOccurrence?.let {
            toWidgetCourse(it, (it.date.dayOfWeek.value - 1).coerceIn(0, 6), periods)
        }
        val nextDiff = next?.let {
            ChronoUnit.DAYS.between(nowDate, it.date).toInt().coerceAtLeast(0)
        } ?: 0

        // 明天（或下一个有课的日子）的第一节：今天没课/已上完时用来安慰 + 剧透。
        var tomorrowFirst: WidgetCourse? = null
        for (offset in 1..14) {
            val date = nowDate.plusDays(offset.toLong())
            val hit = TimetableMath.occurrencesOn(data, date, zone)
                .firstOrNull { it.startAtMillis > nowMillis }
            if (hit != null) {
                tomorrowFirst = toWidgetCourse(hit, (hit.date.dayOfWeek.value - 1).coerceIn(0, 6), periods)
                break
            }
        }

        return WidgetSnapshot(
            nowMillis = nowMillis,
            today = nowDate,
            todayIndex = todayIndex,
            weekNumber = weekNumber,
            monday = monday,
            days = days,
            periods = periods,
            current = current,
            next = next,
            nextDayDiff = nextDiff,
            todayCourses = todayCourses,
            tomorrowFirst = tomorrowFirst,
            hasAnyCourse = data.courses.isNotEmpty(),
            inSemesterWeek = inSemesterWeek,
            semesterName = data.activeSemester()?.name.orEmpty(),
        )
    }

    fun toWidgetCourse(
        occurrence: CourseOccurrence,
        dayIndex: Int,
        periods: List<TimetablePeriod>,
    ): WidgetCourse {
        val (startRow, endRow) = periodRows(
            occurrence.course.startMinute,
            occurrence.course.endMinute,
            periods,
        )
        return WidgetCourse(
            name = occurrence.course.name,
            location = occurrence.course.location,
            teacher = occurrence.course.teacher,
            colorIndex = occurrence.course.colorIndex,
            date = occurrence.date,
            dayIndex = dayIndex,
            startMinute = occurrence.course.startMinute,
            endMinute = occurrence.course.endMinute,
            startRow = startRow,
            endRow = endRow,
            startAtMillis = occurrence.startAtMillis,
            endAtMillis = occurrence.endAtMillis,
        )
    }

    /** 把起止分钟对到最近的节次行（0-based，闭区间）。 */
    fun periodRows(startMinute: Int, endMinute: Int, periods: List<TimetablePeriod>): Pair<Int, Int> {
        if (periods.isEmpty()) return 0 to 0
        val first = periods.indices.minByOrNull { abs(periods[it].startMinute - startMinute) } ?: 0
        val last = periods.indices.minByOrNull { abs(periods[it].endMinute - endMinute) } ?: first
        val a = first.coerceIn(0, periods.lastIndex)
        val b = last.coerceIn(a, periods.lastIndex)
        return a to b
    }

    fun dayLabel(dayOfWeek: Int): String = when (dayOfWeek) {
        DayOfWeek.MONDAY.value -> "周一"
        DayOfWeek.TUESDAY.value -> "周二"
        DayOfWeek.WEDNESDAY.value -> "周三"
        DayOfWeek.THURSDAY.value -> "周四"
        DayOfWeek.FRIDAY.value -> "周五"
        DayOfWeek.SATURDAY.value -> "周六"
        else -> "周日"
    }
}