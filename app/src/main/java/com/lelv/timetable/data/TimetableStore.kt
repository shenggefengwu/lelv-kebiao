package com.lelv.timetable.data

import android.content.Context
import com.lelv.timetable.core.timetable.ClassReminderScheduler
import com.lelv.timetable.core.timetable.Course
import com.lelv.timetable.core.timetable.CourseOccurrence
import com.lelv.timetable.core.timetable.TimetableData
import com.lelv.timetable.core.timetable.TimetableMath
import com.lelv.timetable.core.timetable.TimetablePeriodMigration
import com.lelv.timetable.core.timetable.TimetablePeriods
import com.lelv.timetable.core.timetable.TimetableSemester
import com.lelv.timetable.core.timetable.TimetableSettings
import com.lelv.timetable.widget.TimetableWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * 课表仓库（v1.15 / 研究文档 v1.13；v1.38 多学期与可编辑节次）。
 *
 * 与 ReminderStore 一样落在应用私有目录并整文件加密。课表属于高隐私数据（课名 + 教室
 * + 时间足够定位到一个学生），默认不上传、不进入记忆、也不写进任何模型 prompt 的长期段。
 */
class TimetableStore(context: Context, private val scope: CoroutineScope) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val appContext = context.applicationContext
    private val file = File(context.filesDir, "timetable.json.enc")
    private val lock = Any()

    private val _data = MutableStateFlow(sanitize(loadSync()))

    /**
     * 原始数据（含全部学期）；设置页/导出来源可以读它。
     * 界面默认应使用 [activeData]，避免把别的学期课程算进本周。
     */
    val data: StateFlow<TimetableData> = _data

    /** 当前学期视图：课程已按 activeSemesterId 过滤，设置里的节次也已归一化。 */
    val activeData: StateFlow<TimetableData> = _data
        .map { it.scopedToActive() }
        .stateIn(scope, SharingStarted.Eagerly, _data.value.scopedToActive())

    private fun loadSync(): TimetableData {
        val payload = runCatching { SecureFile.read(file) }.getOrNull()
        if (payload.isNullOrBlank()) {
            val fresh = TimetableData()
            return fresh.copy(
                settings = fresh.settings.copy(
                    classLocationLinkMigrated = true,
                    gdufePeriodsMigrated = true,
                ),
            )
        }
        val loaded = runCatching {
            json.decodeFromString(TimetableData.serializer(), payload)
        }.getOrDefault(TimetableData())
        var next = if (loaded.settings.classLocationLinkMigrated) loaded
        // 乐律课表：不带定位联动，仅把旧迁移标记补上；reminderLeadMinutes 未写时由序列化默认值 30 补齐。
        else loaded.copy(settings = loaded.settings.copy(classLocationLinkMigrated = true))
        // v1.0.1：旧版通用作息一次性迁移成广财佛山校区作息（自定义过的作息与课程时间原样保留）。
        next = TimetablePeriodMigration.migrate(next)
        if (next != loaded) {
            // 迁移结果立刻落盘：避免每次冷启动都从旧文件重新推算一遍，也让标记真正生效。
            runCatching {
                SecureFile.write(file, json.encodeToString(TimetableData.serializer(), next))
            }
        }
        return next
    }

    fun snapshot(): TimetableData = _data.value.scopedToActive()

    fun courses(): List<Course> = _data.value.activeCourses()

    fun settings(): TimetableSettings = _data.value.settings

    fun semesters(): List<TimetableSemester> = _data.value.semesters

    fun activeSemester(): TimetableSemester? = _data.value.activeSemester()

    fun today(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<CourseOccurrence> =
        TimetableMath.today(_data.value, now, zone)

    fun next(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): CourseOccurrence? =
        TimetableMath.next(_data.value, now, zone)

    fun current(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): CourseOccurrence? =
        TimetableMath.current(_data.value, now, zone)

    fun weekOf(date: LocalDate = LocalDate.now()): Int? = TimetableMath.weekOf(_data.value, date)

    /** 只替换当前学期课程，保留其它学期与设置。 */
    fun replaceCourses(courses: List<Course>) {
        update { data ->
            val activeId = data.activeSemesterId
            val others = data.courses.filterNot { it.semesterId.isBlank() || it.semesterId == activeId }
            data.copy(
                courses = normalize(others + courses.map { it.copy(semesterId = activeId) }),
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    /** 逐行确认后的增量导入：同一「学期 + 星期 + 开始 + 课名 + 地点」视为重复。 */
    fun addCourses(courses: List<Course>): Int {
        val activeId = _data.value.activeSemesterId
        val existing = _data.value.courses.toMutableList()
        var added = 0

        // 教务可能把同一门课按周次拆成多块（单周/双周、前八周/后八周）。先按
        // “星期 + 起止 + 课名 + 地点”合并周次，避免下面覆盖旧数据时把同批的
        // 另一段周次当成重复或覆盖掉。
        val incoming = linkedMapOf<String, Course>()
        for (course in courses) {
            val key = "${course.dayOfWeek}|${course.startMinute}|${course.endMinute}|${course.name}|${course.location}"
            val old = incoming[key]
            if (old == null) {
                incoming[key] = course
            } else {
                val weeks = when {
                    old.weeks.isEmpty() || course.weeks.isEmpty() -> emptyList()
                    else -> (old.weeks + course.weeks).distinct().sorted()
                }
                incoming[key] = old.copy(
                    weeks = weeks,
                    teacher = old.teacher.ifBlank { course.teacher },
                )
            }
        }

        for (course in incoming.values) {
            val scoped = course.copy(semesterId = activeId)
            val sameScope = existing.filter {
                it.semesterId == activeId && it.dayOfWeek == scoped.dayOfWeek
            }
            val exact = sameScope.any {
                it.startMinute == scoped.startMinute &&
                    it.endMinute == scoped.endMinute &&
                    it.name == scoped.name &&
                    it.location == scoped.location &&
                    it.weeks == scoped.weeks
            }
            if (exact) continue

            // 旧版导入会把三节连上的课拆成 1-2 和 3-4 两条；新版再次导入时，
            // 同课名、同教室、时间重叠的旧条目应被新条目替换，而不是并排留下。
            val overlapping = sameScope.filter {
                it.name == scoped.name &&
                    it.location == scoped.location &&
                    it.startMinute < scoped.endMinute &&
                    scoped.startMinute < it.endMinute
            }
            if (overlapping.isNotEmpty()) existing.removeAll(overlapping.toSet())
            existing += scoped
            added++
        }
        if (added > 0) {
            update { it.copy(courses = normalize(existing), updatedAt = System.currentTimeMillis()) }
        }
        return added
    }

    fun upsert(course: Course) {
        val activeId = _data.value.activeSemesterId
        val scoped = course.copy(semesterId = course.semesterId.ifBlank { activeId })
        val list = _data.value.courses.toMutableList()
        val index = list.indexOfFirst { it.id == scoped.id }
        if (index >= 0) list[index] = scoped else list += scoped
        update { it.copy(courses = normalize(list), updatedAt = System.currentTimeMillis()) }
    }

    fun delete(id: String) {
        update { data ->
            data.copy(
                courses = data.courses.filterNot { it.id == id },
                exceptions = data.exceptions.filterNot { it.courseId == id },
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    /** v1.83：当前学期的单日课表例外。 */
    fun exceptions(): List<com.lelv.timetable.core.timetable.CourseException> =
        _data.value.exceptions

    /** 写入一条单日停课/换教室/调课；同一课程同一天只保留最新一条。 */
    fun upsertException(exception: com.lelv.timetable.core.timetable.CourseException): Boolean {
        if (_data.value.courses.none { it.id == exception.courseId }) return false
        if (runCatching { java.time.LocalDate.parse(exception.fromDate) }.getOrNull() == null) return false
        if (exception.kind == com.lelv.timetable.core.timetable.CourseException.KIND_MOVE &&
            runCatching { java.time.LocalDate.parse(exception.toDate) }.getOrNull() == null
        ) {
            return false
        }
        if (exception.kind == com.lelv.timetable.core.timetable.CourseException.KIND_ROOM &&
            exception.newLocation.isBlank()
        ) {
            return false
        }
        val stamped = exception.copy(createdAt = if (exception.createdAt > 0L) exception.createdAt else System.currentTimeMillis())
        update { data ->
            data.copy(
                // 同课同日只能有一个状态：先停课、后换教室时，旧的停课必须被替换掉，
                // 否则 occurrencesOn 会一直把当天整节课藏起来。
                exceptions = com.lelv.timetable.core.timetable.TimetableExceptions.upsert(
                    data.exceptions,
                    stamped,
                ),
                updatedAt = System.currentTimeMillis(),
            )
        }
        return true
    }

    fun applyCourseChange(draft: com.lelv.timetable.core.timetable.CourseChangeDraft): Boolean {
        val exception = com.lelv.timetable.core.timetable.CourseException(
            courseId = draft.courseId,
            fromDate = draft.fromDate,
            kind = draft.kind,
            toDate = draft.toDate,
            newStartMinute = draft.newStartMinute,
            newEndMinute = draft.newEndMinute,
            newLocation = draft.newLocation,
            note = draft.note,
            source = "notification",
        )
        return upsertException(exception)
    }

    fun deleteException(id: String) {
        update { data ->
            data.copy(
                exceptions = data.exceptions.filterNot { it.id == id },
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    fun updateSettings(settings: TimetableSettings) {
        update { it.copy(settings = settings, updatedAt = System.currentTimeMillis()) }
    }

    /** 切换学期；ID 不存在时保持当前学期。 */
    fun switchSemester(id: String) {
        if (_data.value.semesters.none { it.id == id }) return
        update { it.copy(activeSemesterId = id, updatedAt = System.currentTimeMillis()) }
    }

    /** 新建学期并立即切过去；同名且同起始日时复用已有学期，避免重复。 */
    fun addSemester(name: String, startDate: String, endDate: String = ""): String {
        val fallback = defaultSemester(_data.value.settings)
        val cleanName = name.trim().ifBlank { fallback.name }
        val cleanStart = startDate.trim().ifBlank { fallback.startDate }
        val existing = _data.value.semesters.firstOrNull {
            it.name == cleanName && it.startDate == cleanStart
        }
        if (existing != null) {
            switchSemester(existing.id)
            return existing.id
        }
        val semester = TimetableSemester(
            name = cleanName,
            startDate = cleanStart,
            endDate = endDate.trim(),
        )
        update {
            it.copy(
                semesters = it.semesters + semester,
                activeSemesterId = semester.id,
                updatedAt = System.currentTimeMillis(),
            )
        }
        return semester.id
    }

    fun updateSemester(semester: TimetableSemester) {
        update { data ->
            data.copy(
                semesters = data.semesters.map { if (it.id == semester.id) semester else it },
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    fun clear() {
        val activeId = _data.value.activeSemesterId
        update {
            it.copy(
                courses = it.courses.filterNot { course -> course.semesterId.isBlank() || course.semesterId == activeId },
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    /**
     * 旧数据迁移：没有学期时创建默认学期，没有 semesterId 的课程归入当前学期。
     * 该函数是幂等的，每次写入前执行一次，防止外部构造的数据把课程丢到空白学期。
     */
    private fun sanitize(raw: TimetableData): TimetableData {
        // v1.0.1：任何写入前都先做一次幂等的广财作息迁移（标记为 true 后此步是空操作）。
        val input = TimetablePeriodMigration.migrate(raw)
        val semesters = input.semesters
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
            .ifEmpty { listOf(defaultSemester(input.settings)) }
        val activeId = input.activeSemesterId
            .takeIf { id -> semesters.any { it.id == id } }
            ?: semesters.first().id
        val active = semesters.first { it.id == activeId }
        val courses = normalize(
            input.courses.map { course ->
                if (course.semesterId.isBlank()) course.copy(semesterId = activeId) else course
            },
        )
        val courseIds = courses.map { it.id }.toSet()
        return input.copy(
            courses = courses,
            // 删课/换学期后遗留的例外要清掉；同课同日的重复状态在这里归一化。
            exceptions = com.lelv.timetable.core.timetable.TimetableExceptions
                .normalize(input.exceptions)
                .filter { it.courseId in courseIds }
                .take(MAX_EXCEPTIONS),
            settings = input.settings.copy(
                periods = TimetablePeriods.normalize(input.settings.periods),
                semesterStart = active.startDate.ifBlank { input.settings.semesterStart },
                reminderLeadMinutes = input.settings.reminderLeadMinutes.coerceIn(5, 30),
            ),
            semesters = semesters,
            activeSemesterId = activeId,
        )
    }

    private fun normalize(courses: List<Course>): List<Course> = courses
        .filter { it.name.isNotBlank() && it.dayOfWeek in 1..7 && it.endMinute > it.startMinute }
        .distinctBy { "${it.semesterId}-${it.dayOfWeek}-${it.startMinute}-${it.name}-${it.location}" }
        .sortedWith(compareBy({ it.semesterId }, { it.dayOfWeek }, { it.startMinute }))
        .take(MAX_COURSES)

    private fun update(transform: (TimetableData) -> TimetableData) {
        synchronized(lock) {
            val next = sanitize(transform(_data.value))
            _data.value = next
            val scoped = next.scopedToActive()
            // 课表变化后立刻刷新自适应桌面卡片，并重排下一节课的提醒闹钟：
            // 改名 / 换教室 / 停课 / 调课 / 改节次时间都会马上反映，不必等兜底刷新。
            runCatching { TimetableWidgetProvider.refreshAll(appContext) }
            runCatching { ClassReminderScheduler.reschedule(appContext, scoped) }
            scope.launch(Dispatchers.IO) {
                runCatching {
                    SecureFile.write(file, json.encodeToString(TimetableData.serializer(), next))
                }
            }
        }
    }

    private fun defaultSemester(settings: TimetableSettings): TimetableSemester {
        val start = settings.semesterStart
            .takeIf { it.isNotBlank() }
            ?: defaultSemesterStart(LocalDate.now()).toString()
        return TimetableSemester(
            name = defaultSemesterName(LocalDate.now()),
            startDate = start,
        )
    }

    private fun defaultSemesterStart(today: LocalDate): LocalDate {
        val (year, month) = if (today.monthValue >= 8) {
            today.year to 9
        } else {
            today.year to 2
        }
        return LocalDate.of(year, month, 1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
    }

    private fun defaultSemesterName(today: LocalDate): String =
        if (today.monthValue >= 8) "${today.year} 秋季学期" else "${today.year} 春季学期"

    private companion object {
        const val MAX_COURSES = 240
        const val MAX_EXCEPTIONS = 600
    }
}
