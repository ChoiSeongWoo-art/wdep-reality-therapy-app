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

    /** 빠진 조건 하나와 정령이 내미는 고친 문장. fixMinutes는 오늘 할 일 칸의 시간을 줄일 때 */
    data class Step(val miss: Miss, val say: Say, val fix: String, val fixMinutes: Int? = null)

    /** 어떤 목표인지: 오늘 할 일 칸(시간은 따로 있음), 버릇 숙제(그 버릇이 나올 때가 시점), 그냥 글 */
    enum class Kind { PLAN, HABIT, FREE }

    /** 고친 문장을 만들 때 쓰는 성우 쪽 정보: 과목, 과목마다 다음에 할 범위, 다음 빈 시각 */
    data class Hint(val subjects: List<String> = emptyList(), val next: Map<String, String> = emptyMap(), val at: String = "9시")

    val OK = Say("goal.ok", "그래, 이 정도면 된다.")

    private val VAGUE = listOf("열심히", "최선", "노력", "꾸준히", "제대로", "잘", "많이", "좀", "조금", "적당히", "알아서", "어떻게든", "공부", "운동", "정리", "준비", "하기")
    private val FILLER = Regex("(열심히|최선을? ?다해서?|노력해서?|꾸준히|제대로|적당히|알아서|어떻게든|많이|좀|조금|잘) ?")
    private val SOMEDAY = Regex("언젠가|나중에|다음 ?달|내년|방학 ?때|시험 ?끝나고|여유 ?생기면|시간 ?나면|기회 ?되면|언제")
    private val HUGE = Regex("하루 ?종일|완벽하게|완벽히|전부 다|다 끝내|100 ?%|절대|항상|모든|하루도 빠짐없이|매일 [0-9]{2,} ?시간|밤새")
    private val WHO = Regex("엄마|아빠|부모님|교수님?|친구|선배|후배|걔|그 ?사람|남들?|다들|사람들")
    private val OTHERS = Regex("(엄마|아빠|부모님|교수님?|친구|선배|후배|걔|그 ?사람|남들?|다들|사람들)[이가은는]? ?.{0,12}(해 ?주면|주면|알아주|인정해|연락하면|답장하면|먼저|바뀌면|봐 ?주면)|해 ?주길|해 ?줬으면")
    private val AMOUNT = Regex("[0-9]+ ?(분|쪽|장|번|개|문제|페이지|단원|챕터|강|줄|시간)|(한|두|세|네|다섯) ?(번|개|문제|쪽|장|줄)|하나")
    private val WHEN = Regex("[0-9]+ ?시(?!간)|아침|점심|저녁|자기 ?전|일어나서|오늘|내일|바로|그 ?자리에서|나오면|때마다|할 때|끝나고|먹고")
    private val STUDY = Regex("공부|과제|복습|예습|문제|단어|강의|시험|책|읽기")

    /**
     * 좋은 목표가 될 때까지 한 번에 하나씩 같이 고친다. 빠진 게 없으면 null.
     * 정령은 따지기만 하지 않고 고친 문장(fix)을 내민다. 성우는 그대로 받거나 직접 고친다.
     */
    fun coach(goal: String, kind: Kind = Kind.FREE, hint: Hint = Hint()): Step? {
        val g = goal.trim().replace(Regex("\\s+"), " ")
        OTHERS.find(g)?.let { m ->
            val who = WHO.find(m.value)?.value ?: "남"
            val fix = when {
                Regex("연락|답장|먼저").containsMatchIn(g) -> "${who}한테 내가 먼저 한 줄 보내기"
                Regex("인정|알아주|봐 ?주").containsMatchIn(g) -> "자기 전에 오늘 내가 한 거 세 개 적기"
                else -> "${who} 일 말고 내 할 일 하나 25분 하기"
            }
            return Step(Miss.CONTROLLED, Say("goal.others",
                "${HabitCalc.eunNeun(who)} 네가 어쩔 수 없잖아. 네가 할 수 있는 걸로 바꾸자. '$fix' 어때?", mapOf("who" to who, "fix" to fix)), fix)
        }
        SOMEDAY.find(g)?.let { m ->
            val fix = tidy(g.replace(m.value, "오늘"))
            return Step(Miss.IMMEDIATE, Say("goal.someday",
                "'${m.value}'는 계속 밀려. 오늘로 당기자. '$fix'.", mapOf("when" to m.value, "fix" to fix)), fix)
        }
        HUGE.find(g)?.let { m ->
            val small = when {
                m.value.startsWith("하루") && m.value.contains("종일") -> "2시간"
                m.value.startsWith("완벽") || m.value in listOf("절대", "항상", "모든", "100%", "100 %", "하루도 빠짐없이") -> ""
                m.value == "전부 다" -> "한 단원"
                m.value == "다 끝내" -> "한 단원 끝내"
                m.value == "밤새" -> "자정까지"
                else -> "매일 1시간"
            }
            val fix = tidy(g.replace(m.value, small))
            return Step(Miss.ATTAINABLE, Say("goal.huge",
                "'${m.value}'는 첫날에 무너져. 하루에 되는 만큼으로 줄이자. '$fix'면 돼.", mapOf("big" to m.value, "fix" to fix)), fix)
        }
        val parts = g.split(Regex(",|그리고|하고 나서|이랑|\\+")).map { it.trim() }.filter { it.isNotBlank() }
        if (parts.size >= 3 || g.length > 70) {
            val fix = parts.firstOrNull()?.take(40) ?: g.take(40)
            return Step(Miss.SIMPLE, Say("goal.many", "한꺼번에 너무 많아. 제일 먼저 할 거 하나만. '$fix'부터.", mapOf("fix" to fix)), fix)
        }
        if (!AMOUNT.containsMatchIn(g)) {
            val w = words(g).firstOrNull { it in VAGUE }
            val fix = concrete(g, kind, hint)
            return Step(Miss.MEASURABLE, Say("goal.vague",
                (if (w != null) "'$w'만 있으면 했는지 안 했는지 모르잖아." else "이러면 했는지 안 했는지 모르잖아.") + " 얼마나 할지 넣자. '$fix'로 하자.",
                buildMap { if (w != null) put("word", w); put("fix", fix) }), fix)
        }
        if (kind == Kind.FREE && !WHEN.containsMatchIn(g)) {
            val fix = "오늘 ${hint.at}에 $g"
            return Step(Miss.IMMEDIATE, Say("goal.when", "언제 할 건데? 시간을 정해 두자. '$fix' 어때?", mapOf("fix" to fix)), fix)
        }
        if (kind == Kind.HABIT && !WHEN.containsMatchIn(g)) {
            val fix = "그 생각 나오면 그 자리에서 $g"
            return Step(Miss.IMMEDIATE, Say("goal.trigger", "언제 하는지가 빠졌어. 그 생각 나오는 순간으로 하자. '$fix'.", mapOf("fix" to fix)), fix)
        }
        return null
    }

    /** 막연한 목표에 범위와 양을 붙인다 */
    private fun concrete(g: String, kind: Kind, hint: Hint): String {
        var core = tidy(g.replace(FILLER, ""))
        val subj = hint.subjects.firstOrNull { core.contains(it) }
            ?: if (core.isBlank() || core.startsWith("공부") || core == "하기") hint.subjects.firstOrNull() else null
        if (kind == Kind.HABIT) return "그 생각 나오면 그 자리에서 " + (if (core.isBlank() || core in VAGUE) "반대 증거 하나 적기" else "$core 1번")
        if (subj != null) {
            val range = hint.next[subj] ?: "문제 10개 풀기"
            val rest = core.replace(subj, "").replace(Regex("공부(하기)?"), "").trim()
            return tidy("$subj $range $rest")
        }
        if (core.isBlank() || core == "공부" || core == "공부하기") return "책 10쪽 읽기"
        if (core.contains("운동")) return "저녁 먹고 20분 걷기"
        return if (STUDY.containsMatchIn(core)) "$core 문제 10개" else "$core 25분"
    }

    private fun tidy(s: String) = s.replace(Regex("\\s+"), " ").trim()

    /** 오늘 할 일 칸 하나: 과목과 시간 */
    fun plan(subject: String, minutes: Int, hint: Hint = Hint()): Step? {
        if (minutes > 180) return Step(Miss.ATTAINABLE, Say("goal.plan.long",
            "${HabitCalc.minText(minutes)}을 한 번에? 그건 못 버텨. 90분으로 줄이고 나머지는 다른 칸에 넣자.",
            mapOf("min" to minutes.toString())), subject, fixMinutes = 90)
        return coach(subject, Kind.PLAN, hint)
    }

    /** 새 약속(인생에 대한 결정)은 남한테 달린 것만 같이 고친다 */
    fun decision(d: String): Step? {
        val m = OTHERS.find(d) ?: return null
        val who = WHO.find(m.value)?.value ?: "남"
        val fix = "내 인생은 ${who}${if (HabitCalc.batchimOf(who) == true) "이" else "가"} 인정 안 해도 내가 정한다"
        return Step(Miss.CONTROLLED, Say("goal.decision.others",
            "${HabitCalc.eunNeun(who)} 네가 정할 수 있는 게 아니잖아. 네가 정하는 걸로 바꿔 봐. 예를 들면 '$fix'.", mapOf("who" to who, "fix" to fix)), fix)
    }


    private val LESS = Regex("덜|줄이|적게|최대한|되도록|자제")
    private val STOP = Regex("안 ?(보|하|켜|만지|쓰)|않기|않는다|끊|참기|금지|멀리하")
    private val NOW = Regex("오늘|지금|이번")
    private val EVERY = Regex("매일|맨날|항상|앞으로|계속")
    private val TRIGGER = Regex("[0-9]+ ?시(?!간)|하면|으면|[가-힣]면 |때|되면|오면|전에|후에|끝나고|일어나서|와서|눕기|들어가서")
    private val ACTION = Regex("꽂|두기|둔다|놓|켜|끄|덮|넣|걷|씻|눕|앉|적|읽|풀|펴|마시|맞추|잠그|나가|돌려|옮기")
    val IFTHEN_OK = Say("goal.ifthen.ok", "네가 할 수 있는 거고, 오늘 바로 되고, 했는지 확인도 돼. 이걸로 하자.")

    /**
     * 습관 잡기 4단계의 '~하면 ~한다' 계획. 정령이 한 번에 하나씩 짚고 고친 문장을 내민다.
     * 남한테 달린 것 → 덜/줄이기처럼 양이 없는 것 → 매일·안 하기처럼 큰 것 → 언제가 빠진 것 → 손으로 하는 게 없는 것.
     * at은 계획에 넣을 시각('12시'), night는 밤 습관인지, act는 기본으로 내밀 행동.
     */
    fun ifThen(goal: String, at: String = "12시", night: Boolean = true, act: String = "폰 충전기에 꽂아 두기"): Step? {
        val g = tidy(goal)
        coach(g)?.takeIf { it.miss == Miss.CONTROLLED }?.let { return it }
        val fix = "오늘 ${at}에 $act"
        LESS.find(g)?.takeIf { !AMOUNT.containsMatchIn(g) }?.let { m ->
            val w = m.value
            return Step(Miss.MEASURABLE, Say("goal.ifthen.less",
                "'$w'${if (HabitCalc.batchimOf(w) == true) "이" else "가"} 얼마야? 몇 분인지 정해. 아니면 '$fix'.", mapOf("word" to w, "fix" to fix)), fix)
        }
        if ((STOP.containsMatchIn(g) || EVERY.containsMatchIn(g)) && !NOW.containsMatchIn(g))
            return Step(Miss.ATTAINABLE, Say("goal.ifthen.big",
                if (night) "매일 밤 다 하긴 크다. 오늘 밤 하나만 해 보자. '$fix'." else "매일 다 하긴 크다. 오늘 하나만 해 보자. '$fix'.",
                mapOf("fix" to fix)), fix)
        if (STOP.containsMatchIn(g) && !ACTION.containsMatchIn(g))
            return Step(Miss.MEASURABLE, Say("goal.ifthen.stop",
                "안 하는 건 했는지 확인이 안 돼. 대신 뭘 할지로 바꾸자. '$fix'.", mapOf("fix" to fix)), fix)
        if (!TRIGGER.containsMatchIn(g)) {
            val f2 = tidy("오늘 ${at} 되면 ${g.replace(Regex("^(오늘|지금) ?"), "")}")
            return Step(Miss.IMMEDIATE, Say("goal.ifthen.when", "언제 할 건지가 빠졌어. 그 순간을 붙이자. '$f2'.", mapOf("fix" to f2)), f2)
        }
        if (!ACTION.containsMatchIn(g) && !AMOUNT.containsMatchIn(g))
            return Step(Miss.MEASURABLE, Say("goal.ifthen.vague",
                "이러면 했는지 안 했는지 모르잖아. 손으로 하는 걸로 정하자. '$fix'.", mapOf("fix" to fix)), fix)
        return null
    }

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
        "요즘 ${d.habit} ${n}번 나왔어.${if (quote != null) " '$quote' 이런 거." else ""} 일주일만 이거 하나 같이 잡자. 이 버릇 나올 때 뭐 할지 정하자.",
        buildMap { put("habit", d.habit); put("n", n.toString()); if (quote != null) put("quote", quote) })

    fun ask(h: Homework, today: LocalDate): Say {
        val day = (today.toEpochDay() - h.start.toEpochDay() + 1).toInt()
        return Say("homework.ask", "${day}일째야. '${h.plan}' 오늘 했어?", mapOf("day" to day.toString(), "plan" to h.plan))
    }

    fun answered(h: Homework, today: LocalDate): Say = if (today in h.done)
        Say("homework.done", "했네. 일주일 중에 ${h.done.size}번째. 내일도 물어볼게.", mapOf("n" to h.done.size.toString()))
    else if (today.minusDays(1) in h.missed) Say("homework.missed.firm", "어제도 못 했잖아. 오늘은 자기 전에 하자. 내가 볼게.")
    else Say("homework.missed", "못 했구나. 내일은 하자. 내가 또 물어볼게.")

    fun result(h: Homework): Say = when {
        h.done.size >= 5 -> Say("homework.end.good",
            "일주일 끝. 7번 중에 ${h.done.size}번 했잖아. 이제 ${h.habit} 나와도 네가 먼저 잡을 거야. 다음 거 가자.", mapOf("n" to h.done.size.toString()))
        h.done.size >= 2 -> Say("homework.end.some",
            "일주일 끝. 7번 중에 ${h.done.size}번. 0번은 아니잖아. 한 바퀴만 더 돌리면 붙어.", mapOf("n" to h.done.size.toString()))
        else -> Say("homework.end.low",
            "일주일 끝. ${h.done.size}번밖에 못 했네. 숙제가 너무 컸던 거야. 더 작게 다시 짜자.", mapOf("n" to h.done.size.toString()))
    }
}
