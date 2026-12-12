package com.sungwoo.wdep

import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 무대: 정령이 한 번에 한마디씩 한다. 그 한마디에 맞는 대답 버튼이 붙는다.
 * 생각 따지기, 일주일 숙제, 새 약속, 밥 인증, 오늘 할 일이 카드가 아니라 정령 말 속에서 차례로 나온다.
 * 안드로이드 기능을 쓰지 않아서 컴퓨터에서 시험할 수 있다.
 */
enum class BeatKind {
    LINE, MEAL, STUDY_OPEN, PLAN_NOW, PLAN_NONE, COACH,
    EXP_ASK, EXP_HOW, EXP_OFFER, HW_ASK, HW_END, HW_OFFER,
    SCRIPT_GUESS, SCRIPT_OWN, SCRIPT_DECIDE, TALK, END,
    FOCUS_START, FOCUS_THOUGHT, FOCUS_REWORK, FOCUS_PLAN, FOCUS_CHECK, FOCUS_THINK,
    // 드니스
    DIAG, CARD, MINI, CAUSE, FACT, LESSON, LESSON_EXP, UNLOCK, EVENING, SAFE_LOW,
}

/** 일요일 수업에 쓰는 이번 주 기록 */
data class LessonInfo(val n: Int, val best: Int?, val avg: Double?, val act: String)

/** 정령의 한마디. acts가 비어 있으면 '알았어'로 넘어간다. */
data class Beat(
    val kind: BeatKind, val say: Say, val acts: List<String> = emptyList(),
    val meal: MealKind? = null, val exp: Experiment? = null, val plan: Cbt.Plan? = null,
    val habit: Distortion? = null, val block: PlanBlock? = null,
    val q: Denis.Q? = null,
)

data class StageInput(
    val now: LocalDateTime,
    val today: LocalDate,
    val dayLines: List<Say>,
    val meal: MealKind? = null,
    val mealAgain: Boolean = false,
    val studyOpen: LocalDateTime? = null,
    val planNow: PlanBlock? = null,
    val plansToday: Int = 0,
    val nextPlan: PlanBlock? = null,
    val made: Say? = null,
    val hasSubjects: Boolean = true,
    val experiments: List<Experiment> = emptyList(),
    val expPlan: Cbt.Plan? = null,
    val homework: Homework? = null,
    val read: CbtRead? = null,
    val script: Script = Script(),
    val missed: PlanBlock? = null,     // 어제 하기로 하고 안 한 칸
    val firstToday: PlanBlock? = null, // 오늘 첫 칸
    val focus: Focus? = null,          // 지금 잡는 습관
    val focusGuess: Trigger? = null,   // 아직 안 정했을 때 기록에서 눈에 띄는 것
    val focusQuote: String? = null,    // 그 시간 앞에 적은 글에서 따온 생각
    val withFocus: Boolean = true,
    val lowMood: Boolean = false,          // 2주 동안 기분 점수가 계속 낮음
    val reveal: Denis.Reveal? = null,      // 오늘 열 숨은 분석, 또는 미룸
    val lesson: LessonInfo? = null,        // 일요일 수업
    val evening: Boolean = false,          // 저녁 마무리 물을 때
)

/** 지난 얘기에 남는 정령의 말 한 줄 */
data class SpokenLine(val time: LocalDateTime, val key: String, val text: String) {
    fun toJson(): JSONObject = JSONObject().put("t", time.withNano(0).toString()).put("k", key).put("x", text)

    companion object {
        fun listFrom(s: String?): List<SpokenLine> = runCatching {
            val a = JSONArray(s ?: "[]")
            (0 until a.length()).map { a.getJSONObject(it) }.map { SpokenLine(LocalDateTime.parse(it.getString("t")), it.optString("k"), it.optString("x")) }
        }.getOrDefault(emptyList())
        fun listToJson(l: List<SpokenLine>) = JSONArray().also { a -> l.forEach { a.put(it.toJson()) } }.toString()
    }
}

object StageCalc {
    fun beats(i: StageInput): List<Beat> {
        val out = mutableListOf<Beat>()
        val lines = i.dayLines
        // 1. 첫마디, 2. 밥
        lines.firstOrNull()?.let { out += Beat(BeatKind.LINE, it) }
        i.meal?.let { out += Beat(BeatKind.MEAL, MealCalc.line(it, i.mealAgain),
            if (i.mealAgain) listOf("사진 찍기", "먹고 올게") else listOf("사진 찍기", "이따가"), meal = it) }
        // 안전: 2주째 기분이 낮으면 드니스 말투 없이 상담 안내부터
        if (i.lowMood) out += Beat(BeatKind.SAFE_LOW, Safety.LOW, listOf("상담 안내 보기", "알았어"))
        // 3. 습관 하나 잡기 (드니스 순서: 어제 확인 → 원인 → 진단 → 카드 → 2분 버전 → 오늘 카드)
        if (i.withFocus) out += focusBeats(i.focus, i.focusGuess, i.focusQuote, i.today)
        // 4. 하루 얘기는 한 번에 하나씩, 두 마디까지만
        lines.drop(1).take(2).forEach { out += Beat(BeatKind.LINE, it) }

        // 전에 약속한 실험·숙제는 답만 받는다 (새로 권하지는 않음)
        Cbt.pending(i.experiments, i.today)?.let { e ->
            out += Beat(BeatKind.EXP_ASK, expAsk(e, i.today), listOf("했어", "못 했어"), exp = e)
        }
        val hw = i.homework?.takeIf { !it.closed }
        if (hw != null) {
            if (hw.over(i.today)) out += Beat(BeatKind.HW_END, HomeworkCalc.result(hw), listOf("다음 버릇 잡기"))
            else if (!hw.answered(i.today)) out += Beat(BeatKind.HW_ASK, HomeworkCalc.ask(hw, i.today), listOf("했어", "못 했어"))
        }
        // 5. 오늘 할 일
        i.missed?.let { out += Beat(BeatKind.LINE, missedLine(it, i.firstToday)) }
        when {
            i.studyOpen != null -> {
                val m = Duration.between(i.studyOpen, i.now).toMinutes().toInt().coerceAtLeast(0)
                out += Beat(BeatKind.STUDY_OPEN, Say("stage.study.open", "공부 중이네. ${HabitCalc.minText(m)}째야. 끝나면 눌러.",
                    mapOf("min" to m.toString())), listOf("다 했어"))
            }
            i.planNow != null -> out += Beat(BeatKind.PLAN_NOW,
                Say("stage.plan.now", "지금 ${i.planNow.label.ifBlank { "공부" }} 할 시간이야. 폰 엎어 놓고 시작하자.",
                    mapOf("plan" to i.planNow.label)), listOf("시작"), block = i.planNow)
            !i.hasSubjects && i.plansToday == 0 -> out += Beat(BeatKind.PLAN_NONE,
                Say("stage.plan.nosubject", "과목부터 넣어 줘. 시험 날이랑 범위 알려 주면 오늘 할 일은 내가 짤게."), listOf("과목 넣기"))
            i.made != null -> out += Beat(BeatKind.LINE, i.made)
            i.nextPlan != null -> out += Beat(BeatKind.LINE, Say("stage.plan.next",
                "다음은 ${UsageCalc.clock(i.nextPlan.from)} ${i.nextPlan.label}. 그 전에 딴 데 빠지지 말고.", mapOf("plan" to i.nextPlan.label)))
        }
        val active = i.experiments.firstOrNull { it.date == i.today && it.done == null }
        if (active != null) out += Beat(BeatKind.LINE, Say("stage.exp.active", "오늘 '${active.task}' 하기로 했지? 내일 물어볼게.", mapOf("task" to active.task)))

        // 6. 숨은 분석 (하루 하나) 또는 취침 시간 넘겨서 하루 미룸
        when (val r = i.reveal) {
            is Denis.Reveal.Open -> out += r.lines.mapIndexed { n, x ->
                if (n == r.lines.lastIndex) Beat(BeatKind.UNLOCK, x, listOf("알았어")) else Beat(BeatKind.LINE, x) }
            is Denis.Reveal.Delay -> out += Beat(BeatKind.LINE, r.say)
            null -> {}
        }
        // 7. 일요일 수업
        i.lesson?.let { l ->
            if (l.n >= 2 && l.best != null) out += Beat(BeatKind.LESSON, Denis.lessonOpen(l.n), Denis.GROUPS)
            else {
                out += Beat(BeatKind.LINE, Denis.lessonOpen(0))
                out += Beat(BeatKind.LINE, Denis.lessonFind(l.best, l.avg, l.act))
                val exp = Denis.experimentFor(l.best, l.act)
                out += Beat(BeatKind.LESSON_EXP, Denis.lessonExp(exp), listOf("해 볼게", "이번엔 쉴래"))
            }
        }
        // 8. 새 약속: 습관을 매일 지키는 단계에 와서야 꺼낸다
        val r = i.read
        val theme = r?.theme
        if (r != null && theme != null && r.step >= 2 && i.script.decision.isBlank() && (i.focus?.step ?: 0) == 5) {
            out += if (i.script.agreed == null && i.script.own.isBlank())
                Beat(BeatKind.SCRIPT_GUESS, Cbt.scriptLine(theme, r.lifeQuote), listOf("맞는 것 같아", "아닌 것 같아"))
            else Beat(BeatKind.SCRIPT_DECIDE, decideAsk(i.script.own.ifBlank { theme.script }), listOf("새 약속 쓰기"))
        }
        // 9. 저녁 마무리: 기분 숫자 누르면 오늘은 더 안 부름
        if (i.evening) out += Beat(BeatKind.EVENING, Denis.eveningAsk(), listOf("숫자 누르러 가기", "이따가"))
        out += Beat(BeatKind.END, END, listOf("처음부터"))
        return out
    }

    /** 습관 하나 잡기: 지금 단계에 맞는 말. 대답하고 나면 다시 불러서 다음 단계로 간다 */
    fun focusBeats(f: Focus?, guess: Trigger?, quote: String?, today: LocalDate): List<Beat> {
        if (f == null || f.closed) return listOf(Beat(BeatKind.FOCUS_START, FocusCalc.startAsk(guess),
            if (guess != null) listOf("이거 잡자", "직접 말할게") else listOf("말하기")))
        return when (f.step) {
            2 -> {
                val q = Denis.nextQ(f) ?: Denis.Q.TIME
                listOf(Beat(BeatKind.DIAG, Denis.ask(q, f), Denis.acts(q, f), q = q))
            }
            3 -> if (f.thought.isBlank()) listOf(
                Beat(BeatKind.FOCUS_THOUGHT, FocusCalc.thoughtAsk(f, quote), if (quote != null) listOf("맞아", "다른 생각이야") else listOf("말하기")),
            ) else listOf(
                Beat(BeatKind.LINE, FocusCalc.challenge(f.thought, f)),
                Beat(BeatKind.FOCUS_REWORK, FocusCalc.reworkAsk(FocusCalc.suggest(f.thought, f)), listOf("그걸로 할게", "내가 쓸게")),
            )
            4 -> listOf(Beat(BeatKind.CARD, Denis.cardAsk(f), listOf("그걸로 할게", "내가 쓸게")))
            else -> {
                val y = today.minusDays(1)
                val from = f.planFrom
                when {
                    from != null && !from.isAfter(y) && !f.answered(y) ->
                        listOf(Beat(BeatKind.FOCUS_CHECK, FocusCalc.checkAsk(f, y, today), listOf("지켰어", "못 지켰어")))
                    f.mini.isBlank() && !f.miniAsked ->
                        listOf(Beat(BeatKind.MINI, Denis.miniAsk(f), Denis.MINIS + listOf("내가 쓸게", "나중에")))
                    else -> listOf(Beat(BeatKind.LINE, Denis.cardsToday(f)))
                }
            }
        }
    }

    /** 어제 약속한 칸을 안 했을 때: 따지지 않고, 오늘 시간을 정해 준다 */
    fun missedLine(b: PlanBlock, first: PlanBlock?): Say {
        val v = mapOf("plan" to b.label, "clock" to UsageCalc.clock(b.from))
        return if (first != null) Say("stage.missed.firm",
            "어제 ${UsageCalc.clock(b.from)}에 ${b.label} 한다고 했지? 안 했어. 오늘은 ${UsageCalc.clock(first.from)}부터 하자. 내가 볼게.",
            v + ("first" to UsageCalc.clock(first.from)))
        else Say("stage.missed.firm.free", "어제 ${UsageCalc.clock(b.from)}에 ${b.label} 한다고 했지? 안 했어. 오늘은 시간 정해서 하자. 내가 볼게.", v)
    }

    val END = Say("stage.end", "할 말은 다 했어. 이제 할 거 하자.")

    fun dayWord(d: LocalDate, today: LocalDate) = when (today.toEpochDay() - d.toEpochDay()) {
        0L -> "오늘"; 1L -> "어제"; 2L -> "그저께"; else -> "${d.monthValue}월 ${d.dayOfMonth}일에"
    }

    fun expAsk(e: Experiment, today: LocalDate) = Say("stage.exp.ask",
        "${dayWord(e.date, today)} '${e.task}' 해 보기로 했잖아. 해 봤어?", mapOf("task" to e.task))

    fun expHow(e: Experiment) = Say("stage.exp.how", "'${e.predict}'고 했었지? 해 보니까 어땠어?", mapOf("predict" to e.predict))

    fun ownAsk() = Say("stage.script.own", "그럼 네가 보기엔 뭔데? '내 인생은 이럴 거다' 하고 한 줄로 말해 봐.")

    fun decideAsk(old: String) = Say("stage.script.decide",
        "지금까지는 '$old'였잖아. 이제 새로 정하자. 남이 정해 준 거 말고 네가 정한 걸로.", mapOf("old" to old))

    fun decided(d: String) = Say("stage.script.done", "'$d'. 네가 정한 거야. 옛날 각본 또 나오면 이거 꺼내 줄게.", mapOf("decision" to d))

    fun homeworkAsk() = Say("stage.hw.write", "이 버릇 나오면 그 자리에서 뭐 할 건지 짧게 말해 봐.")

    fun homeworkSet(plan: String) = Say("stage.hw.set", "좋아, '$plan'. 일주일 동안 매일 물어볼게.", mapOf("plan" to plan))

    fun talkOpen() = Say("stage.talk.open", "응, 말해 봐.")

    /** 말 걸기로 적은 글에 바로 하는 대답 */
    fun talkBack(text: String, late: Boolean = false): Say =
        Cbt.challenge(text, null)
            ?: Cbt.feeling(text)?.let { (f, strong) -> Cbt.feelingLine(f, strong, late) }
            ?: Say("stage.talk.ok", "알았어. 적어 둘게. 나중에 이걸로 또 얘기하자.")

    /** 지난 얘기에 넣을 때: 같은 날 같은 말은 한 번만 */
    fun log(l: List<SpokenLine>, add: SpokenLine, keep: Int = 500): List<SpokenLine> {
        if (l.any { it.text == add.text && it.time.toLocalDate() == add.time.toLocalDate() }) return l
        return (l + add).takeLast(keep)
    }
}
