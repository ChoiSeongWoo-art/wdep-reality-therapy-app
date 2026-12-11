package com.sungwoo.wdep

import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** 스터디 플래너의 공부 계획 한 칸. 끝이 시작보다 이르면 다음 날 새벽까지 이어진다 */
data class PlanBlock(
    val id: Long, val date: LocalDate, val start: LocalTime, val end: LocalTime, val subject: String,
    val task: String = "",        // 이번 칸에 할 범위 (예: "3장 끝내기", "41~55쪽 읽기")
    val subjectId: Long = 0,      // 과목 목록의 과목 (자동으로 짠 칸)
    val amount: Int = 0,          // 이번 칸에 할 양 (과목 단위로)
    val auto: Boolean = false,    // 플래너가 알아서 짠 칸
    val counted: Boolean = false, // 지킨 양을 과목 진도에 더했음
) {
    /** 화면과 정령 말에 쓰는 이름: "통계 3장 끝내기" */
    val label: String get() = listOf(subject, task).filter { it.isNotBlank() }.joinToString(" ")
    val from: LocalDateTime get() = date.atTime(start)
    val to: LocalDateTime get() = if (end.isAfter(start)) date.atTime(end) else date.plusDays(1).atTime(end)
    val minutes: Int get() = Duration.between(from, to).toMinutes().toInt()

    fun toJson(): JSONObject = JSONObject().put("id", id).put("date", date.toString())
        .put("start", start.toString()).put("end", end.toString()).put("subject", subject)
        .put("task", task).put("subjectId", subjectId).put("amount", amount).put("auto", auto).put("counted", counted)

    companion object {
        fun from(o: JSONObject) = PlanBlock(
            o.getLong("id"), LocalDate.parse(o.getString("date")),
            LocalTime.parse(o.getString("start")), LocalTime.parse(o.getString("end")), o.optString("subject"),
            o.optString("task"), o.optLong("subjectId"), o.optInt("amount"), o.optBoolean("auto"), o.optBoolean("counted"),
        )
    }
}

/** 계획 한 칸을 얼마나 지켰는지 */
data class PlanResult(val block: PlanBlock, val studied: Int, val state: State) {
    enum class State { UPCOMING, NOW, DONE, PARTLY, MISSED }
}

/** 플래너 계산. 안드로이드 기능을 쓰지 않아서 컴퓨터에서 시험할 수 있다 */
object PlannerCalc {
    /** 계획 시간의 이만큼 넘게 공부하면 '지켰음' */
    const val DONE_RATIO = 0.7
    /** 공부 계획 시간에 다른 앱을 이만큼 쓰면 정령이 나타난다 */
    const val NUDGE_MIN = 10
    /** 공부 계획 시간에는 정령이 다시 나타나기까지 이만큼만 기다린다 */
    const val COOLDOWN_MIN = 15L

    /** 그 시간 안에 겹치는 공부 시간 (분) */
    fun studiedIn(b: PlanBlock, study: List<Seg>, now: LocalDateTime): Int {
        val end = minOf(b.to, now)
        return study.sumOf { s ->
            val a = maxOf(s.start, b.from); val e = minOf(s.end, end)
            if (e.isAfter(a)) Duration.between(a, e).toMinutes().toInt() else 0
        }.coerceAtMost(b.minutes)
    }

    fun result(b: PlanBlock, study: List<Seg>, now: LocalDateTime): PlanResult {
        val m = studiedIn(b, study, now)
        val state = when {
            now.isBefore(b.from) -> PlanResult.State.UPCOMING
            now.isBefore(b.to) -> PlanResult.State.NOW
            m >= b.minutes * DONE_RATIO -> PlanResult.State.DONE
            m >= 10 -> PlanResult.State.PARTLY
            else -> PlanResult.State.MISSED
        }
        return PlanResult(b, m, state)
    }

    /** "통계" → "통계 공부", "통계 과제"처럼 이미 할 일이 붙어 있으면 그대로 */
    fun studyWord(subject: String): String =
        if (listOf("공부", "과제", "보고서", "복습", "예습", "숙제", "단어", "문제", "강의", "발표", "시험").any { subject.trim().endsWith(it) }) subject.trim()
        else "${subject.trim()} 공부"

    /** 지금 공부하기로 한 계획 */
    fun current(blocks: List<PlanBlock>, now: LocalDateTime): PlanBlock? =
        blocks.firstOrNull { !now.isBefore(it.from) && now.isBefore(it.to) }

    /** 할 일 이름을 시키는 말로: '통계 3장 끝내기' → '통계 3장 끝내' */
    fun order(label: String, subject: String): String {
        val l = label.trim()
        val ends = listOf("끝내기" to "끝내", "하기" to "해", "읽기" to "읽어", "풀기" to "풀어", "보기" to "봐",
            "쓰기" to "써", "외우기" to "외워", "듣기" to "들어", "적기" to "적어", "고치기" to "고쳐")
        ends.firstOrNull { l.endsWith(it.first) }?.let { (a, b) -> return l.removeSuffix(a) + b }
        return "${studyWord(subject.ifBlank { l.ifBlank { "공부" } })} 해"
    }

    /**
     * 공부하기로 한 시간에 다른 앱을 오래 볼 때 정령이 하는 말.
     * again: 이 칸에서 앞서 이미 말한 횟수. 한 번 넘어갔는데 또 그러면 단호하게 한 줄로 끝낸다.
     */
    fun nudge(now: LocalDateTime, b: PlanBlock, app: String, minutesNow: Int, studiedSoFar: Int, doneBlocksToday: Int,
              again: Int = 0): List<Say> {
        val left = Duration.between(now, b.to).toMinutes().toInt().coerceAtLeast(1)
        val span = "${UsageCalc.clock(b.from)}부터 ${UsageCalc.clock(b.to)}까지"
        val subject = b.subject.ifBlank { "공부" }
        val v = mapOf("subject" to subject, "span" to span, "app" to app, "min" to "$minutesNow")
        if (again > 0) {
            val task = order(b.label, b.subject)
            return listOf(
                if (minutesNow >= 30) Say("plan.firm.phone", "오빠, 폰 이리 줘. 30분 뒤에 돌려줄게. 그동안 $task.", v + ("task" to task))
                else Say("plan.firm.excuse", "변명은 나중에 들을게. 지금 책 펴. 10분만 하고 얘기해.", v)
            )
        }
        val out = mutableListOf(
            Say("plan.open", "지금 ${studyWord(subject)} 시간이잖아. $app ${minutesNow}분째야.", v),
        )
        out += when {
            studiedSoFar >= 10 -> Say("plan.started", "벌써 ${HabitCalc.minText(studiedSoFar)} 해 놨는데 여기서 끊기면 아깝지.",
                v + ("studied" to HabitCalc.minText(studiedSoFar)))
            doneBlocksToday > 0 -> Say("plan.kept", "오늘 ${doneBlocksToday}개 지켰잖아. 이것도 지키자.", v + ("done" to "$doneBlocksToday"))
            else -> Say("plan.notyet", "아직 시작 전이네. 지금 하면 ${HabitCalc.minText(left)} 남아.", v + ("left" to HabitCalc.minText(left)))
        }
        out += Say("plan.go", "폰 엎어 놓고 책 펴. 시작은 내가 눌러 줄게.", v)
        return out
    }
}
