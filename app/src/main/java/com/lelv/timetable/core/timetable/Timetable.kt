package com.lelv.timetable.core.timetable

import com.lelv.timetable.core.calendar.ChinaHolidayCalendar
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlin.math.abs

/**
 * 一节课。时间统一用「从 00:00 起的分钟数」存，避免 LocalTime 序列化在旧数据上踩坑。
 */
@Serializable
data class Course(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val teacher: String = "",
    val location: String = "",
    /** 1=周一 … 7=周日（ISO）。 */
    val dayOfWeek: Int,
    val startMinute: Int,
    val endMinute: Int,
    /** 教学周；空表示每周都上。 */
    val weeks: List<Int> = emptyList(),
    val colorIndex: Int = 0,
    val source: String = "manual",
    /** v1.38：所属学期。旧数据为空，迁移时自动归入当前学期。 */
    val semesterId: String = "",
) {
    val startLabel: String get() = minutesLabel(startMinute)
    val endLabel: String get() = minutesLabel(endMinute)

    fun activeInWeek(week: Int): Boolean = weeks.isEmpty() || week in weeks

    fun occursOn(date: LocalDate, semesterStart: LocalDate?): Boolean {
        if (date.dayOfWeek.value != dayOfWeek) return false
        if (weeks.isEmpty()) return true
        val week = semesterStart?.let { start ->
            java.time.temporal.ChronoUnit.WEEKS.between(start, date).toInt() + 1
        } ?: return true
        return week in weeks
    }

    companion object {
        fun minutesLabel(minuteOfDay: Int): String {
            val h = (minuteOfDay / 60).coerceIn(0, 23)
            val m = (minuteOfDay % 60).coerceIn(0, 59)
            return "%02d:%02d".format(h, m)
        }
    }
}

/**
 * 一节课的作息位置。索引与「第 N 节」一致，时间统一存分钟。
 *
 * v1.38 起节次时间可编辑，因此不再把 08:30/10:20 写死在 UI 里；
 * 解析、周视图和桌面组件都从这份列表取时间。
 */
@Serializable
data class TimetablePeriod(
    val index: Int,
    val startMinute: Int,
    val endMinute: Int,
) {
    val startLabel: String get() = Course.minutesLabel(startMinute)
    val endLabel: String get() = Course.minutesLabel(endMinute)
}

object TimetablePeriods {
    /**
     * 默认作息：广东财经大学 · 佛山校区（三水）2022 起执行的作息表。
     *
     * 官方口径（2022 新生问答 Q10、2025 新生指南一致）：早读/早练 7:30–8:00；
     * 1、2 节 8:30–10:00；3、4 节 10:20–11:50；5、6 节 14:00–15:30；
     * 7、8 节 15:50–17:20；9、10 节 18:30–20:00；11、12 节 20:20–21:50。
     * 两小节连上、中间不设课间（1 节 08:30–09:15 接 2 节 09:15–10:00），
     * 两个大节之间休息 20 分钟 —— 逐节时间取自学校官方发布的《上课时间表》（佛山校区）。
     *
     * 广州校区（校本部）为 08:00 开始、两小节之间课间 10 分钟且只排 11 节（第 12 节时间未公布），
     * 因此不做预设，需要时在「设置 → 节次时间」里逐节修改。
     */
    val GdufeFoshan: List<TimetablePeriod> = listOf(
        TimetablePeriod(1, 8 * 60 + 30, 9 * 60 + 15),
        TimetablePeriod(2, 9 * 60 + 15, 10 * 60),
        TimetablePeriod(3, 10 * 60 + 20, 11 * 60 + 5),
        TimetablePeriod(4, 11 * 60 + 5, 11 * 60 + 50),
        TimetablePeriod(5, 14 * 60, 14 * 60 + 45),
        TimetablePeriod(6, 14 * 60 + 45, 15 * 60 + 30),
        TimetablePeriod(7, 15 * 60 + 50, 16 * 60 + 35),
        TimetablePeriod(8, 16 * 60 + 35, 17 * 60 + 20),
        TimetablePeriod(9, 18 * 60 + 30, 19 * 60 + 15),
        TimetablePeriod(10, 19 * 60 + 15, 20 * 60),
        TimetablePeriod(11, 20 * 60 + 20, 21 * 60 + 5),
        TimetablePeriod(12, 21 * 60 + 5, 21 * 60 + 50),
    )

    /**
     * 乐律管家 / 乐律课表 v1.0.0 的通用 12 节作息（08:00 开始，两小节间 5 分钟课间）。
     * 只用于旧数据一次性迁移时识别「旧默认」，不再作为新用户的默认作息。
     */
    val LegacyDefault: List<TimetablePeriod> = listOf(
        TimetablePeriod(1, 8 * 60, 8 * 60 + 45),
        TimetablePeriod(2, 8 * 60 + 50, 9 * 60 + 35),
        TimetablePeriod(3, 9 * 60 + 55, 10 * 60 + 40),
        TimetablePeriod(4, 10 * 60 + 45, 11 * 60 + 30),
        TimetablePeriod(5, 14 * 60, 14 * 60 + 45),
        TimetablePeriod(6, 14 * 60 + 50, 15 * 60 + 35),
        TimetablePeriod(7, 15 * 60 + 55, 16 * 60 + 40),
        TimetablePeriod(8, 16 * 60 + 45, 17 * 60 + 30),
        TimetablePeriod(9, 19 * 60, 19 * 60 + 45),
        TimetablePeriod(10, 19 * 60 + 50, 20 * 60 + 35),
        TimetablePeriod(11, 20 * 60 + 55, 21 * 60 + 40),
        TimetablePeriod(12, 21 * 60 + 45, 22 * 60 + 30),
    )

    /** 当前默认作息 = 广财佛山校区作息。解析器、新用户默认设置、组件与周视图共用这一份。 */
    val Default: List<TimetablePeriod> = GdufeFoshan

    const val PRESET_LABEL_GDUFE_FOSHAN = "广财佛山校区"
    const val PRESET_LABEL_LEGACY = "旧版通用作息"
    const val PRESET_LABEL_CUSTOM = "自定义"

    /** 给设置页展示的作息名称：广财默认 / 旧版通用 / 自定义。 */
    fun presetLabel(input: List<TimetablePeriod>): String {
        if (input.isEmpty()) return PRESET_LABEL_GDUFE_FOSHAN
        val normalized = normalize(input)
        return when {
            normalized == GdufeFoshan -> PRESET_LABEL_GDUFE_FOSHAN
            normalized == LegacyDefault -> PRESET_LABEL_LEGACY
            else -> PRESET_LABEL_CUSTOM
        }
    }

    fun looksLikeLegacyDefault(input: List<TimetablePeriod>): Boolean =
        input.size == LegacyDefault.size && normalize(input) == LegacyDefault

    fun normalize(input: List<TimetablePeriod>): List<TimetablePeriod> {
        if (input.isEmpty()) return Default
        val byIndex = input
            .filter { it.index in 1..24 && it.startMinute in 0..1439 && it.endMinute in 1..1440 && it.endMinute > it.startMinute }
            .distinctBy { it.index }
            .associateBy { it.index }
        val maxIndex = maxOf(Default.size, byIndex.keys.maxOrNull() ?: 0)
        return (1..maxIndex).map { index ->
            byIndex[index] ?: Default.getOrNull(index - 1)?.copy(index = index)
            ?: TimetablePeriod(index, 8 * 60 + (index - 1) * 50, 8 * 60 + (index - 1) * 50 + 45)
        }
    }
}

/**
 * 乐律课表 v1.0.1：把 v1.0.0 的「通用作息」一次性迁移成广财佛山校区作息。
 *
 * 规则（纯函数，幂等，可单测）：
 * 1. 已迁移（gdufePeriodsMigrated = true）→ 原样返回，绝不二次改动；
 * 2. 节次为空 → 直接补成广财默认；
 * 3. 节次恰好等于旧版通用作息 [TimetablePeriods.LegacyDefault] → 换成 [TimetablePeriods.GdufeFoshan]，
 *    并把「起止时间正好落在旧作息节次边界上」的课程 / 调课例外按相同节次索引重映射到新时间；
 *    自定义过的课程时间（不在旧边界上）一律不动；
 * 4. 节次被用户改过（不等于旧默认）→ 保留用户节次，只补迁移标记。
 */
object TimetablePeriodMigration {

    fun migrate(data: TimetableData): TimetableData {
        val settings = data.settings
        if (settings.gdufePeriodsMigrated) return data
        val flagged = settings.copy(gdufePeriodsMigrated = true)
        if (settings.periods.isEmpty()) {
            return data.copy(settings = flagged.copy(periods = TimetablePeriods.GdufeFoshan))
        }
        val normalized = TimetablePeriods.normalize(settings.periods)
        if (!TimetablePeriods.looksLikeLegacyDefault(normalized)) {
            return data.copy(settings = flagged.copy(periods = normalized))
        }
        return data.copy(
            settings = flagged.copy(periods = TimetablePeriods.GdufeFoshan),
            courses = data.courses.map { course ->
                val mapped = remapRange(course.startMinute, course.endMinute)
                if (mapped == null) course else course.copy(startMinute = mapped.first, endMinute = mapped.second)
            },
            exceptions = data.exceptions.map { exception ->
                if (exception.newStartMinute <= 0 || exception.newEndMinute <= exception.newStartMinute) {
                    exception
                } else {
                    val mapped = remapRange(exception.newStartMinute, exception.newEndMinute)
                    if (mapped == null) exception
                    else exception.copy(newStartMinute = mapped.first, newEndMinute = mapped.second)
                }
            },
        )
    }

    /**
     * 把一段「旧通用作息」的起止时间按节次索引映射到广财佛山作息。
     * 只有起止时间都精确落在旧作息某一节的边界上才映射（例如 08:00–09:35 → 08:30–10:00，
     * 19:00–21:40（9-11 节）→ 18:30–21:05）；不是旧边界的时间返回 null，调用方保持原样。
     */
    fun remapRange(startMinute: Int, endMinute: Int): Pair<Int, Int>? {
        val legacy = TimetablePeriods.LegacyDefault
        val target = TimetablePeriods.GdufeFoshan
        val startIndex = legacy.indexOfFirst { it.startMinute == startMinute }
        val endIndex = legacy.indexOfFirst { it.endMinute == endMinute }
        if (startIndex < 0 || endIndex < startIndex) return null
        val newStart = target.getOrNull(startIndex)?.startMinute ?: return null
        val newEnd = target.getOrNull(endIndex)?.endMinute ?: return null
        return if (newEnd > newStart) newStart to newEnd else null
    }
}

@Serializable
data class TimetableSemester(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "本学期",
    /** 第一周周一，ISO yyyy-MM-dd。 */
    val startDate: String = "",
    val endDate: String = "",
)

/**
 * 单日课表例外（v1.83）。
 *
 * 课表本体是“每周重复”的，调课/停课/换教室只影响某一天，不能直接改 Course，
 * 否则会把整学期都改掉。这里按“课程 + 原上课日期”记录一次例外：
 * - CANCEL：当天停课；
 * - ROOM：当天换教室；
 * - MOVE：当天调课，toDate/newStart/newEnd 是新的时间。
 */
@Serializable
data class CourseException(
    val id: String = UUID.randomUUID().toString(),
    val courseId: String,
    /** 原上课日期，ISO yyyy-MM-dd。 */
    val fromDate: String,
    val kind: String = KIND_CANCEL,
    /** MOVE 的目标日期；CANCEL/ROOM 留空。 */
    val toDate: String = "",
    val newStartMinute: Int = -1,
    val newEndMinute: Int = -1,
    val newLocation: String = "",
    val note: String = "",
    val source: String = "manual",
    val createdAt: Long = 0L,
) {
    companion object {
        const val KIND_CANCEL = "CANCEL"
        const val KIND_ROOM = "ROOM"
        const val KIND_MOVE = "MOVE"
    }
}

/**
 * 从通知里解析出来的课表变更草稿。它只用于“确认后写回”，
 * 解析失败或把握不足时宁可不改课表，只保留提醒。
 */
data class CourseChangeDraft(
    val courseId: String,
    val courseName: String,
    val kind: String,
    val fromDate: String,
    val toDate: String = "",
    val newStartMinute: Int = -1,
    val newEndMinute: Int = -1,
    val newLocation: String = "",
    val note: String = "",
    val confidence: Float = 0f,
) {
    val kindLabel: String
        get() = when (kind) {
            CourseException.KIND_CANCEL -> "停课"
            CourseException.KIND_ROOM -> "换教室"
            else -> "调课"
        }
}

@Serializable
data class TimetableSettings(
    /** 乐律课表 v1.0：课前提醒总开关（默认开启，可在设置页关闭）。 */
    val reminderEnabled: Boolean = true,
    /** 课前提醒提前分钟数；与乐律管家一致默认课前 30 分钟。 */
    val reminderLeadMinutes: Int = 30,
    /** 是否自动进入上课模式（仅在有勿扰权限时生效）。 */
    val autoClassMode: Boolean = false,
    /** 是否在课前提醒里带天气/带伞建议。 */
    val includeWeather: Boolean = true,
    /** 学期第一周周一（ISO 日期），用于教学周计算；空表示不区分周。 */
    val semesterStart: String = "",
    /** v1.38：可编辑的节次作息；v1.0.1 起默认是广财佛山校区作息。 */
    val periods: List<TimetablePeriod> = TimetablePeriods.Default,
    /** v1.95.0：旧版课表文件一次性迁移到“提前 30 分钟”的标记，避免每次启动覆盖用户后来手动选的分钟数。 */
    val classLocationLinkMigrated: Boolean = false,
    /**
     * v1.0.1：旧版通用作息 → 广财佛山校区作息的一次性迁移标记。
     * 没写过该字段的旧数据为 false，由 [TimetablePeriodMigration] 迁移后置 true；
     * 标记之后用户再手动改节次（哪怕改回旧时间）也不会被再次覆盖。
     */
    val gdufePeriodsMigrated: Boolean = false,
)

/**
 * v1.83.1：单日例外的归一化。
 *
 * 同一天同一门课只应该有一个有效状态（停课/换教室/调课）。旧数据或并发确认
 * 可能留下“先停课、后换教室”两条记录，若不归一化，旧的停课会把当天整节课
 * 一直藏掉。这里按 createdAt 取最新；同一时刻按 MOVE > ROOM > CANCEL 取更具体的一条。
 */
object TimetableExceptions {

    private fun rank(kind: String): Int = when (kind) {
        CourseException.KIND_MOVE -> 3
        CourseException.KIND_ROOM -> 2
        CourseException.KIND_CANCEL -> 1
        else -> 0
    }

    fun normalize(items: List<CourseException>): List<CourseException> = items
        .filter { exception ->
            exception.courseId.isNotBlank() &&
                runCatching { LocalDate.parse(exception.fromDate) }.isSuccess &&
                (exception.kind != CourseException.KIND_MOVE ||
                    exception.toDate.isBlank() ||
                    runCatching { LocalDate.parse(exception.toDate) }.isSuccess)
        }
        .groupBy { it.courseId to it.fromDate }
        .mapNotNull { (_, group) ->
            group.maxWithOrNull(
                compareBy<CourseException> { it.createdAt }
                    .thenBy { rank(it.kind) },
            )
        }
        .sortedWith(compareBy({ it.fromDate }, { it.courseId }))

    /** 写入一条新例外，并替换同课同日的旧状态。 */
    fun upsert(items: List<CourseException>, exception: CourseException): List<CourseException> {
        val kept = items.filterNot {
            it.courseId == exception.courseId && it.fromDate == exception.fromDate
        }
        return normalize(kept + exception)
    }
}

@Serializable
data class TimetableData(
    val courses: List<Course> = emptyList(),
    val settings: TimetableSettings = TimetableSettings(),
    /** v1.38：多学期。旧数据为空时由 Store 自动创建默认学期。 */
    val semesters: List<TimetableSemester> = emptyList(),
    val activeSemesterId: String = "",
    /** v1.83：单日调课/停课/换教室；旧数据没有该字段时默认空。 */
    val exceptions: List<CourseException> = emptyList(),
    val updatedAt: Long = 0L,
) {
    fun activeSemester(): TimetableSemester? =
        semesters.firstOrNull { it.id == activeSemesterId } ?: semesters.firstOrNull()

    fun activeCourses(): List<Course> {
        val active = activeSemester() ?: return courses
        val scoped = courses.filter { it.semesterId.isBlank() || it.semesterId == active.id }
        // 旧课程没有 semesterId 时仍然显示，迁移完成前不会出现“课全没了”。
        return scoped
    }

    fun scopedToActive(): TimetableData {
        val active = activeSemester() ?: return this
        return copy(
            courses = activeCourses().map {
                if (it.semesterId.isBlank()) it.copy(semesterId = active.id) else it
            },
            activeSemesterId = active.id,
            settings = settings.copy(
                semesterStart = active.startDate.ifBlank { settings.semesterStart },
                periods = TimetablePeriods.normalize(settings.periods),
            ),
        )
    }
}

data class CourseOccurrence(
    val course: Course,
    val date: LocalDate,
    val startAtMillis: Long,
    val endAtMillis: Long,
) {
    fun minutesUntil(nowMillis: Long): Long = (startAtMillis - nowMillis) / 60_000L
}

/**
 * 教学周表达式的纯逻辑解析/格式化。
 *
 * 支持：
 * - 单周 / 双周 / 全周 / 每周；
 * - 1-16周、第1-16周、1~16周；
 * - 1,3,5周、第1，2，3，4周；
 * - 1-16周(单)、1-16周(双)。
 */
object TimetableWeeks {

    const val MAX_WEEK = 30

    fun looksLikeSpec(raw: String): Boolean {
        val text = raw.trim()
        if (text.isBlank()) return false
        if (text in setOf("单周", "双周", "全周", "每周", "单双周")) return true
        if (!text.contains("周")) return false
        if (text.contains("单") || text.contains("双")) return true
        val cleaned = text
            .replace("第", "")
            .replace("周", "")
            .replace("(", "")
            .replace(")", "")
            .trim()
        return cleaned.any { it.isDigit() } &&
            cleaned.all { it.isDigit() || it in ",-—~至到、，. " }
    }

    /** 返回实际周次；空列表表示每周都上。 */
    fun parse(raw: String): List<Int> {
        // 兼容“单周（单双周或指定第1，2，3，4....周）”这种把说明一起粘进来的写法：
        // 括号前已经明确写了单/双周时，以括号前的模式为准；`1-16周(单)` 仍保留括号。
        val primary = raw.trim().substringBefore('(').substringBefore('（')
        val source = if (primary.contains("单周") || primary.contains("双周")) primary else raw
        val text = source.trim()
            .replace('（', '(')
            .replace('）', ')')
            .replace("第", "")
            .replace("周", "")
        if (text.isBlank() || text.contains("全") || text.contains("每")) return emptyList()

        val hasSingle = text.contains("单") && !text.contains("双")
        val hasDouble = text.contains("双") && !text.contains("单")
        if (text.contains("单") && text.contains("双")) return emptyList()

        val weeks = sortedSetOf<Int>()
        Regex("(\\d{1,2})\\s*[-~—至到]\\s*(\\d{1,2})").findAll(text).forEach { match ->
            val first = match.groupValues[1].toIntOrNull() ?: return@forEach
            val last = match.groupValues[2].toIntOrNull() ?: return@forEach
            if (first <= last) (first..last).forEach { if (it in 1..MAX_WEEK) weeks += it }
        }
        Regex("\\d{1,2}").findAll(text).forEach { match ->
            match.value.toIntOrNull()?.takeIf { it in 1..MAX_WEEK }?.let { weeks += it }
        }

        val base = if (weeks.isEmpty()) {
            (1..MAX_WEEK).toList()
        } else {
            weeks.toList()
        }
        return when {
            hasSingle -> base.filter { it % 2 == 1 }
            hasDouble -> base.filter { it % 2 == 0 }
            else -> base
        }
    }

    fun label(weeks: List<Int>): String {
        val values = weeks.filter { it in 1..MAX_WEEK }.distinct().sorted()
        if (values.isEmpty()) return "每周"
        if (values == (1..MAX_WEEK).filter { it % 2 == 1 }) return "单周"
        if (values == (1..MAX_WEEK).filter { it % 2 == 0 }) return "双周"
        val ranges = mutableListOf<String>()
        var start = values.first()
        var prev = start
        fun flush() {
            ranges += if (start == prev) "$start" else "$start-$prev"
        }
        for (value in values.drop(1)) {
            if (value == prev + 1) {
                prev = value
            } else {
                flush()
                start = value
                prev = value
            }
        }
        flush()
        return ranges.joinToString("、") + "周"
    }
}

/**
 * 课表文本解析（v1.13「拍照 OCR + 逐行确认」共用的纯逻辑层）。
 *
 * 支持四种常见粘贴格式：
 * - `周一 08:00-09:40 高等数学 A101 张三`
 * - `周一 1-2节 高等数学 A101`
 * - `高等数学 周一 08:00-09:40 A101`
 * - v1.38 空格分隔：`高等数学2 单周 周一 第三四节 同心楼402 李可老师`
 *
 * 解析永远只产出候选；保存必须经过用户确认（UI 层保证），这里不写任何存储。
 */
object TimetableParser {

    private val dayMap = mapOf(
        "一" to 1, "二" to 2, "三" to 3, "四" to 4, "五" to 5, "六" to 6, "日" to 7, "天" to 7,
        "1" to 1, "2" to 2, "3" to 3, "4" to 4, "5" to 5, "6" to 6, "7" to 7,
    )

    /** OCR 表头/时间列很容易被误当成课名，解析时直接排除。 */
    private val nonCourseNames = setOf(
        "节次", "时间", "课程", "课程表", "课表", "星期", "周次", "教师", "老师", "教室", "地点",
        "周一", "周二", "周三", "周四", "周五", "周六", "周日", "周天",
    )

    fun parse(text: String, periods: List<TimetablePeriod> = TimetablePeriods.Default): List<Course> {
        if (text.isBlank()) return emptyList()
        val results = mutableListOf<Course>()
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        var pendingHeader: String? = null
        for (raw in lines) {
            val line = raw.replace('（', '(').replace('）', ')')
            val day = parseDay(line)
            if (day == null) {
                // 新格式的星期可能在课程名之后，且可能是数字（如 `Math 1 08:00...`）；
                // 这时整行 parseDay 识别不到，但对 token 逐个识别仍能解析。
                val spaced = parseSpaceDelimited(line, periods, pendingHeader)
                if (spaced != null) {
                    results += spaced
                    pendingHeader = null
                    continue
                }
                // 可能是“高等数学”单独一行，下一行才是时间：先存成待配标题。
                if (line.length in 2..24 && !line.any { it.isDigit() } && line !in nonCourseNames) {
                    pendingHeader = line
                }
                continue
            }
            val spaced = parseSpaceDelimited(line, periods, pendingHeader)
            if (spaced != null) {
                results += spaced
                pendingHeader = null
                continue
            }
            // “5 10:00-11:40 Math A101”里的数字星期必须先从正文剥掉，
            // 否则它会被当成课名的一部分，存成“5  Math A101”。
            val body = stripLeadingDay(line)
            val time = parseTimeRange(body, periods)
            if (time == null) continue
            // 本机 OCR 常把「课名 / 教室 / 老师 / 周次」粘成一串（中文之间没有空格）：
            // 「08:00-09:35 高等数学(上)励学楼302张老师1-16周」。先按楼宇、老师、周次
            // 从行尾拆开；拆不动再交回原来的逐字解析。
            if (pendingHeader == null) {
                parseGluedLine(body, day, time)?.let {
                    results += it
                    continue
                }
            }
            val name = parseName(body, pendingHeader) ?: continue
            pendingHeader = null
            val location = parseLocation(line)
            val teacher = parseTeacher(line)
            results += Course(
                name = name,
                teacher = teacher,
                location = location,
                dayOfWeek = day,
                startMinute = time.first,
                endMinute = time.second,
                colorIndex = abs(name.hashCode()) % 6,
                source = "paste",
            )
        }
        return results.distinctBy { "${it.dayOfWeek}-${it.startMinute}-${it.name}-${it.location}" }
    }

    /**
     * v1.38 空格分隔格式。课程名放在星期前，周次/节次/地点/老师顺序可变。
     * 老格式（星期开头）不在这里处理，继续走原有逐字解析，避免破坏 OCR 兼容。
     */
    private fun parseSpaceDelimited(
        line: String,
        periods: List<TimetablePeriod>,
        pendingHeader: String?,
    ): Course? {
        val tokens = line.split(Regex("\\s+")).map { it.trim() }.filter { it.isNotBlank() }
        if (tokens.size < 3) return null
        val dayIndex = tokens.indexOfFirst { dayOfWeek(it) != null }
        if (dayIndex < 0) return null
        val day = dayOfWeek(tokens[dayIndex]) ?: return null
        // 周次说明里也可能带“第1，2，3，4周”这类数字，优先选不带周次语义的时间 token。
        val timeCandidates = tokens.indices.filter { parseTimeRange(tokens[it], periods) != null }
        val timeIndex = timeCandidates.firstOrNull { !TimetableWeeks.looksLikeSpec(tokens[it]) }
            ?: timeCandidates.firstOrNull()
            ?: -1
        val time = timeIndex.takeIf { it >= 0 }?.let { parseTimeRange(tokens[it], periods) } ?: return null
        val weekIndex = tokens.indexOfFirst { TimetableWeeks.looksLikeSpec(it) }
        val weekSpec = weekIndex.takeIf { it >= 0 }?.let { tokens[it] }
        val beforeDay = tokens.take(dayIndex)
        if (beforeDay.isEmpty() && weekIndex < 0) return null

        val weekTokens = tokens.withIndex()
            .filter { TimetableWeeks.looksLikeSpec(it.value) }
            .map { it.index }
            .toSet()
        val metaTokens = buildSet {
            add(dayIndex)
            add(timeIndex)
            addAll(weekTokens)
        }
        val leftovers = tokens.withIndex()
            .filter { it.index !in metaTokens }
            .map { it.value }
        val nameBefore = beforeDay.filterNot { TimetableWeeks.looksLikeSpec(it) }
        val name = when {
            !pendingHeader.isNullOrBlank() && nameBefore.isEmpty() -> pendingHeader
            nameBefore.isNotEmpty() -> nameBefore.joinToString(" ").trim()
            else -> leftovers.firstOrNull { !looksLikeLocation(it) && !looksLikeTeacher(it) }
        }?.takeIf { it.length in 2..40 && it !in nonCourseNames }
            ?: return null

        val location = leftovers.firstOrNull { it != name && looksLikeLocation(it) }
            ?.take(32)
            .orEmpty()
        val teacher = leftovers.lastOrNull {
            it != name && it != location && looksLikeTeacher(it)
        }?.let { stripTeacherSuffix(it) }.orEmpty()
        val weeks = weekSpec?.let(TimetableWeeks::parse).orEmpty()

        return Course(
            name = name.replace(Regex("\\s{2,}"), " ").trim(),
            teacher = teacher.take(20),
            location = location,
            dayOfWeek = day,
            startMinute = time.first,
            endMinute = time.second,
            weeks = weeks,
            colorIndex = abs(name.hashCode()) % 6,
            source = "paste",
        )
    }

    private val weekAtTail = Regex(
        "(第?\\s*\\d{1,2}(?:\\s*[-~—至到,，、]\\s*\\d{1,2})*\\s*周(?:\\s*[（(]?\\s*[单双]\\s*[)）]?)?)\\s*$",
    )
    /** 「老师」在 OCR 里常被认成「者师 / 考师」，这里一并当老师后缀处理。 */
    private val teacherAtTail = Regex("([\\u4e00-\\u9fa5]{1,2})(?:[老考者教]师)\\s*$")
    private val buildingWord = Regex("教学楼|实验楼|综合楼|图书馆|体育馆|教室|机房|楼|馆|中心")
    private val gluedHint = Regex("[\\u4e00-\\u9fa5](?:教学楼|实验楼|综合楼|图书馆|体育馆|教室|机房|楼|馆|中心)")
    private val gluedWeekHint = Regex("[^\\s]\\d{1,2}(?:[-~—至到]\\d{1,2})*\\s*周")
    private const val COMMON_SURNAMES =
        "王李张刘陈杨黄赵吴周徐孙马朱胡郭何高林罗郑梁谢宋唐许韩冯邓曹彭曾肖田董袁潘于蒋蔡余杜叶程苏魏吕丁任沈姚卢姜崔钟谭陆汪范金石廖贾夏韦付方白邹孟熊秦邱江尹薛闫段雷侯龙史陶黎贺顾毛郝龚邵万钱严覃武戴莫孔向汤"

    private fun isChinese(ch: Char): Boolean = ch in '\u4e00'..'\u9fa5'

    /** 「楼王老师」→「王」：两位候选人里如果第一位其实是楼宇/场馆的尾巴，就丢掉它。 */
    private fun trimStructuralPrefix(raw: String): String =
        if (raw.length == 2 && raw.first() in "楼馆室心场区校院系部处") raw.drop(1) else raw

    /**
     * 本机 OCR 的中文行没有空格：「周一 08:00-09:35 高等数学(上)励学楼302张老师1-16周」。
     * 旧逻辑会把整段尾巴都当课名（长课名还会被截到 30 字）。出现粘连线索时，
     * 这里从行尾依次拆出「周次 → 老师 → 教室」，剩下的才是课名；拆不出来就返回 null 走旧逻辑。
     */
    private fun parseGluedLine(body: String, day: Int, time: Pair<Int, Int>): Course? {
        var tail = body
            .replace(Regex("\\d{1,2}[:：]\\d{2}\\s*[-~—至到]\\s*\\d{1,2}[:：]\\d{2}"), " ")
            .replace(Regex("第?\\s*\\d{1,2}\\s*[-~—至到]?\\s*\\d{0,2}\\s*节"), " ")
            .replace(Regex("\\s*[|｜]\\s*"), " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
            .trim('|', '｜', ',', '，', ';', '；', '-', '—', '·', '•', ':', '：')
            .trim()
        if (tail.length < 2) return null
        val glued = gluedHint.containsMatchIn(tail) ||
            teacherAtTail.containsMatchIn(tail) ||
            gluedWeekHint.containsMatchIn(tail) ||
            !tail.contains(' ')
        if (!glued) return null

        var rest = tail
        var weekSpec = ""
        weekAtTail.find(rest)?.let { match ->
            weekSpec = match.groupValues[1].replace(" ", "")
            rest = rest.removeRange(match.range).trim()
        }
        var teacher = ""
        teacherAtTail.find(rest)?.let { match ->
            teacher = trimStructuralPrefix(match.groupValues[1])
            rest = rest.removeRange(match.range).trim()
        }

        var location = ""
        val building = buildingWord.find(rest)
        if (building != null) {
            val keyword = building.value
            // 楼宇名一般是「XX楼」：从「楼」字往前最多取 2 个紧挨着的汉字；
            // 「中心 / 教学楼」这类名字更长，放宽到 4 个。
            val maxBack = if (keyword == "中心" || keyword == "教学楼" || keyword == "实验楼" || keyword == "综合楼") 4 else 2
            var start = building.range.first
            var taken = 0
            while (start > 0 && taken < maxBack && isChinese(rest[start - 1])) {
                start--
                taken++
            }
            val candidate = rest.substring(start).trim()
                .trim(' ', '-', '—', '|', ',', '，')
                .replace(Regex("\\s*(?:[老考者教]师)\\s*$"), "")
                .trim()
            val namePart = rest.substring(0, start).trim()
            val usable = namePart.length >= 2 &&
                candidate.length in 2..24 &&
                (candidate.any { it.isDigit() } || keyword in setOf("教学楼", "实验楼", "综合楼", "图书馆", "体育馆", "楼", "馆", "中心"))
            if (usable) {
                location = candidate
                rest = namePart
            }
        }
        if (location.isEmpty()) {
            // 没有楼宇名时再看行尾有没有粘着的教室号：「高数A101」。
            Regex("([A-Za-z]{0,2}-?\\d{3,4}|[A-Za-z]\\d{2,4})\\s*$").find(rest)?.let { match ->
                val namePart = rest.substring(0, match.range.first).trim()
                if (namePart.length >= 2) {
                    location = match.groupValues[1]
                    rest = namePart
                }
            }
        }

        var name = rest.replace(Regex("\\s{2,}"), " ").trim()
        // 「高等数学 张伟 教学楼A201」这类空格分隔的老格式：楼已经拆出来了，
        // 课名里最后一个 2~4 字中文词如果是姓氏开头，就当老师，避免混进课名。
        if (location.isNotEmpty() && name.contains(' ')) {
            val parts = name.split(' ').filter { it.isNotBlank() }
            val last = parts.lastOrNull()
            if (parts.size >= 2 && last != null && last.length in 2..4 && last.all(::isChinese) &&
                last.first() in COMMON_SURNAMES
            ) {
                teacher = last
                name = parts.dropLast(1).joinToString(" ")
            }
        }
        name = name.trim(' ', '-', '—', '|', ',', '，', '、')
        if (name.length !in 2..40 || name in nonCourseNames) return null
        val weeks = weekSpec.takeIf { it.isNotBlank() }?.let(TimetableWeeks::parse).orEmpty()
        return Course(
            name = name,
            teacher = teacher.take(20),
            location = location.take(32),
            dayOfWeek = day,
            startMinute = time.first,
            endMinute = time.second,
            weeks = weeks,
            colorIndex = abs(name.hashCode()) % 6,
            source = "paste",
        )
    }

    private fun looksLikeTeacher(raw: String): Boolean {
        val text = raw.trim()
        if (text.endsWith("老师") || text.endsWith("教师")) return true
        return text.matches(Regex("[\\u4e00-\\u9fa5]{2,4}"))
    }

    private fun stripTeacherSuffix(raw: String): String =
        raw.trim().removeSuffix("老师").removeSuffix("教师").trim()

    private fun looksLikeLocation(raw: String): Boolean {
        val text = raw.trim()
        if (text.length < 2) return false
        if (listOf("楼", "馆", "场", "教室", "机房", "中心", "室", "校区").any { text.contains(it) }) return true
        return Regex("(?i)^[A-Z]?\\d{2,4}(?:[-—]\\d{1,4})?$").matches(text) ||
            Regex("(?i)^[A-Za-z]\\d{2,4}$").matches(text)
    }

    private fun parseDay(line: String): Int? = dayOfWeek(line)

    /**
     * 去掉行首的星期标记，只留下“时间 + 课名 + 教室”。
     *
     * 中文“周五”可能出现在行首或课名之后，统一替换为空格；
     * 数字星期只在独立成列时剥掉，避免误伤“1-2节”“08:00”。
     */
    private fun stripLeadingDay(line: String): String {
        var body = Regex("(?:周|星期|礼拜)\\s*[一二三四五六日天1-7]").replace(line, " ")
        body = Regex("^\\s*[1-7](?=\\s|$|[、,，.．:：])").replace(body, " ")
        return body.trim()
    }

    /** 供 AI 识图结构化复用：把“周一/星期一/1”统一成 ISO 1..7。 */
    fun dayOfWeek(raw: String): Int? {
        val text = raw.trim()
        // “周一/星期三/礼拜天”优先；数字只在独立成列时才算星期，
        // 否则“1-2节”“08:00”里的数字会被误判成周一。
        val chinese = Regex("(?:周|星期|礼拜)\\s*([一二三四五六日天1-7])").find(text)
        if (chinese != null) return dayMap[chinese.groupValues[1]]
        val numeric = Regex("^([1-7])(?:\\s|$|[、,，.．:：])").find(text)
        return numeric?.let { dayMap[it.groupValues[1]] }
    }

    /** 供 AI 识图结构化复用：接受 HH:mm-HH:mm、1-2节、第3节、第三四节。 */
    fun parseTimeRange(
        text: String,
        periods: List<TimetablePeriod> = TimetablePeriods.Default,
    ): Pair<Int, Int>? {
        val line = text.trim().replace('：', ':')
        val clock = Regex("(\\d{1,2}):(\\d{2})\\s*[-~—至到]\\s*(\\d{1,2}):(\\d{2})").find(line)
        if (clock != null) {
            val start = clock.groupValues[1].toInt() * 60 + clock.groupValues[2].toInt()
            val end = clock.groupValues[3].toInt() * 60 + clock.groupValues[4].toInt()
            if (start in 0..1439 && end in 0..1440 && end > start) return start to end
        }
        val indices = parsePeriodIndices(line) ?: return null
        val normalized = TimetablePeriods.normalize(periods)
        val start = normalized.firstOrNull { it.index == indices.first }?.startMinute ?: return null
        val end = normalized.firstOrNull { it.index == indices.second }?.endMinute ?: return null
        return if (end > start) start to end else null
    }

    /** 解析“第三四节/第3-4节/3,4节”为节次范围。 */
    fun parsePeriodIndices(text: String): Pair<Int, Int>? {
        if (!text.contains("节") && !text.contains("第")) return null
        val line = text.replace('（', '(').replace('）', ')')
        val range = Regex("(\\d{1,2})\\s*[-~—至到]\\s*(\\d{1,2})").find(line)
        if (range != null) {
            val first = range.groupValues[1].toIntOrNull() ?: return null
            val last = range.groupValues[2].toIntOrNull() ?: return null
            if (first in 1..24 && last in first..24) return first to last
        }
        val chinese = Regex("[一二三四五六七八九十两]+").find(line)
        if (chinese != null) {
            val parsed = parseChinesePeriods(chinese.value)
            if (parsed.isNotEmpty()) return parsed.first() to parsed.last()
        }
        val single = Regex("(\\d{1,2})\\s*节").find(line)
        if (single != null) {
            val value = single.groupValues[1].toIntOrNull() ?: return null
            if (value in 1..24) return value to value
        }
        return null
    }

    private fun parseChinesePeriods(raw: String): List<Int> {
        if (raw.isBlank()) return emptyList()
        if (raw.contains("十")) {
            val before = raw.substringBefore("十").takeIf { it.isNotBlank() }?.let { chineseDigit(it.last()) } ?: 1
            val after = raw.substringAfter("十").takeIf { it.isNotBlank() }?.let { chineseDigit(it.first()) } ?: 0
            return listOf(before * 10 + after)
        }
        return raw.mapNotNull { chineseDigit(it) }
    }

    private fun chineseDigit(char: Char): Int? = when (char) {
        '一' -> 1
        '二', '两' -> 2
        '三' -> 3
        '四' -> 4
        '五' -> 5
        '六' -> 6
        '七' -> 7
        '八' -> 8
        '九' -> 9
        else -> null
    }

    /**
     * 把 HH:mm 起止时间映射回“第 3-4 节”。
     *
     * OCR / 手动导入不一定给出节次，但桌面组件需要“节数”这一栏；
     * 这里允许 12 分钟误差，覆盖 08:00–09:40、10:00–11:40 这类
     * 带课间休息的常见作息。匹配不到时返回 null，由调用方退回时间。
     */
    fun periodLabel(
        startMinute: Int,
        endMinute: Int,
        periods: List<TimetablePeriod> = TimetablePeriods.Default,
    ): String? {
        val normalized = TimetablePeriods.normalize(periods)
        val first = normalized.minByOrNull { abs(it.startMinute - startMinute) } ?: return null
        val last = normalized.minByOrNull { abs(it.endMinute - endMinute) } ?: return null
        if (abs(first.startMinute - startMinute) > 12 || abs(last.endMinute - endMinute) > 12) return null
        return if (first.index == last.index) "${first.index}节" else "${first.index}-${last.index}节"
    }

    private fun parseName(line: String, pending: String?): String? {
        if (pending != null) return pending
        val cleaned = Regex("(?:周|星期|礼拜)[一二三四五六日天1-7]").replace(line, " ")
        val withoutTime = Regex("\\d{1,2}[:：]\\d{2}\\s*[-~—至到]\\s*\\d{1,2}[:：]\\d{2}").replace(cleaned, " ")
        val withoutPeriod = Regex("第?\\s*\\d{1,2}\\s*[-~—至到]?\\s*\\d{0,2}\\s*节").replace(withoutTime, " ")
        val tokens = withoutPeriod.split(Regex("\\s{2,}|\\t|\\||,|，"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        // 第一段通常是课名；如果第一个 token 是教室/老师，退化为整行前 16 字。
        var head: String? = null
        var hadPlaceInToken = false
        for (token in tokens) {
            if (token.length !in 2..40 || token in nonCourseNames || token.startsWith("第")) continue
            val place = Regex("(?:教学楼|实验楼|综合楼|教室|机房|体育馆)[A-Za-z]?\\d{1,4}").find(token)
            // “Math A101”“物理实验 B202”这种课名后直接跟教室的写法：
            // 先把末尾教室剥掉，不能因为 token 含 3 位数字就把整段课名丢掉。
            val trailingRoom = Regex("\\s+[A-Za-z]{0,3}\\d{3,4}$").find(token)
            val core = when {
                place == null -> trailingRoom
                    ?.let { token.substring(0, it.range.first).trim() }
                    ?: token
                place.range.first <= 0 -> continue // 整个 token 就是教室，不是课名
                else -> {
                    hadPlaceInToken = true
                    token.substring(0, place.range.first).trim()
                }
            }
            if (core.length in 2..30 && !core.matches(Regex(".*\\d{3,}.*"))) {
                head = core
                break
            }
        }
        if (head == null) {
            return withoutPeriod.trim().take(30).takeIf { it.length >= 2 && it !in nonCourseNames }
        }
        // 本机 OCR 常把「课名 老师 教室」压成一行，用楼宇/教室号把课名截出来。
        val firstWord = head.substringBefore(' ').trim()
        if (firstWord.length in 2..24 && firstWord != head) {
            val rest = head.substringAfter(' ').trim()
            val looksLikePlace = hadPlaceInToken || rest.contains("楼") || rest.contains("教室") ||
                rest.contains("馆") || rest.contains("中心") ||
                Regex("(?i)[a-z]?\\d{2,4}").containsMatchIn(rest)
            if (looksLikePlace) return firstWord
        }
        return head
    }

    private fun parseLocation(line: String): String {
        // AI 识图/结构化导入用制表符分清“课名 / 教室”，末段就是原图里的教室文本。
        val tabbed = line.split('\t').map { it.trim() }
        if (tabbed.size >= 4) {
            tabbed.last().takeIf { it.length in 2..24 }?.let { return it }
        }
        val patterns = listOf(
            Regex("((?:教学楼|实验楼|综合楼|教室|机房|体育馆)[A-Za-z]?\\d{1,4}(?:[-—]\\d{1,4})?)"),
            Regex("([A-Za-z]?\\d{1,3}[-—]?\\d{0,3}\\s*(?:教学楼|教室|楼|馆|中心)[A-Za-z0-9\\-]*)"),
            Regex("([A-Za-z]\\d{2,4})"),
            Regex("((?:教|实验|综合)[一二三四五六七八九十\\d]+[A-Za-z]?\\d{2,4})"),
        )
        for (pattern in patterns) {
            val value = pattern.find(line)?.groupValues?.getOrNull(1)?.trim()
            if (!value.isNullOrBlank()) return value.take(24)
        }
        return ""
    }

    private fun parseTeacher(line: String): String {
        val match = Regex("(?:老师|教师)[:：]?\\s*([\\u4e00-\\u9fa5]{2,4})").find(line)
        return match?.groupValues?.getOrNull(1).orEmpty()
    }
}

object TimetableMath {

    /** 当前学期；旧数据没有学期时返回 null，行为与旧版一致。 */
    fun activeSemester(data: TimetableData): TimetableSemester? = data.activeSemester()

    /** 当前学期的第一周周一；没有学期配置时退回旧 settings。 */
    fun semesterStart(data: TimetableData): LocalDate? {
        val raw = data.activeSemester()?.startDate?.ifBlank { data.settings.semesterStart }
            ?: data.settings.semesterStart
        return runCatching { LocalDate.parse(raw) }.getOrNull()
    }

    /** 只返回当前学期课程；旧课程 semesterId 为空时视为当前学期。 */
    fun activeCourses(data: TimetableData): List<Course> = data.activeCourses()

    fun occurrencesOn(
        data: TimetableData,
        date: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<CourseOccurrence> {
        val semesterStart = semesterStart(data)
        val dateKey = date.toString()
        // 同课同日只保留一个有效状态，避免旧版“停课 + 换教室”并存时整节课被藏掉。
        val exceptions = TimetableExceptions.normalize(data.exceptions)
        // v1.87（F-01）：法定节假日不显示常规周课；显式调课（MOVE）仍然保留，
        // 学校若在假期安排补课，用户或课表变更解析写入的调课会照常出现。
        // 调休上班日（周末补班）不自动把周末课表换成工作日课表，避免猜错。
        val statutoryHoliday = ChinaHolidayCalendar.isStatutoryHoliday(date)
        val result = mutableListOf<CourseOccurrence>()
        for (course in activeCourses(data)) {
            val own = exceptions.filter { it.courseId == course.id }
            val movedAway = own.any {
                it.fromDate == dateKey &&
                    (it.kind == CourseException.KIND_CANCEL || it.kind == CourseException.KIND_MOVE)
            }
            val canceledOnDate = own.any {
                it.fromDate == dateKey && it.kind == CourseException.KIND_CANCEL
            }
            val targetRoom = own.lastOrNull {
                it.fromDate == dateKey && it.kind == CourseException.KIND_ROOM
            }?.newLocation.orEmpty()
            val movedHere = own.filter {
                it.kind == CourseException.KIND_MOVE &&
                    it.toDate.ifBlank { it.fromDate } == dateKey
            }
            // 目标日恰好也是这门课的正常上课日时，调进来的是补课/加课，
            // 不能因为 movedHere 非空就把当天原本那节正常课一起吞掉。
            if (!movedAway && !statutoryHoliday && course.occursOn(date, semesterStart)) {
                val room = targetRoom
                val shown = if (room.isBlank()) course else course.copy(location = room)
                result += occurrenceAt(shown, date, course.startMinute, course.endMinute, zone)
            }
            // 调课：即使目标日不是这门课原本的星期，也要出现在目标日。
            // 目标日已经明确停课时，不再把调进来的课显示出来。
            if (!canceledOnDate) movedHere.forEach { move ->
                val start = move.newStartMinute.takeIf { it in 0..1439 } ?: course.startMinute
                val end = move.newEndMinute
                    .takeIf { it in (start + 1)..1440 } ?: course.endMinute.coerceAtLeast(start + 1)
                val moved = course.copy(
                    dayOfWeek = date.dayOfWeek.value,
                    startMinute = start,
                    endMinute = end,
                    location = move.newLocation.ifBlank {
                        targetRoom.ifBlank { course.location }
                    },
                )
                result += occurrenceAt(moved, date, start, end, zone)
            }
        }
        return result
            .distinctBy { "${it.course.id}|${it.startAtMillis}|${it.endAtMillis}" }
            .sortedBy { it.startAtMillis }
    }

    private fun occurrenceAt(
        course: Course,
        date: LocalDate,
        startMinute: Int,
        endMinute: Int,
        zone: ZoneId,
    ): CourseOccurrence {
        val midnight = date.atStartOfDay(zone)
        return CourseOccurrence(
            course = course,
            date = date,
            startAtMillis = midnight.plusMinutes(startMinute.toLong()).toInstant().toEpochMilli(),
            endAtMillis = midnight.plusMinutes(endMinute.toLong()).toInstant().toEpochMilli(),
        )
    }

    fun today(data: TimetableData, nowMillis: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<CourseOccurrence> =
        occurrencesOn(data, java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate(), zone)

    /**
     * v1.94.0：next 只返回“尚未开始”的下一节课。
     * 旧版用 endAtMillis > now，导致正在上的课被当成“下一节”，
     * 既让首页/场景显示错课程，也可能让场景仲裁在课堂中生成“X 分钟后上课”。
     * 正在上的课请用 [current] 获取。
     */
    fun next(data: TimetableData, nowMillis: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): CourseOccurrence? {
        val today = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        // v1.87：春节最长 9 天假，只往后看 7 天会在假期里误报“没有课”，这里覆盖到 15 天。
        for (offset in 0..14) {
            val date = today.plusDays(offset.toLong())
            val hit = occurrencesOn(data, date, zone).firstOrNull { it.startAtMillis > nowMillis }
            if (hit != null) return hit
        }
        return null
    }

    fun current(data: TimetableData, nowMillis: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): CourseOccurrence? =
        today(data, nowMillis, zone).firstOrNull { nowMillis in it.startAtMillis until it.endAtMillis }

    fun weekOf(data: TimetableData, date: LocalDate): Int? {
        val start = semesterStart(data) ?: return null
        return java.time.temporal.ChronoUnit.WEEKS.between(start, date).toInt() + 1
    }

    /** 周视图最多展示 20 周；开学前和学期结束后都停在边界周。 */
    fun clampedWeekOf(data: TimetableData, date: LocalDate): Int =
        (weekOf(data, date) ?: 1).coerceIn(1, 20)

    /** 以学期第一周周一为锚点推算某偏移周的周一，不用“今天所在周一”倒推。 */
    fun weekMonday(data: TimetableData, date: LocalDate, weekOffset: Int): LocalDate {
        val current = clampedWeekOf(data, date)
        val displayed = (current + weekOffset).coerceIn(1, 20)
        val anchor = semesterStart(data)
            ?: date.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return anchor.plusWeeks((displayed - 1).toLong())
    }

    fun isCurrentWeek(data: TimetableData, date: LocalDate, weekOffset: Int): Boolean {
        val raw = weekOf(data, date) ?: return weekOffset == 0
        return weekOffset == 0 && raw in 1..20
    }

    fun nowMinuteOfDay(nowMillis: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Int {
        val time: LocalTime = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalTime()
        return time.hour * 60 + time.minute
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
