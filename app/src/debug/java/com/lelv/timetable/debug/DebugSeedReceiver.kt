package com.lelv.timetable.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lelv.timetable.TimetableApp
import com.lelv.timetable.core.timetable.Course
import com.lelv.timetable.core.timetable.CourseException
import com.lelv.timetable.core.timetable.TimetableData

/**
 * 仅 debug 变体的验收播种器（release 构建不含此文件）：
 * adb shell am broadcast -a com.lelv.timetable.debug.SEED -n com.lelv.timetable/.debug.DebugSeedReceiver
 *
 * 写入一份贴近真实广东财经大学计算机实验班的示例课表：
 * - 含 22 字长课名「毛泽东思想和中国特色社会主义理论体系概论」与 16 字长地点，用于验收文字不截断；
 * - 含一周单日停课（带长备注），用于验收「本周调整」完整展示备注。
 */
class DebugSeedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? TimetableApp ?: return
        val store = app.container.timetableStore
        runCatching {
            store.clear()
            val semesters = store.semesters()
            val active = store.activeSemester()
            if (active != null) {
                store.updateSemester(active.copy(name = "2026-2027 秋季学期", startDate = "2026-09-07", endDate = "2027-01-17"))
            } else {
                store.addSemester("2026-2027 秋季学期", "2026-09-07")
            }
            store.replaceCourses(sampleCourses())
            val sport = store.snapshot().courses.firstOrNull { it.name.startsWith("大学体育") }
            if (sport != null) {
                store.upsertException(
                    CourseException(
                        courseId = sport.id,
                        fromDate = "2026-12-30",
                        kind = CourseException.KIND_CANCEL,
                        note = "体育馆本周三进行场地检修与器材维护，本节《大学体育（羽毛球）》停课一次，下周恢复正常上课，请同学们互相转告。",
                        source = "debug_seed",
                        createdAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    private fun sampleCourses(): List<Course> {
        var index = 0
        fun c(
            name: String,
            day: Int,
            startH: Int,
            startM: Int,
            endH: Int,
            endM: Int,
            location: String,
            teacher: String,
            weeks: List<Int> = emptyList(),
        ) = Course(
            name = name,
            teacher = teacher,
            location = location,
            dayOfWeek = day,
            startMinute = startH * 60 + startM,
            endMinute = endH * 60 + endM,
            weeks = weeks,
            colorIndex = index++ % 6,
            source = "debug_seed",
        )

        return listOf(
            // —— 时间全部按广财佛山校区作息：1-2 节 08:30–10:00、3-4 节 10:20–11:50、
            //    5-6 节 14:00–15:30、7-8 节 15:50–17:20、9-10 节 18:30–20:00、9-11 节 18:30–21:05 ——
            // 周一
            c("高等数学（上）", 1, 8, 30, 10, 0, "励学楼(SJ1)310", "李可"),
            c("人工智能导论", 1, 10, 20, 11, 50, "同心楼502-计算机专业实验室", "李芳副教授"),
            c("大学英语Ⅱ", 1, 14, 0, 15, 30, "厚德楼 302", "李梅"),
            c("数据结构与算法分析", 1, 18, 30, 20, 0, "励学楼(SJ1)405", "张伟"),
            // 周二
            c("Web前端开发技术", 2, 8, 30, 10, 0, "同心楼406-计算机专业实验室", "陈砚雄"),
            c("毛泽东思想和中国特色社会主义理论体系概论", 2, 10, 20, 11, 50, "笃行楼101", "王敏"),
            c("计算机网络", 2, 14, 0, 15, 30, "励学楼203", "刘洋"),
            // 周三
            c("算法分析与设计", 3, 8, 30, 10, 0, "励学楼(SJ1)310", "黄元南"),
            c("大学体育（羽毛球）", 3, 10, 20, 11, 50, "体育馆", "陈教练"),
            c("数据库系统原理", 3, 14, 0, 15, 30, "实验楼 B203", "周强"),
            c("Python程序设计实验", 3, 18, 30, 21, 5, "同心楼402-计算机专业实验室", "陈砚雄"),
            // 周四
            c("操作系统原理与实践", 4, 8, 30, 10, 0, "励学楼 302", "张伟"),
            c("计算机组成原理", 4, 10, 20, 11, 50, "实验楼 C305", "王强"),
            c("创新创业基础", 4, 14, 0, 15, 30, "同心楼 201", "赵敏"),
            // 周五（本周五 2027-01-01 元旦假期，按校历停课，正好验证节假日隐藏）
            c("概率论与数理统计", 5, 8, 30, 10, 0, "励学楼 101", "吴迪"),
            c("形势与政策", 5, 10, 20, 11, 50, "厚德楼 501", "孙丽"),
            // 周六
            c("程序设计综合实践", 6, 14, 0, 16, 35, "同心楼 402-计算机专业实验室", "陈砚雄", weeks = (1..16).toList()),
        )
    }
}