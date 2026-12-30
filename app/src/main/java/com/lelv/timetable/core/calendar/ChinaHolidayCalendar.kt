package com.lelv.timetable.core.calendar

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * v1.87（批次 A · F-01）：中国法定节假日 / 调休感知。
 *
 * 只内置已由国务院办公厅正式公布的年份（2026、2027），数据来源：
 * - 2026：国办发明电〔2025〕7 号（gov.cn/zhengce/zhengceku/202511/content_7047091.htm）
 * - 2027：国办发明电〔2026〕 号（people.com.cn/n1/2026/1106/c64387-40828788.html）
 *
 * 未收录年份不猜：按“周一至周五 = 工作日、周六日 = 周末”回退，并把 `confirmed` 置为 false。
 * 调用方（课表隐藏、文案提醒）只在 `confirmed == true` 时才把结果当成法定事实。
 */
enum class ChinaDayKind { WORKDAY, WEEKEND, HOLIDAY, ADJUSTED_WORKDAY }

data class ChinaDayInfo(
    val date: LocalDate,
    val kind: ChinaDayKind,
    /** 所属节日名（调休上班日填对应节日，便于说“春节调休”）。 */
    val holidayName: String = "",
    /** 假期第几天，从 1 开始；只有 HOLIDAY 有意义。 */
    val holidayIndex: Int = 0,
    val holidayLength: Int = 0,
    /** 该年份是否在已收录的官方安排里；false 表示只是按星期几推断。 */
    val confirmed: Boolean = true,
) {
    val isRestDay: Boolean get() = kind == ChinaDayKind.HOLIDAY || kind == ChinaDayKind.WEEKEND
    val isStatutoryHoliday: Boolean get() = kind == ChinaDayKind.HOLIDAY
    val isAdjustedWorkday: Boolean get() = kind == ChinaDayKind.ADJUSTED_WORKDAY
    val isWorkday: Boolean get() = !isRestDay
}

data class HolidayPeriod(
    val name: String,
    val start: LocalDate,
    val end: LocalDate,
    val adjustedWorkdays: List<LocalDate> = emptyList(),
) {
    val days: Int get() = (ChronoUnit.DAYS.between(start, end).toInt() + 1).coerceAtLeast(1)
    fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)
}

object ChinaHolidayCalendar {

    private fun d(text: String): LocalDate = LocalDate.parse(text)

    /** 官方放假安排表，按开始日期升序。 */
    private val PERIODS: List<HolidayPeriod> = listOf(
        // ===== 2026 =====
        HolidayPeriod("元旦", d("2026-01-01"), d("2026-01-03"), listOf(d("2026-01-04"))),
        HolidayPeriod(
            "春节", d("2026-02-15"), d("2026-02-23"),
            listOf(d("2026-02-14"), d("2026-02-28")),
        ),
        HolidayPeriod("清明节", d("2026-04-04"), d("2026-04-06")),
        HolidayPeriod("劳动节", d("2026-05-01"), d("2026-05-05"), listOf(d("2026-05-09"))),
        HolidayPeriod("端午节", d("2026-06-19"), d("2026-06-21")),
        HolidayPeriod("中秋节", d("2026-09-25"), d("2026-09-27")),
        HolidayPeriod(
            "国庆节", d("2026-10-01"), d("2026-10-07"),
            listOf(d("2026-09-20"), d("2026-10-10")),
        ),
        // ===== 2027 =====
        HolidayPeriod("元旦", d("2027-01-01"), d("2027-01-03")),
        HolidayPeriod(
            "春节", d("2027-02-05"), d("2027-02-13"),
            listOf(d("2027-01-31"), d("2027-02-14")),
        ),
        HolidayPeriod("清明节", d("2027-04-03"), d("2027-04-05")),
        HolidayPeriod("劳动节", d("2027-05-01"), d("2027-05-05"), listOf(d("2027-05-08"))),
        HolidayPeriod("端午节", d("2027-06-09"), d("2027-06-09")),
        HolidayPeriod("中秋节", d("2027-09-15"), d("2027-09-15")),
        HolidayPeriod(
            "国庆节", d("2027-10-01"), d("2027-10-07"),
            listOf(d("2027-09-26"), d("2027-10-09")),
        ),
    )

    private val CONFIRMED_YEARS = setOf(2026, 2027)

    private val NAME_ALIASES = linkedMapOf(
        "元旦" to "元旦",
        "春节" to "春节",
        "清明" to "清明节",
        "劳动节" to "劳动节",
        "五一" to "劳动节",
        "端午" to "端午节",
        "中秋" to "中秋节",
        "国庆" to "国庆节",
    )

    private val HOLIDAY_TOPICS = listOf("放假", "假期", "调休", "法定假", "节假日", "补班")
    private val ASK_WORDS = listOf(
        "什么时候", "几号", "哪天", "还有多久", "还有多少天", "还有几天",
        "放几天", "几天假", "怎么放", "是不是", "要上班吗", "要上课吗", "放假吗", "吗", "？", "?",
    )
    /** 明显是“假期怎么玩”的攻略类问题，交给云端模型，不用日期事实抢答。 */
    private val NEGATED_TOPICS = listOf("去哪", "怎么玩", "攻略", "推荐", "去哪玩", "干什么", "做啥", "安排")

    fun yearConfirmed(year: Int): Boolean = year in CONFIRMED_YEARS

    fun holidaysForYear(year: Int): List<HolidayPeriod> =
        PERIODS.filter { it.start.year == year }

    fun info(date: LocalDate): ChinaDayInfo {
        val period = PERIODS.firstOrNull { it.contains(date) }
        if (period != null) {
            val index = ChronoUnit.DAYS.between(period.start, date).toInt() + 1
            return ChinaDayInfo(
                date = date,
                kind = ChinaDayKind.HOLIDAY,
                holidayName = period.name,
                holidayIndex = index,
                holidayLength = period.days,
                confirmed = true,
            )
        }
        val adjusted = PERIODS.firstOrNull { date in it.adjustedWorkdays }
        if (adjusted != null) {
            return ChinaDayInfo(
                date = date,
                kind = ChinaDayKind.ADJUSTED_WORKDAY,
                holidayName = adjusted.name,
                confirmed = true,
            )
        }
        val weekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
        return ChinaDayInfo(
            date = date,
            kind = if (weekend) ChinaDayKind.WEEKEND else ChinaDayKind.WORKDAY,
            confirmed = date.year in CONFIRMED_YEARS,
        )
    }

    fun isStatutoryHoliday(date: LocalDate): Boolean = info(date).isStatutoryHoliday

    fun isAdjustedWorkday(date: LocalDate): Boolean = info(date).isAdjustedWorkday

    fun isRestDay(date: LocalDate): Boolean = info(date).isRestDay

    /** 下一个假期（含今天正在放的假期）。 */
    fun nextHoliday(from: LocalDate, includeOngoing: Boolean = true): HolidayPeriod? =
        PERIODS.firstOrNull {
            if (includeOngoing) !it.end.isBefore(from) else it.start.isAfter(from)
        }

    /** 把“国庆/国庆节/五一”等口语别名归一到官方节日名。 */
    fun normalizeHolidayName(raw: String): String? {
        val key = NAME_ALIASES.keys.firstOrNull { raw.contains(it) } ?: return null
        return NAME_ALIASES[key]
    }

    /** 指定节日在 from 之后（不含当天）最近的一段假期；“国庆前”这类表达用它算截止日。 */
    fun nextNamedHoliday(name: String, from: LocalDate): HolidayPeriod? {
        val official = if (name in NAME_ALIASES.values) name else normalizeHolidayName(name) ?: return null
        return PERIODS.firstOrNull { it.name == official && it.start.isAfter(from) }
    }

    /**
     * 给今日聚合/提示词用的一行特殊日说明；普通工作日和普通周末返回空串，
     * 避免每天都多一行噪音。
     */
    fun specialDayLabel(date: LocalDate): String {
        val today = info(date)
        return when (today.kind) {
            ChinaDayKind.HOLIDAY -> {
                val base = "「${today.holidayName}」假期第${today.holidayIndex}天/共${today.holidayLength}天"
                if (today.holidayIndex == today.holidayLength) "$base（最后一天，明天恢复正常作息）" else base
            }
            ChinaDayKind.ADJUSTED_WORKDAY -> "调休上班（周末补班，按工作日作息）"
            else -> {
                val tomorrow = info(date.plusDays(1))
                if (tomorrow.kind == ChinaDayKind.HOLIDAY && tomorrow.holidayIndex == 1) {
                    val period = PERIODS.firstOrNull { it.contains(date.plusDays(1)) }
                    "明天开始「${tomorrow.holidayName}」假期（${rangeLabel(period, date)}，共${tomorrow.holidayLength}天）"
                } else {
                    ""
                }
            }
        }
    }

    fun tag(date: LocalDate): String {
        val info = info(date)
        return when (info.kind) {
            ChinaDayKind.HOLIDAY -> "${info.holidayName}假期"
            ChinaDayKind.ADJUSTED_WORKDAY -> "调休上班"
            ChinaDayKind.WEEKEND -> "周末"
            ChinaDayKind.WORKDAY -> ""
        }
    }

    /** 判断是不是“节假日/调休”类问题，供本地问答分流（纯规则，可单测）。 */
    fun looksLikeHolidayQuery(raw: String): Boolean {
        val text = raw.trim()
        if (text.isBlank()) return false
        if (NEGATED_TOPICS.any { text.contains(it) }) return false
        val mentionsHoliday = NAME_ALIASES.keys.any { text.contains(it) }
        if (HOLIDAY_TOPICS.any { text.contains(it) }) return true
        return mentionsHoliday && ASK_WORDS.any { text.contains(it) }
    }

    /**
     * 本机直接回答节假日问题，不消耗云端 token。
     * 只处理确定性事实（哪天放、放几天、是否调休、离某假期还有几天）；攻略类问题返回 null。
     */
    fun answerQuery(
        raw: String,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String? {
        if (!looksLikeHolidayQuery(raw)) return null
        val text = raw.trim()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()

        val statusQuestion = listOf("是不是", "要上班", "要上课", "放假吗", "调休吗").any { text.contains(it) } ||
            (text.contains("吗") && listOf("今天", "明天", "后天").any { text.contains(it) })
        if (statusQuestion && !text.contains("还有") && !text.contains("什么时候")) {
            val offset = when {
                text.contains("后天") -> 2L
                text.contains("明天") -> 1L
                else -> 0L
            }
            val label = when (offset) { 1L -> "明天"; 2L -> "后天"; else -> "今天" }
            return statusAnswer(today.plusDays(offset), label, today) + nextHint(today, today.plusDays(offset))
        }

        val alias = NAME_ALIASES.keys.firstOrNull { text.contains(it) }
        if (alias != null) {
            val name = NAME_ALIASES.getValue(alias)
            val period = PERIODS.firstOrNull { it.name == name && !it.end.isBefore(today) }
            if (period == null) {
                return "目前只内置了 2026、2027 年的法定节假日安排，「$name」之后还没收录，以国务院最新通知为准。"
            }
            return describePeriod(period, today)
        }

        val next = nextHoliday(today)
            ?: return "目前只内置了 2026、2027 年的法定节假日安排，更远的假期以国务院最新通知为准。"
        return buildString {
            append(describePeriod(next, today))
            val after = PERIODS.firstOrNull { it.start.isAfter(next.end) }
            if (after != null) {
                val days = ChronoUnit.DAYS.between(today, after.start)
                append("再下一个是「${after.name}」，${after.start.monthValue}月${after.start.dayOfMonth}日，还有${days}天。")
            }
        }
    }

    private fun describePeriod(period: HolidayPeriod, today: LocalDate): String = buildString {
        val daysUntil = ChronoUnit.DAYS.between(today, period.start)
        when {
            period.contains(today) -> {
                val index = ChronoUnit.DAYS.between(period.start, today).toInt() + 1
                append("今天是「${period.name}」假期第${index}天（共${period.days}天），")
                append("${dateLabel(period.end, today)}结束，明天恢复正常作息。")
            }
            daysUntil == 0L -> append("「${period.name}」假期今天开始，${rangeLabel(period, today)}。")
            else -> {
                append("「${period.name}」假期：${rangeLabel(period, today)}，共${period.days}天，")
                append(if (daysUntil == 1L) "明天开始。" else "还有${daysUntil}天。")
            }
        }
        if (period.adjustedWorkdays.isNotEmpty()) {
            append("调休上班：")
            append(period.adjustedWorkdays.joinToString("、") { dateLabel(it, today) })
            append("。")
        } else if (period.days > 1) {
            append("这个假期不调休。")
        }
    }

    private fun statusAnswer(date: LocalDate, label: String, today: LocalDate): String {
        val info = info(date)
        val day = dateLabel(date, today)
        return when (info.kind) {
            ChinaDayKind.HOLIDAY ->
                "$label（$day）是「${info.holidayName}」假期第${info.holidayIndex}天/共${info.holidayLength}天，休息。"
            ChinaDayKind.ADJUSTED_WORKDAY ->
                "$label（$day）是「${info.holidayName}」调休上班日（补班），按工作日作息，别忘了闹钟。"
            ChinaDayKind.WEEKEND ->
                "$label（$day）是周末，正常休息。"
            ChinaDayKind.WORKDAY ->
                "$label（$day）是工作日，不是法定节假日，也不调休。"
        }
    }

    private fun nextHint(today: LocalDate, from: LocalDate): String {
        val next = nextHoliday(from) ?: return ""
        if (next.contains(from)) return ""
        val days = ChronoUnit.DAYS.between(from, next.start)
        return "最近的是「${next.name}」：${rangeLabel(next, firstDate = from)}，还有${days}天。"
    }

    private fun rangeLabel(period: HolidayPeriod?, firstDate: LocalDate): String {
        if (period == null) return ""
        return "${dateLabel(period.start, firstDate)}—${dateLabel(period.end, firstDate)}"
    }

    private fun dateLabel(date: LocalDate, today: LocalDate): String {
        val year = if (date.year != today.year) "${date.year}年" else ""
        return "$year${date.monthValue}月${date.dayOfMonth}日（${weekdayLabel(date)}）"
    }

    private fun weekdayLabel(date: LocalDate): String = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        else -> "周日"
    }
}