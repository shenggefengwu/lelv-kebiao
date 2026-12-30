package com.lelv.timetable.core.timetable

import java.time.LocalDate
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 教务导入的 JVM 侧验收：
 * - JS 返回的 JSON 能映射成 Course（节次分钟、周次、老师/教室清洗）；
 * - 同一门课被教务按周次拆成多块时会合并；
 * - 学期名称与广财校历第一周周一推断正确；
 * - 登录页/无课表等失败码能原样传给 UI。
 */
class SchoolTimetableImportTest {

    private val payload = """
        {
          "ok": true,
          "code": "ok",
          "semester": "2026-2027学年第一学期",
          "title": "学期理论课表",
          "url": "http://jwxt.gdufe.edu.cn/jsxsd/xskb/xskb_list.do",
          "tableFound": true,
          "rowCount": 7,
          "warnings": ["有 1 行没读到节次，已按大节顺序推断。"],
          "courses": [
            {"name":"线性代数与解析几何A","teacher":"廉春波","room":"21B 502中","day":1,"start":1,"end":2,"weeks":"1-8(周)"},
            {"name":"线性代数与解析几何A","teacher":"廉春波","room":"21B 502中","day":1,"start":1,"end":2,"weeks":"9-16(周)"},
            {"name":"大学英语Ⅱ","teacher":"李梅老师","room":"厚德楼 302","day":5,"start":5,"end":6,"weeks":"1-16周(单)"},
            {"name":"SQL Server开发","teacher":"王老师","room":"实验楼 B203","day":4,"start":7,"end":8,"weeks":"2-17(周)"},
            {"name":"数据结构","teacher":"张伟","room":"实验楼 A101","day":2,"start":9,"end":10,"weeks":"1-16(周)"},
            {"name":"体育（羽毛球）","teacher":"陈教练","room":"体育馆","day":7,"start":11,"end":12,"weeks":"3-14(周)"}
          ]
        }
    """.trimIndent()

    @Test
    fun `parses payload into normalized courses`() {
        val outcome = SchoolTimetableImport.parse(payload)
        assertTrue(outcome is SchoolParseOutcome.Success)
        val result = (outcome as SchoolParseOutcome.Success).result
        assertEquals("2026-2027学年第一学期", result.semesterName)
        assertEquals(5, result.courses.size)
        assertTrue(result.tableFound)
        assertEquals(7, result.rowCount)
        assertEquals(2, result.warnings.size)
        assertTrue(result.warnings.any { it.contains("合并周次") })

        val math = result.courses.first { it.name == "线性代数与解析几何A" }
        assertEquals(1, math.dayOfWeek)
        // 默认作息 = 广财佛山校区：1-2 节 08:30–10:00。
        assertEquals(8 * 60 + 30, math.startMinute)
        assertEquals(10 * 60, math.endMinute)
        assertEquals((1..16).toList(), math.weeks)
        assertEquals("廉春波", math.teacher)
        assertEquals("21B 502中", math.location)
        assertEquals("jwxt", math.source)

        val english = result.courses.first { it.name == "大学英语Ⅱ" }
        assertEquals(5, english.dayOfWeek)
        assertEquals((1..15 step 2).toList(), english.weeks)
        assertEquals("李梅", english.teacher)

        val sql = result.courses.first { it.name == "SQL Server开发" }
        assertEquals("王", sql.teacher)
        assertEquals(4, sql.dayOfWeek)
        // 7-8 节 15:50–17:20。
        assertEquals(15 * 60 + 50, sql.startMinute)
        assertEquals(17 * 60 + 20, sql.endMinute)
    }

    @Test
    fun `merges same slot split by weeks`() {
        val outcome = SchoolTimetableImport.parse(payload) as SchoolParseOutcome.Success
        val math = outcome.result.courses.filter { it.name == "线性代数与解析几何A" }
        assertEquals(1, math.size)
        assertEquals((1..16).toList(), math[0].weeks)
    }

    @Test
    fun `keeps different classrooms and merges same classroom weeks`() {
        val realWorld = """
            {"ok":true,"code":"ok","semester":"2026-2027-1","courses":[
              {"name":"算法分析与设计","teacher":"黄元南讲师","room":"励学楼(SJ1)310","day":1,"start":1,"end":3,"weeks":"1-3,6,8,10,12,14,16(周)"},
              {"name":"算法分析与设计","teacher":"黄元南讲师","room":"同心楼402-计算机专业实验室","day":1,"start":1,"end":3,"weeks":"17(周)"},
              {"name":"算法分析与设计","teacher":"黄元南讲师","room":"同心楼402-计算机专业实验室","day":1,"start":1,"end":3,"weeks":"5,7,9,11,13,15(周)"},
              {"name":"前端开发技术","teacher":"陈砚雄讲师","room":"同心楼406-计算机专业实验室","day":1,"start":5,"end":7,"weeks":"1-16(周)"},
              {"name":"人工智能","teacher":"李芳副教授","room":"同心楼502-计算机专业实验室","day":3,"start":3,"end":4,"weeks":"6,8,10,12,14(周)"},
              {"name":"人工智能","teacher":"李芳副教授","room":"拓新楼(SS1)435","day":3,"start":3,"end":4,"weeks":"1-5,7,9,11,13,15-16(周)"}
            ]}
        """.trimIndent()

        val result = (SchoolTimetableImport.parse(realWorld) as SchoolParseOutcome.Success).result
        assertEquals(5, result.courses.size)

        val algorithm = result.courses.filter { it.name == "算法分析与设计" }
        assertEquals(2, algorithm.size)
        assertEquals(setOf("励学楼(SJ1)310", "同心楼402-计算机专业实验室"), algorithm.map { it.location }.toSet())
        assertEquals((1..3).toList() + listOf(6, 8, 10, 12, 14, 16), algorithm.first { it.location.contains("励学楼") }.weeks)
        assertEquals(listOf(5, 7, 9, 11, 13, 15, 17), algorithm.first { it.location.contains("同心楼") }.weeks)

        val frontend = result.courses.first { it.name == "前端开发技术" }
        assertEquals(14 * 60, frontend.startMinute)
        // 5-7 节：14:00 起、第 7 节 16:35 止（广财佛山校区作息）。
        assertEquals(16 * 60 + 35, frontend.endMinute)

        val ai = result.courses.filter { it.name == "人工智能" }
        assertEquals(2, ai.size)
        assertEquals(setOf("同心楼502-计算机专业实验室", "拓新楼(SS1)435"), ai.map { it.location }.toSet())
    }

    @Test
    fun `unwraps evaluateJavascript quoted payload`() {
        val quoted = JsonPrimitive(payload).toString()
        assertEquals(payload, SchoolTimetableImport.unwrapJsPayload(quoted))
        assertNull(SchoolTimetableImport.unwrapJsPayload("null"))
        assertNull(SchoolTimetableImport.unwrapJsPayload(""))
    }

    @Test
    fun `maps failures with code and message`() {
        val login = SchoolTimetableImport.parse(
            """{"ok":false,"code":"login","message":"当前还是教务登录页。"}""",
        )
        assertTrue(login is SchoolParseOutcome.Failure)
        assertEquals("login", (login as SchoolParseOutcome.Failure).code)
        assertTrue(login.message.contains("登录页"))

        val noTable = SchoolTimetableImport.parse(
            """{"ok":false,"code":"no_table","message":"没有课表表格","diagnostics":["blocks=0"]}""",
        )
        assertEquals("no_table", (noTable as SchoolParseOutcome.Failure).code)
        assertEquals(listOf("blocks=0"), noTable.diagnostics)
    }

    @Test
    fun `skips courses outside the period table`() {
        val weird = """
            {"ok":true,"code":"ok","courses":[
              {"name":"越界课","day":1,"start":13,"end":14,"weeks":"1-2(周)"},
              {"name":"正常课","day":2,"start":1,"end":2,"weeks":""}
            ]}
        """.trimIndent()
        val result = (SchoolTimetableImport.parse(weird) as SchoolParseOutcome.Success).result
        assertEquals(1, result.courses.size)
        assertEquals("正常课", result.courses[0].name)
        assertTrue(result.courses[0].weeks.isEmpty())
        assertTrue(result.warnings.any { it.contains("超出当前作息表") })
    }

    @Test
    fun `guesses GDUFE semester start monday`() {
        assertEquals("2026-09-07", SchoolTimetableImport.semesterStartFor("2026-2027学年第一学期"))
        assertEquals("2026-03-02", SchoolTimetableImport.semesterStartFor("2025-2026学年第二学期"))
        assertEquals("2027-03-01", SchoolTimetableImport.semesterStartFor("2026-2027学年第二学期"))
        assertEquals("2026-09-07", SchoolTimetableImport.semesterStartFor("2026 秋季学期"))
        assertEquals("2027-03-01", SchoolTimetableImport.semesterStartFor("2027 春季学期"))
        assertEquals("2027-03-01", SchoolTimetableImport.semesterStartFor("2026-2027-2"))
        assertEquals(
            "2026-2027学年第一学期",
            SchoolTimetableImport.normalizeSemesterName("2026-2027-1"),
        )
        assertEquals(
            "2026-2027学年第二学期",
            SchoolTimetableImport.normalizeSemesterName("2026—2027学年第二学期"),
        )
    }

    @Test
    fun `cleans course names and teacher suffix`() {
        assertEquals("数据结构", SchoolTimetableImport.cleanName("B03001-1 数据结构"))
        assertEquals("Python 程序设计", SchoolTimetableImport.cleanName("Python 程序设计"))
        assertEquals("SQL Server开发", SchoolTimetableImport.cleanName("19040172b-1 SQL Server开发"))
        assertEquals((4..18).toList(), TimetableWeeks.parse("4-18(周)"))
    }
}
