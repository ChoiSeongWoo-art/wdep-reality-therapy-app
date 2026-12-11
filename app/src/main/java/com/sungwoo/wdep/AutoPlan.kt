package com.sungwoo.wdep

import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** 공부하는 과목 하나: 마감(시험일), 분량 단위, 전체 양, 끝낸 양, 50분에 할 수 있는 양 */
data class Subject(
    val id: Long, val name: String, val deadline: LocalDate? = null,
    val unit: String = "장", val total: Int = 10, val done: Int = 0, val perBlock: Int = 1,
) {
    val left: Int get() = (total - done).coerceAtLeast(0)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("deadline", deadline?.toString() ?: "")
        .put("unit", unit).put("total", total).put("done", done).put("perBlock", perBlock)

    companion object {
        val UNITS = listOf("장", "쪽", "강", "문제")
        fun from(o: JSONObject) = Subject(
            o.getLong("id"), o.optString("name"), o.optString("deadline").takeIf { it.isNotBlank() }?.let(LocalDate::parse),
            o.optString("unit", "장"), o.optInt("total", 10), o.optInt("done"), o.optInt("perBlock", 1).coerceAtLeast(1),
        )
        fun listFrom(s: String?): List<Subject> = runCatching {
            val a = JSONArray(s ?: "[]"); (0 until a.length()).map { from(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
        fun listToJson(l: List<Subject>) = JSONArray().also { a -> l.forEach { a.put(it.toJson()) } }.toString()
    }
}

/** 매주 되풀이되는 공부 시간 한 칸. day = 1(월)..7(일) */
data class WeekSlot(val id: Long, val day: Int, val start: LocalTime, val end: LocalTime) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("day", day).put("start", start.toString()).put("end", end.toString())

    companion object {
        fun from(o: JSONObject) = WeekSlot(o.getLong("id"), o.getInt("day"), LocalTime.parse(o.getString("start")), LocalTime.parse(o.getString("end")))
        fun listFrom(s: String?): List<WeekSlot> = runCatching {
            val a = JSONArray(s ?: "[]"); (0 until a.length()).map { from(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
        fun listToJson(l: List<WeekSlot>) = JSONArray().also { a -> l.forEach { a.put(it.toJson()) } }.toString()
    }
}

/** 캘린더 일정 (수업, 약속). 이 시간에는 공부 칸을 넣지 않는다 */
data class CalEvent(val title: String, val start: LocalDateTime, val end: LocalDateTime)

/**
 * 오늘 할 일 자동으로 짜기. 요일별 공부 시간에서 캘린더 일정을 빼고, 50분 칸으로 나눈 뒤,
 * 마감이 가깝고 남은 양이 많은 과목부터 범위를 정해 넣는다. 그래서 칸마다 과목, 시간, 범위가 다 들어 있다.
 * 안드로이드 기능을 쓰지 않아서 컴퓨터에서 시험할 수 있다.
 */
object AutoPlan {
    const val BLOCK_MIN = 50
    const val BREAK_MIN = 10
    const val MIN_BLOCK = 20
    /** 요일 시간을 안 정했을 때 쓰는 저녁 시간 */
    val DEFAULT_SLOT = LocalTime.of(19, 0) to LocalTime.of(21, 0)

    data class Result(val blocks: List<PlanBlock>, val usedDefault: Boolean)

    /** 그 날 공부할 수 있는 시간 (요일 칸 − 일정) */
    fun windows(date: LocalDate, slots: List<WeekSlot>, events: List<CalEvent>): Pair<List<Pair<LocalDateTime, LocalDateTime>>, Boolean> {
        val mine = slots.filter { it.day == date.dayOfWeek.value }
        val usedDefault = slots.isEmpty()
        var free = (if (usedDefault) listOf(DEFAULT_SLOT) else mine.map { it.start to it.end })
            .map { (a, b) -> date.atTime(a) to if (b.isAfter(a)) date.atTime(b) else date.plusDays(1).atTime(b) }
        for (e in events) {
            free = free.flatMap { (a, b) ->
                if (!e.end.isAfter(a) || !e.start.isBefore(b)) listOf(a to b)
                else listOfNotNull((a to e.start).takeIf { e.start.isAfter(a) }, (e.end to b).takeIf { e.end.isBefore(b) })
            }
        }
        return free.sortedBy { it.first } to usedDefault
    }

    fun make(date: LocalDate, subjects: List<Subject>, slots: List<WeekSlot>, events: List<CalEvent>, now: LocalDateTime, idBase: Long): Result {
        val (free, usedDefault) = windows(date, slots, events)
        val pieces = free.flatMap { (a, b) ->
            val out = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
            var t = maxOf(a, now.truncatedTo(ChronoUnit.MINUTES).let { n -> if (n.minute % 10 == 0) n else n.plusMinutes((10 - n.minute % 10).toLong()) })
            while (Duration.between(t, b).toMinutes() >= MIN_BLOCK) {
                val e = minOf(t.plusMinutes(BLOCK_MIN.toLong()), b)
                out += t to e
                t = e.plusMinutes(BREAK_MIN.toLong())
            }
            out
        }
        val live = subjects.filter { it.left > 0 && (it.deadline == null || !it.deadline.isBefore(date)) }
        if (live.isEmpty() || pieces.isEmpty()) return Result(emptyList(), usedDefault)
        val urgency = live.associate { s ->
            val days = s.deadline?.let { ChronoUnit.DAYS.between(date, it).toInt() + 1 } ?: 14
            s.id to s.left.toDouble() / days.coerceAtLeast(1)
        }
        val cursor = live.associate { it.id to it.done }.toMutableMap()
        val count = live.associate { it.id to 0 }.toMutableMap()
        val blocks = mutableListOf<PlanBlock>()
        pieces.forEachIndexed { i, (a, b) ->
            val s = live.filter { (cursor[it.id] ?: 0) < it.total }.maxByOrNull { (urgency[it.id] ?: 0.0) / (1 + (count[it.id] ?: 0)) } ?: return@forEachIndexed
            val minutes = Duration.between(a, b).toMinutes().toInt()
            val from = cursor[s.id] ?: s.done
            val amt = (s.perBlock * minutes / BLOCK_MIN.toDouble()).roundToInt().coerceIn(1, s.total - from)
            blocks += PlanBlock(idBase + i, date, a.toLocalTime(), b.toLocalTime(), s.name, range(s, from, amt), s.id, amt, auto = true)
            cursor[s.id] = from + amt
            count[s.id] = (count[s.id] ?: 0) + 1
        }
        return Result(blocks, usedDefault)
    }

    /** 끝낸 양 다음부터 amt만큼: "3장 끝내기", "41~55쪽 읽기", "문제 10개 풀기" */
    fun range(s: Subject, done: Int, amt: Int): String {
        val a = done + 1; val b = done + amt
        val span = if (a == b) "$a" else "$a~$b"
        return when (s.unit) {
            "쪽" -> "${span}쪽 읽기"
            "강" -> "${span}강 듣기"
            "문제" -> "문제 ${amt}개 풀기"
            "장" -> "${span}장 끝내기"
            else -> "$amt${s.unit} 하기"
        }
    }

    /** 목표 고치기에 쓰는 과목과 다음 범위 */
    fun hint(subjects: List<Subject>, at: String = "9시"): GoalCheck.Hint {
        val live = subjects.filter { it.left > 0 }.sortedBy { it.deadline ?: LocalDate.MAX }
        return GoalCheck.Hint(live.map { it.name }, live.associate { it.name to range(it, it.done, it.perBlock) }, at)
    }

    /** 끝난 칸의 양을 과목 진도에 더한다. 지킨 칸은 다, 조금 한 칸은 한 만큼만 */
    fun settle(blocks: List<PlanBlock>, study: List<Seg>, now: LocalDateTime, subjects: List<Subject>): Pair<List<PlanBlock>, List<Subject>> {
        val changed = mutableListOf<PlanBlock>()
        val add = mutableMapOf<Long, Int>()
        for (b in blocks) {
            if (!b.auto || b.counted || b.subjectId == 0L || now.isBefore(b.to)) continue
            val r = PlannerCalc.result(b, study, now)
            val got = when (r.state) {
                PlanResult.State.DONE -> b.amount
                PlanResult.State.PARTLY -> (b.amount * r.studied / b.minutes.coerceAtLeast(1))
                else -> 0
            }
            add[b.subjectId] = (add[b.subjectId] ?: 0) + got
            changed += b.copy(counted = true)
        }
        return changed to subjects.map { s -> add[s.id]?.let { s.copy(done = (s.done + it).coerceAtMost(s.total)) } ?: s }
    }

    /** 정령이 오늘 할 일을 짜 놓고 하는 말 */
    fun madeLine(r: Result, events: List<CalEvent>): Say {
        val n = r.blocks.size
        val first = r.blocks.firstOrNull()
        val ev = if (events.isEmpty()) "" else " ${events.first().title}${if (events.size > 1) " 같은 일정" else ""} 시간은 뺐다."
        return when {
            first == null -> Say("auto.none", "오늘은 공부 칸이 안 나온다. 과목이나 시간을 먼저 넣어 줘야 내가 짜지.")
            r.usedDefault -> Say("auto.default", "공부 시간을 안 정해 놨길래 저녁 7시부터 ${n}칸 잡았다.$ev 첫 칸은 ${UsageCalc.clock(first.from)} ${first.label}.",
                mapOf("n" to "$n", "first" to first.label))
            else -> Say("auto.made", "오늘 할 일 ${n}개 짜 놨거든?$ev 첫 칸은 ${UsageCalc.clock(first.from)} ${first.label}. 바꿀 거 있으면 바꿔.",
                mapOf("n" to "$n", "first" to first.label))
        }
    }
}
