package com.lelv.timetable.core.timetable

import com.lelv.timetable.core.ocr.OcrLine
import com.lelv.timetable.core.ocr.OcrSnapshot
import kotlin.math.abs

/**
 * 乐律课表 · 本机识图导入（离线，图片不出手机）。
 *
 * 从乐律管家 TimetableVision 的「本机表格 OCR」兜底链路拆出，去掉所有云端 AI 调用：
 * 1. 利用 ML Kit 中文 OCR 的文字坐标，还原「星期列 × 节次行」的表格网格；
 * 2. 逐格拆分课名 / 教师 / 教室 / 教学周；
 * 3. 表格识别不到时退回整段文本正则解析（TimetableParser）。
 */
object TimetableImageRecognizer {

    data class Extraction(
        val courses: List<Course>,
        val source: String,
        val note: String = "",
    )

    fun recognize(snapshot: OcrSnapshot): Extraction? {
        val table = extractFromTable(snapshot)
        if (table != null && table.courses.isNotEmpty()) return table
        // 兜底：把整段 OCR 文本交给通用解析器（适合“周一 08:00-09:35 高等数学 励学楼302”这类文本/图片）。
        val text = snapshot.lines.joinToString("\n") { it.text }
        val parsed = TimetableParser.parse(text)
            .map { it.copy(source = "ocr_text") }
            .distinctBy { "${it.dayOfWeek}-${it.startMinute}-${it.name}-${it.location}" }
        if (parsed.isEmpty()) return null
        return Extraction(
            courses = parsed,
            source = "本机文字识别",
            note = "按文字内容解析，图片没有上传。",
        )
    }

    internal fun extractFromTable(snapshot: OcrSnapshot): Extraction? {
        val courses = parseTableCourses(snapshot.lines)
        if (courses.isEmpty()) return null
        return Extraction(
            courses = courses,
            source = "本机表格 OCR",
            note = "按文字在表格中的行列坐标还原，图片没有上传。",
        )
    }

    internal fun parseTableCourses(lines: List<OcrLine>): List<Course> {
        if (lines.size < 6) return emptyList()
        val dayHeader = Regex("^(?:周|星期|礼拜)\\s*([一二三四五六日天1-7])$")
        val headers = lines.mapNotNull { line ->
            val text = cleanCell(line.text)
            if (!dayHeader.matches(text)) return@mapNotNull null
            val day = TimetableParser.dayOfWeek(text) ?: return@mapNotNull null
            day to line
        }.groupBy({ it.first }, { it.second }).map { (day, group) ->
            DayColumn(
                day = day,
                x = group.map { centerX(it) }.average().toInt(),
                top = group.minOf { it.top },
            )
        }.sortedBy { it.x }
        if (headers.size < 2) return emptyList()
        val headerY = headers.minOf { it.top }
        val firstX = headers.first().x
        val gap = (headers.last().x - firstX).toFloat() / (headers.size - 1)
        if (gap < 40f) return emptyList()
        val leftBound = firstX - gap * 0.55f
        val rightBound = headers.last().x + gap * 0.55f

        val periodOnly = Regex("^第?\\s*(\\d{1,2})\\s*[-~—至到]\\s*(\\d{1,2})\\s*节?$")
        val rowAcc = mutableListOf<RowAcc>()
        lines.forEach { line ->
            if (line.top < headerY + 12) return@forEach
            val text = cleanCell(line.text).replace(" ", "")
            if (text.length > 24) return@forEach
            val inPeriodColumn = centerX(line) < leftBound
            // “1-16”既可能是节次也可能是教学周，只有带“节”或在左侧节次列时才当行。
            if (!text.contains("节") && !inPeriodColumn) return@forEach
            val clock = if (text.contains(":") || text.contains("：")) {
                TimetableParser.parseTimeRange(text)
            } else {
                null
            }
            val periods = periodOnly.find(text)
            val range = when {
                clock != null -> clock
                periods != null -> {
                    val first = periods.groupValues[1].toIntOrNull()
                    val last = normalizePeriod(periods.groupValues[2].toIntOrNull())
                    if (first != null && last != null) TimetableParser.parseTimeRange("$first-${last}节") else null
                }
                else -> null
            } ?: return@forEach
            val y = centerY(line)
            val existing = rowAcc.lastOrNull { abs(it.y - y) <= 70 }
            if (existing == null) {
                rowAcc += RowAcc(y, range.first, range.second, fromClock = clock != null)
            } else {
                existing.y = (existing.y * existing.count + y) / (existing.count + 1)
                existing.count += 1
                if (clock != null && !existing.fromClock) {
                    existing.start = range.first
                    existing.end = range.second
                    existing.fromClock = true
                }
            }
        }
        val rows = rowAcc.map { TimeRow(it.y, it.start, it.end) }.sortedBy { it.y }
        if (rows.size < 2) return emptyList()
        val rowGap = median(rows.zipWithNext { a, b -> b.y - a.y })
        if (rowGap <= 20) return emptyList()
        val bottomBound = rows.last().y + rowGap * 0.55f

        val cells = linkedMapOf<CellKey, MutableList<OcrLine>>()
        lines.forEach { line ->
            val text = cleanCell(line.text)
            if (text.isBlank()) return@forEach
            if (dayHeader.matches(text)) return@forEach
            if (text.contains("节") && periodOnly.matches(text.replace(" ", ""))) return@forEach
            if (text.contains(":") && TimetableParser.parseTimeRange(text) != null) return@forEach
            if (text.startsWith("注") || text.startsWith("备注") || text.startsWith("说明")) return@forEach
            val y = centerY(line)
            if (y < headerY + 15 || y > bottomBound) return@forEach
            val x = centerX(line)
            if (x < leftBound || x > rightBound) return@forEach
            val column = headers.minByOrNull { abs(it.x - x) } ?: return@forEach
            val rowIndex = rows.indices.minByOrNull { abs(rows[it].y - y) } ?: return@forEach
            if (abs(rows[rowIndex].y - y) > rowGap * 0.52f) return@forEach
            cells.getOrPut(CellKey(column.day, rowIndex)) { mutableListOf() } += line
        }

        return cells.entries.mapNotNull { (key, cellLines) ->
            parseTableCell(cellLines, key.day, rows[key.row])
        }.distinctBy { "${it.dayOfWeek}-${it.startMinute}-${it.name}-${it.location}" }
            .mapIndexed { index, course -> course.copy(colorIndex = index % 6) }
    }

    private fun parseTableCell(lines: List<OcrLine>, day: Int, row: TimeRow): Course? {
        val texts = lines.sortedBy { it.top }
            .map { cleanCell(it.text).trim('|', '｜', ' ', '·', '•') }
            .filter { it.isNotBlank() }
        var name = ""
        var teacher = ""
        var location = ""
        var weeks = emptyList<Int>()
        for (raw in texts) {
            val compact = raw.replace(" ", "")
            if (compact.isBlank()) continue
            if (isWeekLine(compact)) {
                val parsed = parseWeeksText(compact)
                if (parsed.isNotEmpty()) weeks = parsed
                continue
            }
            val (nextTeacher, nextLocation) = splitTeacherAndPlace(compact)
            if (nextTeacher.isNotBlank() || nextLocation.isNotBlank()) {
                if (teacher.isBlank()) teacher = nextTeacher
                if (location.isBlank()) location = nextLocation
                continue
            }
            when {
                name.isBlank() -> name = compact
                location.isBlank() && looksLikeRoom(compact) -> location = compact
                name.length < 12 && compact.length <= 10 && !compact.any { it.isDigit() } -> name += compact
            }
        }
        if (name.length < 2) return null
        if (name in setOf("节次", "时间", "课程", "课程表", "课表", "星期", "周次", "教师", "老师", "教室", "地点")) {
            return null
        }
        return Course(
            name = name.take(40),
            teacher = teacher.take(20),
            location = location.take(32),
            dayOfWeek = day,
            startMinute = row.start,
            endMinute = row.end,
            weeks = weeks,
            source = "ocr_table",
        )
    }

    private fun splitTeacherAndPlace(text: String): Pair<String, String> {
        val separators = listOf('·', '•', '|', '｜', '，', ',')
        val index = text.indexOfFirst { it in separators }
        if (index > 0) {
            val left = text.substring(0, index).trim('|', '｜', ' ', '·', '•')
            val right = text.substring(index + 1).trim('|', '｜', ' ', '·', '•')
            if (right.isNotBlank() && (looksLikeRoom(right) || right.contains("楼") ||
                    right.contains("馆") || right.contains("教室"))
            ) {
                val nextTeacher = if (left.matches(Regex("[\\u4e00-\\u9fa5]{2,4}|[A-Za-z .]{2,20}"))) left else ""
                return nextTeacher to right
            }
        }
        val building = Regex("(?:教学楼|实验楼|综合楼|教室|机房|体育馆|体休育馆|馆)").find(text)
        if (building != null && building.range.first in 2..4) {
            val left = text.substring(0, building.range.first)
            val right = text.substring(building.range.first)
            if (left.matches(Regex("[\\u4e00-\\u9fa5]{2,4}"))) return left to right
        }
        if (looksLikeRoom(text)) return "" to text
        return "" to ""
    }

    private fun isWeekLine(text: String): Boolean {
        if (!text.any { it.isDigit() }) return false
        if (text.any { it in "课程教语学理文" }) return false
        return Regex("^[\\d,，、\\-—~至到周()（）单双\\s]+$").matches(text)
    }

    private fun normalizePeriod(raw: Int?): Int? {
        if (raw == null) return null
        if (raw in 1..12) return raw
        val text = raw.toString()
        if (text.length < 2) return null
        val head = text.take(2).toIntOrNull() ?: return null
        return head.takeIf { it in 1..12 }
    }

    private fun median(values: List<Int>): Int {
        if (values.isEmpty()) return 0
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    private fun cleanCell(raw: String): String = raw
        .replace('\u00A0', ' ')
        .replace("（", "(")
        .replace("）", ")")
        .trim()

    private fun centerX(line: OcrLine): Int = (line.left + line.right) / 2
    private fun centerY(line: OcrLine): Int = (line.top + line.bottom) / 2

    internal fun parseWeeksText(raw: String): List<Int> {
        val text = raw.trim()
        if (text.isBlank() || text.contains("每周") || text.contains("全周")) return emptyList()
        val odd = text.contains("单") && !text.contains("双")
        val even = text.contains("双")
        val numbers = linkedSetOf<Int>()
        var rest = text
        Regex("(\\d{1,2})\\s*[-~—至到]\\s*(\\d{1,3})").findAll(text).forEach { match ->
            val first = match.groupValues[1].toIntOrNull() ?: return@forEach
            // OCR 偶尔把“1-16周”读成“1-163”，末位多出来的字符直接丢掉。
            val rawLast = match.groupValues[2].toIntOrNull() ?: return@forEach
            val last = if (rawLast > 30) rawLast.toString().dropLast(1).toIntOrNull() ?: rawLast else rawLast
            if (first in 1..30 && last in first..30) {
                for (week in first..last) {
                    if (odd && week % 2 == 0) continue
                    if (even && week % 2 == 1) continue
                    numbers.add(week)
                }
            }
            rest = rest.replace(match.value, " ")
        }
        Regex("\\d{1,2}").findAll(rest).forEach { match ->
            val week = match.value.toIntOrNull() ?: return@forEach
            if (week !in 1..30) return@forEach
            if (odd && week % 2 == 0) return@forEach
            if (even && week % 2 == 1) return@forEach
            numbers.add(week)
        }
        return numbers.sorted()
    }

    private fun looksLikeRoom(token: String): Boolean {
        val value = token.trim()
        if (value.length !in 2..32) return false
        if (Regex("^[A-Za-z]?\\d{2,4}[A-Za-z]?$").matches(value)) return true
        val hasBuilding = value.contains("楼") || value.contains("教室") ||
            value.contains("馆") || value.contains("中心")
        if (!hasBuilding) return false
        val hasNumber = value.any { it.isDigit() }
        return hasNumber || value.endsWith("楼") || value.endsWith("馆") || value.endsWith("教室")
    }

    private data class DayColumn(val day: Int, val x: Int, val top: Int)
    private data class TimeRow(val y: Int, val start: Int, val end: Int)
    private data class CellKey(val day: Int, val row: Int)
    private class RowAcc(var y: Int, var start: Int, var end: Int, var fromClock: Boolean) {
        var count: Int = 1
    }
}