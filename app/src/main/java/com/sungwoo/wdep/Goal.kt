package com.sungwoo.wdep

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * 목표 따지기: 현실치료의 좋은 계획 조건(Wubbolding의 SAMI2C3)으로 성우가 세운 목표를 본다.
 * 화면에는 조건 이름을 내밀지 않고, 빠진 조건 하나만 정령이 툭 짚는다.
 * 출처: Wubbolding(1988), Sommers-Flanagan의 정리(johnsommersflanagan.com, 2020).
 */
object GoalCheck {
    /** 좋은 계획의 여덟 조건. 정보 버튼에서만 보여 준다. */
    val CRITERIA = listOf(
        "Simple" to "간단하게. 한 번에 하나만",
        "Attainable" to "할 수 있을 만큼만",
        "Measurable" to "했는지 안 했는지 알 수 있게",
        "Immediate" to "오늘이나 내일 바로",
        "Involved" to "혼자 말고 같이 세운다",
        "Controlled" to "남이 아니라 내가 할 수 있는 것",
        "Committed" to "할 거라고 정하고",
        "Continuous" to "매일 이어서",
    )

    enum class Miss { SIMPLE, ATTAINABLE, MEASURABLE, IMMEDIATE, CONTROLLED }
    data class Push(val miss: Miss, val say: Say)

    private val VAGUE = listOf("열심히", "최선", "노력", "꾸준히", "제대로", "잘", "많이", "좀", "조금", "적당히", "알아서", "어떻게든", "공부", "운동", "정리", "준비", "하기")
    private val SOMEDAY = Regex("언젠가|나중에|다음 ?달|내년|방학 ?때|시험 ?끝나고|여유 ?생기면|시간 ?나면|기회 ?되면|언제")
    private val HUGE = Regex("하루 ?종일|완벽|전부 다|다 끝내|100 ?%|절대|항상|모든|하루도 빠짐없이|매일 [0-9]{2,} ?시간|밤새")
    private val OTHERS = Regex("(엄마|아빠|부모님|교수님?|친구|선배|후배|걔|그 ?사람|남들?|다들|사람들)[이가은는]? ?.{0,12}(해 ?주면|주면|알아주|인정해|연락하면|답장하면|먼저|바뀌면|봐 ?주면)|해 ?주길|해 ?줬으면")
    private val CONCRETE = Regex("[0-9]+ ?(시|분|쪽|장|번|개|문제|페이지|단원|챕터)|(한|두|세|네|다섯) ?(번|개|문제|쪽|장|줄)|하나|아침|점심|저녁|자기 ?전|일어나서|오늘|내일|바로|그 ?자리에서|나오면|때마다|할 때")

    /** 오늘 할 일 칸 하나: 과목과 시간 */
    fun plan(subject: String, minutes: Int): Push? {
        val s = subject.trim()
        text(s, needMeasure = false)?.let { return it }
        return when {
            minutes > 180 -> Push(Miss.ATTAINABLE, Say("goal.plan.long",
                "${HabitCalc.minText(minutes)} 한 번에? 못 한다. 두 칸으로 나눠서 써라.", mapOf("min" to minutes.toString())))
            s.isBlank() || words(s).all { it in VAGUE } -> Push(Miss.MEASURABLE, Say("goal.plan.vague",
                "${ga(s.ifBlank { "공부" })} 뭔데. 무슨 과목 몇 쪽인지 써라.", mapOf("what" to s)))
            else -> null
        }
    }

    /** 새 약속이나 일주일 숙제처럼 글로 쓴 목표. needMeasure면 했는지 알 수 있게 쓰라고 한다. */
    fun text(goal: String, needMeasure: Boolean = true): Push? {
        val g = goal.trim()
        OTHERS.find(g)?.let { m ->
            val who = Regex("엄마|아빠|부모님|교수님?|친구|선배|후배|걔|그 ?사람|남들?|다들|사람들").find(m.value)?.value ?: "남"
            return Push(Miss.CONTROLLED, Say("goal.others",
                "${HabitCalc.eunNeun(who)} 네 맘대로 안 되거든? 네가 할 수 있는 걸로 써라.", mapOf("who" to who)))
        }
        SOMEDAY.find(g)?.let { m ->
            return Push(Miss.IMMEDIATE, Say("goal.someday",
                "'${m.value}'는 안 온다. 오늘이나 내일 할 걸로 써라.", mapOf("when" to m.value)))
        }
        HUGE.find(g)?.let { m ->
            return Push(Miss.ATTAINABLE, Say("goal.huge",
                "'${m.value}'? 그거 첫날부터 무너진다. 하루에 되는 만큼만 써라.", mapOf("big" to m.value)))
        }
        val parts = g.split(Regex(",|그리고|하고 나서|이랑|\\+")).filter { it.isNotBlank() }
        if (parts.size >= 3 || g.length > 70) return Push(Miss.SIMPLE, Say("goal.many",
            "너무 많다. 하나만 써라. 제일 먼저 할 거.", emptyMap()))
        if (needMeasure && (g.isBlank() || !CONCRETE.containsMatchIn(g))) {
            val w = words(g).firstOrNull { it in VAGUE }
            return Push(Miss.MEASURABLE, Say("goal.vague",
                if (w != null) "${ga(w)} 뭔데. 언제, 몇 번 할 건지 써라." else "했는지 안 했는지 모르겠다. 언제, 몇 번 할 건지 써라.",
                if (w != null) mapOf("word" to w) else emptyMap()))
        }
        return null
    }

    /** 새 약속(인생에 대한 결정)은 남한테 달린 것만 짚는다 */
    fun decision(d: String): Push? = text(d).takeIf { it?.miss == Miss.CONTROLLED }

    private fun ga(w: String) = "'$w'" + if (HabitCalc.batchimOf(w) == true) "이" else "가"

    private fun words(s: String) = s.split(Regex("\\s+")).map { it.trimEnd('.', '!', '?') }.filter { it.isNotBlank() }
        .map { w -> VAGUE.firstOrNull { w.startsWith(it) && w.length <= it.length + 2 } ?: w }
}

/** 일주일 숙제: 버릇 하나를 일주일 동안 같이 붙잡는다 (훈습) */
data class Homework(
    val id: Long, val start: LocalDate, val habit: String, val plan: String,
    val done: Set<LocalDate> = emptySet(), val missed: Set<LocalDate> = emptySet(), val closed: Boolean = false,
) {
    val end: LocalDate get() = start.plusDays(6)
    fun answered(d: LocalDate) = d in done || d in missed
    fun over(today: LocalDate) = today.isAfter(end)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("start", start.toString()).put("habit", habit).put("plan", plan)
        .put("done", JSONArray(done.map { it.toString() })).put("missed", JSONArray(missed.map { it.toString() })).put("closed", closed)

    companion object {
        private fun dates(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { LocalDate.parse(a!!.getString(it)) }.toSet()
        fun from(s: String?): Homework? = runCatching {
            val o = JSONObject(s ?: return null)
            Homework(o.getLong("id"), LocalDate.parse(o.getString("start")), o.optString("habit"), o.optString("plan"),
                dates(o.optJSONArray("done")), dates(o.optJSONArray("missed")), o.optBoolean("closed"))
        }.getOrNull()
    }
}

object HomeworkCalc {
    /** 최근 생각에서 제일 자주 나온 버릇. 두 번 넘게, 이틀 넘게 나와야 숙제로 권한다. */
    fun pick(thoughts: List<Thought>): Pair<Distortion, Int>? = thoughts.groupBy { it.distortion }
        .filter { (_, l) -> l.size >= 2 && l.map { it.time.toLocalDate() }.distinct().size >= 2 }
        .maxByOrNull { it.value.size }?.let { it.key to it.value.size }

    fun offer(d: Distortion, n: Int, quote: String?): Say = Say("homework.offer",
        "너 요즘 ${d.habit} ${n}번 나왔다${if (quote != null) ". '$quote' 이런 거" else ""}. 일주일만 이거 하나 잡자. 이 버릇 나오면 그 자리에서 뭐 할 건지 써라.",
        buildMap { put("habit", d.habit); put("n", n.toString()); if (quote != null) put("quote", quote) })

    fun ask(h: Homework, today: LocalDate): Say {
        val day = (today.toEpochDay() - h.start.toEpochDay() + 1).toInt()
        return Say("homework.ask", "${day}일째. '${h.plan}' 오늘 했냐?", mapOf("day" to day.toString(), "plan" to h.plan))
    }

    fun answered(h: Homework, today: LocalDate): Say = if (today in h.done)
        Say("homework.done", "봤다. 일주일 중 ${h.done.size}번째. 내일 또 물어본다.", mapOf("n" to h.done.size.toString()))
    else Say("homework.missed", "못 했으면 내일 해라. 버릇은 한 번에 안 바뀐다. 내일 또 물어본다.")

    fun result(h: Homework): Say = when {
        h.done.size >= 5 -> Say("homework.end.good",
            "일주일 끝. 7번 중 ${h.done.size}번 했다. ${h.habit} 나와도 이제 네가 먼저 잡는다. 다음 버릇 가자.", mapOf("n" to h.done.size.toString()))
        h.done.size >= 2 -> Say("homework.end.some",
            "일주일 끝. 7번 중 ${h.done.size}번. 0번 아니거든? 한 번 더 하면 더 붙는다.", mapOf("n" to h.done.size.toString()))
        else -> Say("homework.end.low",
            "일주일 끝. ${h.done.size}번밖에 못 했네. 숙제가 너무 컸던 거다. 더 작게 다시 써라.", mapOf("n" to h.done.size.toString()))
    }
}
