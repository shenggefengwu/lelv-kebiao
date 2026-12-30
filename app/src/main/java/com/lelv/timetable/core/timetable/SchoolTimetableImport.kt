package com.lelv.timetable.core.timetable

import android.content.Context
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * 教务网站课表导入（v1.63）。
 *
 * 设计边界：
 * 1. 账号密码只在 WebView 的教务页面里提交，本模块不读取、不保存、不上传；
 * 2. 解析器是 assets 里的纯 JS，只读 DOM，不发请求；
 * 3. 本文件只负责把 JS 返回的 JSON 变成 [Course]，并给出学期/第一周周一的建议值；
 * 4. 最终写入由用户预览确认后调用，不在解析阶段碰任何存储。
 */
object SchoolTimetableImport {

    const val PARSER_ASSET = "school_timetable_parser.js"

    /** 广财教务：强智 jsxsd 学生端。校外必须先连学校 VPN。 */
    val GDUFE = SchoolPreset(
        id = "gdufe",
        schoolName = "广东财经大学",
        systemName = "强智 jsxsd · 综合教务管理系统",
        homeUrl = "http://jwxt.gdufe.edu.cn/jsxsd/",
        tableUrl = "http://jwxt.gdufe.edu.cn/jsxsd/xskb/xskb_list.do?Ves632DSdyV=NEW_XSD_PYGL",
        hosts = listOf("jwxt.gdufe.edu.cn"),
        note = "校外与手机流量需先连学校 VPN；校园 Wi-Fi 可直接访问。",
    )

    val presets: List<SchoolPreset> = listOf(GDUFE)

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val termRegex = Regex("(20\\d{2})\\s*[-—–~]\\s*(20\\d{2})\\s*学年\\s*第?\\s*([一二12])\\s*学期")
    private val compactTermRegex = Regex("(20\\d{2})\\s*[-—–]\\s*(20\\d{2})\\s*[-—–]\\s*([12])(?!\\d)")

    fun loadParserScript(context: Context): String = runCatching {
        context.assets.open(PARSER_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }.getOrElse { "" }

    /**
     * WebView.evaluateJavascript 对字符串结果会再包一层 JSON 引号；
     * 这里统一拆成原始 JSON。以 `{` / `[` 开头的直接当 JSON 用。
     */
    fun unwrapJsPayload(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text == "null") return null
        if (text.startsWith("{") || text.startsWith("[")) return text
        return runCatching {
            val element = json.parseToJsonElement(text)
            if (element is JsonPrimitive && element.isString) element.content else text
        }.getOrDefault(text)
    }

    fun parse(
        rawJsPayload: String?,
        periods: List<TimetablePeriod> = TimetablePeriods.Default,
    ): SchoolParseOutcome {
        val payload = unwrapJsPayload(rawJsPayload)
            ?: return SchoolParseOutcome.Failure("empty", "教务页面没有返回内容，可能页面还没加载完。再点一次「读取课表」试试。")
        val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull()
            ?: return SchoolParseOutcome.Failure("bad_payload", "解析器返回的格式无法识别。可以把页面停在课表页再读取一次。")

        if (root.boolean("ok") != true) {
            val code = root.string("code").ifBlank { "error" }
            val message = root.string("message").ifBlank { "没有读到课表。" }
            return SchoolParseOutcome.Failure(
                code = code,
                message = message,
                diagnostics = root.stringList("diagnostics"),
            )
        }

        val warnings = root.stringList("warnings").toMutableList()
        val rawCourses = root["courses"] as? JsonArray ?: JsonArray(emptyList())
        val mapped = mutableListOf<Course>()
        var invalid = 0
        var missingPeriod = 0

        rawCourses.forEach { element ->
            val item = element as? JsonObject ?: return@forEach
            val name = cleanName(item.string("name"))
            val day = item.int("day")
            val startPeriod = item.int("start")
            val endPeriod = item.int("end")
            if (name.isBlank() || day !in 1..7 || startPeriod <= 0 || endPeriod < startPeriod) {
                invalid++
                return@forEach
            }
            val start = periodOf(periods, startPeriod)
            val end = periodOf(periods, endPeriod)
            if (start == null || end == null || end.endMinute <= start.startMinute) {
                missingPeriod++
                return@forEach
            }
            mapped += Course(
                name = name,
                teacher = cleanMeta(item.string("teacher"), 30),
                location = cleanMeta(item.string("room"), 40),
                dayOfWeek = day,
                startMinute = start.startMinute,
                endMinute = end.endMinute,
                weeks = TimetableWeeks.parse(item.string("weeks")),
                colorIndex = abs(name.hashCode()) % 6,
                source = "jwxt",
            )
        }

        if (mapped.isEmpty()) {
            return SchoolParseOutcome.Failure(
                code = "no_courses",
                message = if (invalid + missingPeriod > 0) {
                    "读到了课程，但节次或星期无法对应到乐律的作息表。请检查设置里的节次时间，或把课表页停在「学期理论课表」再读取。"
                } else {
                    "课表页没有解析到课程。可能是本学期没有课、学分费未缴清，或页面结构改版。"
                },
                diagnostics = root.stringList("diagnostics"),
            )
        }

        if (invalid > 0) warnings += "有 $invalid 条课程缺少课名或星期，已跳过。"
        if (missingPeriod > 0) warnings += "有 $missingPeriod 条课程的节次超出当前作息表，已跳过。"

        val semester = normalizeSemesterName(root.string("semester"))
        val merged = mergeSameSlot(mapped)
        if (merged.size != mapped.size) {
            warnings += "同一格里的同一门课已合并周次（${mapped.size} → ${merged.size}）。"
        }

        return SchoolParseOutcome.Success(
            result = SchoolParseResult(
                courses = merged.sortedWith(compareBy({ it.dayOfWeek }, { it.startMinute }, { it.name })),
                semesterName = semester,
                warnings = warnings.distinct(),
                pageTitle = root.string("title"),
                pageUrl = root.string("url"),
                tableFound = root.boolean("tableFound") == true,
                rowCount = root.int("rowCount"),
            )
        )
    }

    /** 广财校历：第一学期 9 月第一个周一，第二学期 3 月第一个周一（2026-2027 即 9/7 与 3/1）。 */
    fun semesterStartFor(semesterName: String, today: LocalDate = LocalDate.now()): String {
        val full = termRegex.find(semesterName)
        val compact = compactTermRegex.find(semesterName)
        val springByName = semesterName.contains("春")
        val firstTerm = when {
            full != null -> full.groupValues[3] in setOf("一", "1")
            compact != null -> compact.groupValues[3] == "1"
            springByName -> false
            else -> true
        }
        val yearInName = Regex("(20\\d{2})").find(semesterName)?.groupValues?.get(1)?.toIntOrNull()
        val year = when {
            full != null && firstTerm -> full.groupValues[1].toIntOrNull()
            full != null -> full.groupValues[2].toIntOrNull()
            compact != null && firstTerm -> compact.groupValues[1].toIntOrNull()
            compact != null -> compact.groupValues[2].toIntOrNull()
            yearInName != null -> yearInName
            today.monthValue >= 8 -> today.year
            else -> today.year - 1
        } ?: today.year
        val month = if (firstTerm) 9 else 3
        return LocalDate.of(year, month, 1)
            .with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
            .toString()
    }

    fun normalizeSemesterName(raw: String): String {
        val text = raw.replace(Regex("\\s+"), "")
            .replace('—', '-')
            .replace('–', '-')
            .replace('~', '-')
        termRegex.find(text)?.let { match ->
            val term = if (match.groupValues[3] in setOf("一", "1")) "第一学期" else "第二学期"
            return "${match.groupValues[1]}-${match.groupValues[2]}学年$term"
        }
        compactTermRegex.find(text)?.let { match ->
            val term = if (match.groupValues[3] == "1") "第一学期" else "第二学期"
            return "${match.groupValues[1]}-${match.groupValues[2]}学年$term"
        }
        return text.take(40)
    }

    fun cleanName(raw: String): String {
        var name = raw.replace('\u00a0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        // 课程代码前缀（带数字的 6 位以上编号）不该进课表；纯英文课名如 Python 不会被误删。
        val firstToken = name.substringBefore(' ')
        if (firstToken.length >= 6 && firstToken.any { it.isDigit() } && name.length > firstToken.length + 1) {
            name = name.substring(firstToken.length).trim()
        }
        name = name.replace(Regex("^[*#·•\\-\\s]+"), "").replace(Regex("[*#\\s]+$"), "")
        return name.take(60)
    }

    private fun cleanMeta(raw: String, maxLength: Int): String =
        raw.replace('\u00a0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .removeSuffix("老师")
            .removeSuffix("教师")
            .take(maxLength)

    private fun periodOf(periods: List<TimetablePeriod>, index: Int): TimetablePeriod? =
        periods.firstOrNull { it.index == index }
            ?: TimetablePeriods.Default.firstOrNull { it.index == index }

    /**
     * 同一门课在课表里可能按不同周次拆成多块（单周/双周、前八周/后八周）。
     * Course 的存储键不含周次，这里先把周次并起来，避免写入时被去重丢掉。
     */
    private fun mergeSameSlot(courses: List<Course>): List<Course> {
        val grouped = LinkedHashMap<String, Course>()
        for (course in courses) {
            val key = "${course.dayOfWeek}|${course.startMinute}|${course.endMinute}|${course.name}|${course.location}"
            val existing = grouped[key]
            if (existing == null) {
                grouped[key] = course
            } else {
                val weeks = when {
                    existing.weeks.isEmpty() || course.weeks.isEmpty() -> emptyList()
                    else -> (existing.weeks + course.weeks).distinct().sorted()
                }
                grouped[key] = existing.copy(
                    weeks = weeks,
                    teacher = existing.teacher.ifBlank { course.teacher },
                )
            }
        }
        return grouped.values.toList()
    }

    private fun JsonObject.string(key: String): String =
        (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject.int(key: String): Int =
        (get(key) as? JsonPrimitive)?.intOrNull ?: 0

    private fun JsonObject.boolean(key: String): Boolean? =
        (get(key) as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.stringList(key: String): List<String> =
        (get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
}

data class SchoolPreset(
    val id: String,
    val schoolName: String,
    val systemName: String,
    val homeUrl: String,
    val tableUrl: String,
    val hosts: List<String>,
    val note: String,
)

data class SchoolParseResult(
    val courses: List<Course>,
    val semesterName: String,
    val warnings: List<String> = emptyList(),
    val pageTitle: String = "",
    val pageUrl: String = "",
    val tableFound: Boolean = false,
    val rowCount: Int = 0,
)

sealed interface SchoolParseOutcome {
    data class Success(val result: SchoolParseResult) : SchoolParseOutcome

    data class Failure(
        val code: String,
        val message: String,
        val diagnostics: List<String> = emptyList(),
    ) : SchoolParseOutcome
}
