package com.sungwoo.wdep

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 인지행동치료와 각본 다시 쓰기.
 * 성우가 자유롭게 적은 글에서 자동적 사고와 인지 왜곡을 찾고, 여러 날 되풀이되는 생각에서 핵심 믿음을,
 * 생애사와 심리검사까지 겹쳐 '내 인생은 이럴 것이다'라는 옛 각본을 짐작한다.
 * 정령은 이걸 진단이 아니라 짐작으로 말하고, 작은 행동 실험으로 같이 확인하고, 성우가 새 결정을 직접 쓰게 돕는다.
 * 안드로이드 기능을 쓰지 않아서 컴퓨터에서 시험할 수 있다.
 */
enum class Distortion(val term: String, val habit: String, val group: String) {
    CATASTROPHE("파국화", "하나 틀리면 다 끝난다고 생각하는 버릇", "perfect"),
    ALL_OR_NOTHING("흑백논리", "완벽 아니면 0점이라고 생각하는 버릇", "perfect"),
    OVERGENERAL("과잉일반화", "한 번 그러면 맨날 그렇다고 생각하는 버릇", "try"),
    COMPARE("사회적 비교", "남이랑 비교하는 버릇", "self"),
    MIND("독심술", "남 속마음을 혼자 정해 버리는 버릇", "people"),
    FORTUNE("점쟁이 오류", "해 보기도 전에 결과를 정하는 버릇", "try"),
    LABEL("낙인찍기", "자기한테 딱지 붙이는 버릇", "kind"),
    SHOULD("당위 진술", "'해야 하는데'로 자기를 몰아붙이는 버릇", "start"),
    DISCOUNT("긍정 격하", "잘한 걸 별거 아니라고 깎는 버릇", "kind"),
    EMOTION("감정적 추론", "기분이 그러면 사실도 그렇다고 믿는 버릇", "feel"),
    PERSONAL("개인화", "다 자기 탓으로 돌리는 버릇", "kind"),
}

/** 되풀이되는 생각 밑에 깔린 핵심 믿음과, 그 믿음이 굳어서 생긴 옛 각본 */
enum class Theme(
    val about: String, val belief: String, val early: String, val script: String, val group: String,
    val words: List<String>, val lifeWords: List<String>,
) {
    ACHIEVE("시험이랑 성적", "내 가치는 성적이랑 합격으로 정해진다", "잘해야 인정받는다",
        "시험 하나 망치면 내 인생은 무너진다", "perfect",
        listOf("임용", "시험", "성적", "학점", "평점", "합격", "불합격", "떨어", "점수", "등수", "공부"),
        listOf("성적", "시험", "점수", "1등", "칭찬", "비교", "공부")),
    FAIL("내가 부족하다는 것", "나는 뭘 해도 부족하다", "넌 왜 그것밖에 못 하니",
        "나는 뭘 해도 결국 모자란 채로 산다", "kind",
        listOf("부족", "못났", "한심", "모자라", "실패", "뒤처", "나만", "무능", "쓸모없"),
        listOf("비교", "혼났", "혼나", "못한다", "부족", "실망")),
    APPROVAL("남의 눈", "사람들은 내가 잘해야만 나를 인정한다", "남들한테 잘 보여야 한다",
        "사람들은 결국 나한테 실망하고 떠난다", "people",
        listOf("싫어할", "실망", "한심하게 볼", "무시", "눈치", "다들 나를", "날 싫어", "평가", "인정"),
        listOf("눈치", "실망", "전학", "혼자", "친구", "말을 걸", "따돌")),
    HELPLESS("해 봐도 안 된다는 것", "내가 해 봤자 바뀌는 건 없다", "해 봤자 소용없다",
        "노력해도 내 인생은 안 바뀐다", "try",
        listOf("어차피", "소용없", "늦었", "안 될 거", "못 할 거", "의미 없", "포기"),
        listOf("소용없", "포기", "어차피", "늦")),
}

enum class Feeling { ANXIOUS, DOWN, ANGRY, SHAME, LONELY }

/** 글 한 문장에서 찾은 자동적 사고 */
data class Thought(val time: LocalDateTime, val place: String, val quote: String, val distortion: Distortion, val themes: Set<Theme>)

/** 행동 실험: 생각이 맞는지 행동으로 확인해 보고 다음 날 결과를 듣는다 */
data class Experiment(
    val id: Long, val date: LocalDate, val group: String, val task: String, val predict: String,
    val done: Boolean? = null, val better: Boolean? = null, val note: String = "",
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("date", date.toString()).put("group", group)
        .put("task", task).put("predict", predict).put("note", note)
        .also { o -> done?.let { o.put("done", it) }; better?.let { o.put("better", it) } }

    companion object {
        fun from(o: JSONObject) = Experiment(
            o.getLong("id"), LocalDate.parse(o.getString("date")), o.optString("group"), o.optString("task"),
            o.optString("predict"), if (o.has("done")) o.getBoolean("done") else null,
            if (o.has("better")) o.getBoolean("better") else null, o.optString("note"),
        )
        fun listFrom(s: String?): List<Experiment> = runCatching {
            val a = JSONArray(s ?: "[]"); (0 until a.length()).map { from(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
        fun listToJson(l: List<Experiment>): String = JSONArray().also { a -> l.forEach { a.put(it.toJson()) } }.toString()
    }
}

/** 각본 다시 쓰기에서 성우가 직접 한 것 */
data class Script(
    val agreed: Boolean? = null,      // 정령이 짐작한 옛 각본에 '맞는 것 같아'(true) / '아닌 것 같아'(false)
    val own: String = "",             // 성우가 고쳐 쓴 옛 각본 (짐작이 틀렸을 때)
    val decision: String = "",        // 새로 결정한 문장
    val decidedAt: String = "",
) {
    fun toJson(): JSONObject = JSONObject().put("own", own).put("decision", decision).put("decidedAt", decidedAt)
        .also { o -> agreed?.let { o.put("agreed", it) } }

    companion object {
        fun from(s: String?): Script = runCatching {
            val o = JSONObject(s ?: "{}")
            Script(if (o.has("agreed")) o.getBoolean("agreed") else null, o.optString("own"), o.optString("decision"), o.optString("decidedAt"))
        }.getOrDefault(Script())
    }
}

/** 지난 2주를 읽은 결과 */
data class CbtRead(
    val thoughts: List<Thought>,
    val theme: Theme?,              // 핵심 믿음 (되풀이될 때만)
    val topic: Pair<String, Int>?,  // 계속 걸려 있는 일과 그 얘기를 적은 날 수
    val step: Int,                  // 각본 다시 쓰기 단계 0..4
    val lifeQuote: String?,         // 생애사·심리검사에서 그 믿음과 이어지는 말
)

object Cbt {
    /** 각본 다시 쓰기의 다섯 단계 */
    val STEPS = listOf("생각 알아차리기", "밑에 깔린 믿음 보기", "옛 각본 보기", "새 결정 쓰기", "새 각본대로 살기")

    private val WORDS: List<Pair<Distortion, List<String>>> = listOf(
        Distortion.ALL_OR_NOTHING to listOf("완벽하게", "완벽히", "완벽해야", "100점", "아니면 의미 없", "아니면 아무 의미", "하나라도 틀리면"),
        Distortion.OVERGENERAL to listOf("맨날", "항상", "매일 이", "늘 이", "아무것도", "하나도 못", "전혀", "절대", "다 망", "완전 망"),
        Distortion.COMPARE to listOf("나만", "남들은", "다들 벌써", "뒤처"),
        Distortion.MIND to listOf("볼 것 같", "싫어할 것 같", "한심하게 볼", "답답하게 볼", "욕할 것 같", "실망할 것 같", "다들 나를", "날 싫어"),
        Distortion.FORTUNE to listOf("어차피", "늦었", "안 될 거", "못 할 거", "망할 거", "망할 것", "떨어질 거"),
        Distortion.LABEL to listOf("한심", "쓰레기", "바보", "루저", "실패자", "멍청", "못난"),
        Distortion.SHOULD to listOf("해야 하는데", "해야 했는데", "했어야", "하면 안 되는데"),
        Distortion.DISCOUNT to listOf("운이 좋았", "별거 아니", "누구나 하는", "아무나 하는", "그건 쳐도"),
        Distortion.EMOTION to listOf("불안하니까", "느낌이 그래", "느낌이 안 좋", "기분이 그러니", "느낌상"),
        Distortion.PERSONAL to listOf("나 때문에", "내 탓", "내가 망쳤", "내가 다 망"),
    )

    private val CATASTROPHE = Regex(
        "(인생 ?(망|끝|끝장|나락)|끝장|다 끝났|모든 게 끝|큰일 ?나|돌이킬 수 없|" +
            "(망치면|망하면|떨어지면|못 붙으면|안 붙으면|실패하면|안 되면|틀리면).{0,12}(인생|끝|망|큰일|죽|의미 없))")

    /** 글에서 치우친 생각과 그 말을 찾는다. 파국화를 먼저 본다 */
    fun find(text: String): Pair<Distortion, String>? {
        CATASTROPHE.find(text)?.let { return Distortion.CATASTROPHE to it.value.take(6) }
        for ((d, ws) in WORDS) ws.firstOrNull { it in text }?.let { return d to it }
        return null
    }

    fun sentences(text: String): List<String> =
        text.split(Regex("[.?!。\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }

    fun thoughts(notes: List<Note>): List<Thought> = notes.flatMap { n ->
        sentences(n.text).mapNotNull { s ->
            val (d, w) = find(s) ?: return@mapNotNull null
            Thought(n.time, n.place, SpiritCalc.clause(s, w), d, themesOf(s))
        }
    }

    fun themesOf(text: String): Set<Theme> = Theme.entries.filter { t -> t.words.any { it in text } }.toSet()

    // ───────── 감정 ─────────

    private val FEEL = listOf(
        Feeling.ANXIOUS to listOf("불안", "걱정", "초조", "무서", "두려", "긴장", "조마조마"),
        Feeling.SHAME to listOf("한심", "부끄", "창피", "자책", "쪽팔"),
        Feeling.ANGRY to listOf("짜증", "화나", "화가", "열받", "빡치"),
        Feeling.LONELY to listOf("외롭", "외로", "쓸쓸"),
        Feeling.DOWN to listOf("우울", "처져", "처지", "무기력", "공허", "허무", "슬프", "눈물", "힘들"),
    )
    private val STRONG = listOf("너무", "진짜", "완전", "미치겠", "죽겠", "최악", "엄청", "숨 막", "못 견디")

    /** 글에 드러난 감정과 세기 (true = 셈) */
    fun feeling(text: String): Pair<Feeling, Boolean>? {
        val f = FEEL.firstOrNull { (_, ws) -> ws.any { it in text } }?.first ?: return null
        return f to STRONG.any { it in text }
    }

    fun feelingLine(f: Feeling, strong: Boolean, lateNight: Boolean): Say {
        val text = when (f) {
            Feeling.ANXIOUS -> if (strong) "불안 엄청 올라왔네. 지금 내린 결론은 믿지 마. 물 한 잔 마시고 10분만 걷고 오자."
                else "좀 불안하지? 머리로 굴리지 말고 손으로 하나 해 봐."
            Feeling.DOWN -> if (strong) "많이 처졌네. 오늘은 큰 거 하지 말자. 밥 먹고 씻기만 해도 된다."
                else "좀 처졌네. 밖에 10분만 나갔다 오자."
            Feeling.ANGRY -> if (strong) "많이 열받았네. 지금은 아무한테도 보내지 마. 한 시간 뒤에 하자."
                else "짜증 났구나. 뭐 때문인지 한 줄만 더 적어 봐."
            Feeling.SHAME -> if (strong) "또 자기를 엄청 패네. 친구가 똑같이 했으면 걔한테 그렇게 말하겠냐? 그 말은 지우자."
                else "자기 탓 좀 했네. 실수한 거랑 네가 별로인 거랑은 다르거든? 할 거 하자."
            Feeling.LONELY -> if (strong) "많이 외로웠구나. 지금 한 명한테 먼저 연락해 봐. 한 줄이면 돼."
                else "좀 외로웠지? 오늘은 사람 있는 데 가서 공부하자."
        }
        val key = "cbt.feel.${f.name.lowercase()}" + (if (strong) ".strong" else "") + (if (lateNight) ".night" else "")
        return Say(key, if (lateNight) "$text 어젯밤 폰 늦게까지 한 것도 있거든? 오늘은 일찍 내려놓자." else text)
    }

    // ───────── 치우친 생각 되받아치기 (기존 여섯 가지는 SpiritCalc.reframe 이 맡는다) ─────────

    fun challenge(text: String, ev: String?): Say? {
        val (d, w) = find(text) ?: return null
        val q = SpiritCalc.clause(text, w)
        val qr = HabitCalc.quoteRae(q)
        fun say(kind: String, line: String) =
            Say("reframe.$kind" + if (ev != null && "{ev}" in line) ".ev" else "", line.replace("{ev}", ev ?: ""),
                buildMap { put("q", q); if (ev != null) put("ev", ev) })
        return when (d) {
            Distortion.CATASTROPHE -> {
                val exam = listOf("임용", "시험", "합격", "붙").any { it in text }
                say(if (exam) "catastrophe.exam" else "catastrophe",
                    if (exam) "$qr. 임용 한 번 떨어지면 인생 끝나냐? 다시 보는 사람 천지거든? 그 말은 지우자."
                    else "$qr. 그거 망치면 진짜 다 끝나냐? 제일 나빠 봤자 한 번 더 하는 거잖아. 그 말은 지우자.")
            }
            Distortion.ALL_OR_NOTHING -> say("allnone", "$qr. 완벽 아니면 0점이냐? 70점도 점수거든? 할 수 있는 만큼만 하고 끝내.")
            Distortion.DISCOUNT -> say("discount", "$qr. 또 잘한 거 깎네? 운이 매번 그렇게 좋을 리가 없잖아. 그냥 잘했다고 해.")
            Distortion.EMOTION -> say("emotion", "$qr. 기분이 그렇다고 진짜 그런 건 아니거든? 결론 내리지 말고 하던 거나 하자.")
            Distortion.PERSONAL -> say("personal", "$qr. 그게 다 네 탓이냐? 네가 어쩔 수 있었던 것만 남기고 나머진 내려놓자.")
            else -> SpiritCalc.reframe(text, ev)
        }
    }

    // ───────── 지난 2주 읽기 ─────────

    private val TOPICS = listOf("임용", "시험", "학점", "졸업", "취업", "진로", "돈", "엄마", "아빠", "가족", "친구", "연애", "보고서", "과제", "계절학기")

    /**
     * days: 최근 날부터 지난 2주. bg: 생애사와 심리검사 글. exps: 행동 실험. script: 성우가 쓴 것
     */
    fun read(days: List<SpiritDay>, bg: List<String>, exps: List<Experiment>, script: Script): CbtRead {
        val notes = days.flatMap { it.notes }
        val th = thoughts(notes)
        // 같은 믿음이 생각 3개 넘게, 이틀 넘게 나오면 핵심 믿음으로 본다
        val theme = Theme.entries.map { t -> t to th.filter { t in it.themes } }
            .filter { (_, l) -> l.size >= 3 && l.map { it.time.toLocalDate() }.distinct().size >= 2 }
            .maxByOrNull { it.second.size }?.first
        val topic = TOPICS.map { w -> w to days.count { d -> d.notes.any { w in it.text } } }
            .filter { it.second >= 4 }.maxByOrNull { it.second }
        val lifeQuote = theme?.let { t ->
            bg.flatMap(::sentences).firstOrNull { s -> t.lifeWords.any { it in s } }?.let { s -> if (s.length > 40) s.take(38).trimEnd() + "…" else s }
        }
        val step = when {
            script.decision.isNotBlank() && exps.count { it.done == true && it.date >= LocalDate.parse(script.decidedAt.take(10).ifBlank { "2000-01-01" }) } >= 3 -> 4
            script.decision.isNotBlank() -> 4
            script.agreed != null || script.own.isNotBlank() -> 3
            theme != null -> 2
            th.size >= 3 -> 1
            else -> 0
        }
        return CbtRead(th, theme, topic, step, lifeQuote)
    }

    /** '넌 이럴 때 이렇게 생각하더라': 같은 버릇이 2주에 3번 넘게 나오면 */
    fun patternLine(th: List<Thought>): Say? {
        val (d, l) = th.groupBy { it.distortion }.maxByOrNull { it.value.size } ?: return null
        if (l.size < 3) return null
        fun band(h: Int) = when (h) { in 5..10 -> "아침"; in 11..16 -> "낮"; in 17..21 -> "저녁"; else -> "밤" }
        val bands = l.groupingBy { band(it.time.hour) }.eachCount().maxByOrNull { it.value }
        val places = l.mapNotNull { Situation.placeWhen(it.place) }.groupingBy { it }.eachCount().maxByOrNull { it.value }
        val qs = l.sortedByDescending { it.time }.map { it.quote }.distinct().take(2)
        val whenText = when {
            bands != null && bands.value * 10 >= l.size * 6 -> "${bands.key}만 되면"
            places != null && places.value * 10 >= l.size * 6 -> places.key
            else -> "요즘"
        }
        val term = d.term + if (HabitCalc.batchimOf(d.term) == true) "이야" else "야"
        val quoted = qs.joinToString(", ") { "'$it'" }
        return Say("cbt.pattern" + if (whenText != "요즘") ".when" else "",
            "너 $whenText 또 이 소리 하더라? 2주 동안 ${l.size}번이거든? $quoted. 이거 ${d.term}인 거 알지? 네 전공이잖아. 이 말 또 나오면 바로 적어 줘.",
            mapOf("when" to whenText, "n" to "${l.size}", "q" to quoted, "term" to d.term))
    }

    fun schemaLine(t: Theme): Say = Say("cbt.schema",
        "너 적은 거 보면 다 ${t.about} 얘기거든? 내가 보기엔 네 속에 '${t.belief}'가 박혀 있다. 진짜 그런지 하나씩 확인해 보자.",
        mapOf("about" to t.about, "belief" to t.belief))

    fun topicLine(word: String, n: Int): Say = Say("cbt.topic",
        "$word 얘기 2주 동안 ${n}일이나 적었거든? 혼자 굴리지 말고 오늘 10분만 날 잡고 정리하자.",
        mapOf("topic" to word, "n" to "$n"))

    /** 치우친 생각을 적은 날이 거의 다 전날 밤 폰을 늦게까지 한 날이면 */
    fun lifeLine(dayHadThought: List<Boolean>, lateBefore: List<Boolean>): Say? {
        val pairs = dayHadThought.zip(lateBefore)
        val withT = pairs.filter { it.first }
        if (withT.size < 3) return null
        val rate = withT.count { it.second }.toDouble() / withT.size
        val without = pairs.filter { !it.first }
        val other = if (without.isEmpty()) 0.0 else without.count { it.second }.toDouble() / without.size
        if (rate < 0.66 || rate <= other) return null
        return Say("cbt.life.night", "근데 이런 말 적은 날은 거의 다 전날 밤에 폰 늦게까지 한 날이거든? 오늘은 잘 시간 되면 폰 내려놓자.")
    }

    // ───────── 옛 각본과 새 결정 ─────────

    fun scriptLine(t: Theme, lifeQuote: String?): Say {
        val life = if (lifeQuote != null) "네가 써 둔 거에 ${HabitCalc.quoteRago(lifeQuote)} 적었잖아. " else ""
        return Say("script.old" + if (lifeQuote != null) ".life" else "",
            "${life}내가 보기엔 너 어릴 때부터 '${t.early}'는 말을 달고 살았다. 그래서 '${t.script}'는 각본을 혼자 써 놓은 거고. 네가 쓴 거니까 네가 고쳐 써라.",
            buildMap { put("early", t.early); put("script", t.script); if (lifeQuote != null) put("life", lifeQuote) })
    }

    /** 새로 결정한 문장을 옛 각본이 다시 나올 때 들이민다 */
    fun decisionBack(decision: String): Say = Say("script.back",
        "또 옛날 각본 나왔네. 너 이렇게 쓰기로 했잖아. '$decision'. 벌써 까먹었냐? 한 번 더 읽어 봐.",
        mapOf("decision" to decision))

    // ───────── 행동 실험 ─────────

    data class Plan(val group: String, val task: String, val predict: String, val say: Say)

    fun experimentFor(group: String, topic: String? = null): Plan = when (group) {
        "perfect" -> Plan(group, "계획 하나를 80%만 하고 끝내기", "큰일 날 것 같다",
            Say("exp.perfect", "오늘 계획 하나만 80%까지 하고 끝내 봐. 큰일 날 거라고 생각하지? 내일 진짜 큰일 났는지 내가 물어본다."))
        "people" -> Plan(group, "아는 사람 한 명한테 먼저 짧게 연락하기", "귀찮아하거나 무시할 것 같다",
            Say("exp.people", "아는 사람 한 명한테 먼저 연락해 보자. 한 줄이면 돼. 다들 귀찮아할 거라며? 진짜 그런지 보자."))
        "try" -> Plan(group, "안 될 것 같은 거 25분만 해 보기", "해 봤자 안 될 것 같다",
            Say("exp.try", "어차피 안 된다며? 그럼 25분만 해 봐. 진짜 안 되는지 내일 나한테 말해 줘."))
        "kind" -> Plan(group, "오늘 잘한 일 세 개 적기", "적을 게 없을 것 같다",
            Say("exp.kind", "오늘 잘한 거 세 개만 적어 봐. 네 말대로 한심하면 세 개도 안 나오겠지?"))
        "start" -> Plan(group, "'해야 하는데' 하던 거 5분만 하기", "시작해도 금방 그만둘 것 같다",
            Say("exp.start", "'해야 하는데' 그만하고 그거 딱 5분만 하자. 5분 해도 못 하겠으면 그때 그만둬도 돼."))
        "self" -> Plan(group, "하루 동안 남 기록 안 보고 어제 내 기록이랑만 비교하기", "남이랑 안 비교하면 더 불안할 것 같다",
            Say("exp.self", "오늘 하루는 남 기록 보지 말자. 어제 네 기록이랑만 비교하는 거다."))
        "feel" -> Plan(group, "불안할 때 10분 걷고 나서 다시 생각해 보기", "걸어도 그대로일 것 같다",
            Say("exp.feel", "불안하면 결론 내리지 말고 10분 걷고 와. 걷고 나서도 똑같은지 보자."))
        else -> Plan("worry", "${topic ?: "걱정"} 걱정을 10분 동안 다 적고 지금 할 일 하나 고르기", "적어 봤자 소용없을 것 같다",
            Say("exp.worry", "${topic ?: "그"} 걱정, 오늘 10분만 날 잡고 다 적어 보자. 그중에 지금 할 거 하나만 골라서 하는 거다.",
                mapOf("topic" to (topic ?: "그"))))
    }

    /** 오늘 권할 실험. 가장 최근 치우친 생각, 없으면 계속 걸려 있는 일, 없으면 핵심 믿음에서 고른다 */
    fun proposal(r: CbtRead, recent: Thought?): Plan? = when {
        recent != null -> experimentFor(recent.distortion.group)
        r.topic != null -> experimentFor("worry", r.topic.first)
        r.theme != null -> experimentFor(r.theme.group)
        else -> null
    }

    /** 실험 결과를 듣고 하는 말 */
    fun resultLine(e: Experiment): Say = when {
        e.done == true && e.better == true -> Say("exp.result.better",
            "봐라. '${e.predict}'며. 근데 아니었잖아. 이거 내가 기억해 둔다.", mapOf("predict" to e.predict))
        e.done == true -> Say("exp.result.same", "그래도 해 봤잖아. 오늘 한 번 더 해 보자.")
        else -> Say("exp.result.not", "못 했냐? 그럼 오늘은 반만 하자.")
    }

    /** 같은 종류 실험을 해 보고 생각보다 괜찮았던 적이 있으면 그걸 증거로 */
    fun proofLine(exps: List<Experiment>, group: String): Say? {
        val e = exps.filter { it.group == group && it.done == true && it.better == true }.maxByOrNull { it.date } ?: return null
        return Say("cbt.proof", "지난번에 '${e.task}' 해 봤을 때도 괜찮았잖아. 그거 기억하고 그냥 하자.", mapOf("task" to e.task))
    }

    /** 결과를 아직 안 들은 지난 실험 (3일 안) */
    fun pending(exps: List<Experiment>, today: LocalDate): Experiment? =
        exps.filter { it.done == null && it.date.isBefore(today) && !it.date.isBefore(today.minusDays(3)) }.maxByOrNull { it.date }

    /**
     * 정령이 하루 얘기에 끼워 넣는 인지행동치료 말. 매번 다 하면 길어지니 날마다 돌려 가며 하나만 고르되,
     * 새 결정이 있고 옛 각본이 다시 나왔으면 그게 먼저, 실험으로 확인된 증거가 있으면 그다음.
     */
    fun extraLine(r: CbtRead, script: Script, todayThoughts: List<Thought>, exps: List<Experiment>,
                  feeling: Say?, life: Say?, date: LocalDate): Say? {
        val recent = todayThoughts.maxByOrNull { it.time }
        if (script.decision.isNotBlank() && recent != null && r.theme != null && r.theme in recent.themes) return decisionBack(script.decision)
        recent?.let { t -> proofLine(exps, t.distortion.group)?.let { return it } }
        val pool = listOfNotNull(
            patternLine(r.thoughts),
            r.theme?.let(::schemaLine),
            if (r.step >= 2 && r.theme != null && script.agreed == null && script.own.isBlank()) scriptLine(r.theme, r.lifeQuote) else null,
            r.topic?.let { topicLine(it.first, it.second) },
            feeling,
            life,
        )
        if (pool.isEmpty()) return null
        return pool[(date.dayOfYear) % pool.size]
    }

    /** 아침 하루 얘기를 쓰는 AI에게 주는 글: 찾은 생각, 핵심 믿음, 실험, 각본 */
    fun reportText(r: CbtRead, exps: List<Experiment>, script: Script): String = buildString {
        appendLine("# 생각 기록 (앱이 글에서 자동으로 찾은 것. 짐작이며 진단이 아님)")
        appendLine()
        appendLine("## 지난 2주 자동적 사고")
        if (r.thoughts.isEmpty()) appendLine("- 없음")
        r.thoughts.sortedBy { it.time }.forEach { t ->
            appendLine("- ${t.time.toLocalDate()} ${"%02d:%02d".format(t.time.hour, t.time.minute)}" +
                (if (t.place.isNotBlank()) " ${t.place}" else "") + " '${t.quote}' : ${t.distortion.term}" +
                (if (t.themes.isNotEmpty()) " / " + t.themes.joinToString { it.about } else ""))
        }
        appendLine()
        appendLine("## 되풀이되는 생각 버릇")
        r.thoughts.groupingBy { it.distortion }.eachCount().entries.sortedByDescending { it.value }
            .forEach { (d, n) -> appendLine("- ${d.term} ${n}번") }
        appendLine()
        appendLine("## 짐작한 핵심 믿음과 옛 각본")
        appendLine(r.theme?.let { "- 믿음: ${it.belief}\n- 옛 각본 짐작: ${it.script}" } ?: "- 아직 없음")
        r.topic?.let { appendLine("- 계속 걸려 있는 일: ${it.first} (${it.second}일)") }
        appendLine("- 각본 단계: ${STEPS[r.step]}")
        when (script.agreed) { true -> appendLine("- 성우: 옛 각본 짐작이 맞는 것 같다고 함"); false -> appendLine("- 성우: 짐작이 아니라고 함"); null -> {} }
        if (script.own.isNotBlank()) appendLine("- 성우가 쓴 옛 각본: ${script.own}")
        if (script.decision.isNotBlank()) appendLine("- 성우가 새로 쓴 각본 (${script.decidedAt.take(10)}): ${script.decision}")
        appendLine()
        appendLine("## 행동 실험")
        if (exps.isEmpty()) appendLine("- 없음")
        exps.sortedBy { it.date }.takeLast(20).forEach { e ->
            val res = when { e.done == null -> "결과 아직"; e.done == false -> "못 함"; e.better == true -> "해 봄, 예상보다 괜찮았음"; else -> "해 봄, 예상대로였음" }
            appendLine("- ${e.date} ${e.task} (예상: ${e.predict}) : $res")
        }
    }
}
