package com.sungwoo.wdep

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 드니스: 혼내는 감독관이 아니라 조력자 겸 스승.
 * 기록에서 무너지는 때를 먼저 찾고(조력자), 원인 찾기와 계획 짜는 법을 차례로 가르친다(스승).
 * 설계안 '드니스 조력자형 습관 관리 앱 기능 설계안'의 기능 1~8, 강화·처벌, 안전장치를 여기서 계산한다.
 * 안드로이드 기능을 쓰지 않아서 컴퓨터에서 시험할 수 있다.
 *
 * 바탕: 기능 분석(행동의 앞뒤), 자기 관찰 Michie 외(2009), 활동 계획 Cuijpers 외(2007),
 * JITAI Nahum-Shani 외(2018), 실행 의도 Gollwitzer & Sheeran(2006), 같은 상황 반복 Lally 외(2010),
 * 인지 재구성, 행동 활성화 Ekers 외(2014).
 */
object Denis {
    const val NAME = "드니스"

    // ───────── 1. 습관 진단 대화: 직전의 시간·장소·기분·하던 일, 직후에 얻는 것 ─────────

    enum class Q(val label: String) { TIME("언제"), PLACE("어디서"), MOOD("기분"), DOING("그 전에 하던 일"), GAIN("하고 나서 얻는 것") }

    val PLACES = listOf("침대", "책상", "밖", "다른 데")
    val MOODS = listOf("심심해", "피곤해", "불안해", "외로워")
    val GAINS = listOf("머리가 쉬어", "걱정이 잊혀", "재밌어", "시간이 가")

    /** 아직 안 물은 첫 질문 */
    fun nextQ(f: Focus): Q? = Q.values().firstOrNull { f.diag(it).isBlank() }

    fun habitShort(habit: String): String {
        val h = habit.trim().removeSuffix("는 거").removeSuffix("하는 거").removeSuffix(" 거").trim()
        return h.ifBlank { "그거" }
    }

    fun ask(q: Q, f: Focus): Say = when (q) {
        Q.TIME -> if (f.found) Say("denis.diag.time.found",
            "기록 보니까 ${f.where}${FocusCalc.hourWord(f.slot)}쯤이야. ${f.outOf}일 중 ${f.hits}일. 맞아?",
            mapOf("hits" to "${f.hits}"))
            else Say("denis.diag.time", "그거 보통 몇 시쯤 시작돼? 대충 말고 시각으로.")
        Q.PLACE -> Say("denis.diag.place", "어디서? 정확히.")
        Q.MOOD -> Say("denis.diag.mood", "그때 기분은? 하나만 골라.")
        Q.DOING -> Say("denis.diag.doing", "${habitShort(f.habit)}? 그 전에 뭐 하고 있었는데. 정확히.", mapOf("habit" to habitShort(f.habit)))
        Q.GAIN -> Say("denis.diag.gain", "그거 하고 나면 뭐가 좋아? 솔직하게.")
    }

    fun acts(q: Q, f: Focus): List<String> = when (q) {
        Q.TIME -> if (f.found) listOf("맞아", "다른 때야") else listOf("말하기")
        Q.PLACE -> PLACES
        Q.MOOD -> MOODS + "다른 거"
        Q.DOING -> listOf("말하기")
        Q.GAIN -> GAINS
    }

    fun write(q: Q): Say = when (q) {
        Q.TIME -> Say("denis.diag.time.write", "몇 시쯤인지 써. 예: 밤 11시")
        Q.PLACE -> Say("denis.diag.place.write", "어딘지 한 단어로.")
        Q.MOOD -> Say("denis.diag.mood.write", "그때 기분 한 단어로.")
        Q.DOING -> Say("denis.diag.doing.write", "켜기 바로 전에 하던 거. 짧게.")
        Q.GAIN -> Say("denis.diag.gain.write", "하고 나면 뭐가 좋은지. 짧게.")
    }

    /** '밤 11시', '새벽 1시', '23시' → 시각 (0~23). 못 읽으면 null */
    fun hourIn(text: String): Int? {
        val m = Regex("(\\d{1,2}) ?시").find(text) ?: Regex("^\\s*(\\d{1,2})(:\\d\\d)?\\s*$").find(text) ?: return null
        var h = m.groupValues[1].toInt()
        if (h > 23) return null
        val pm = Regex("밤|저녁|오후").containsMatchIn(text)
        val dawn = Regex("새벽").containsMatchIn(text)
        if (pm && h in 1..11 && !(Regex("밤").containsMatchIn(text) && h <= 3)) h += 12
        if (Regex("밤 ?12|자정").containsMatchIn(text)) h = 0
        if (dawn && h == 12) h = 0
        return h % 24
    }

    /** 다섯 개를 다 물었으면 정리해 주고, 앞뒤 찾기라는 이름을 가르친다 */
    fun summary(f: Focus): List<Say> {
        val place = f.diag(Q.PLACE).let { if (it.endsWith("에서")) it else "${it}에서" }
        val mood = f.diag(Q.MOOD).removeSuffix("해").removeSuffix("워").let { it.ifBlank { f.diag(Q.MOOD) } }
        val doing = f.diag(Q.DOING).trim().trimEnd('.')
        return listOf(
            Say("denis.diag.sum",
                "정리하면 이거야. ${f.diag(Q.TIME)}, $place, ${moodWord(f.diag(Q.MOOD))} 때, $doing 끝나고 켜. 그러면 ${gainWord(f.diag(Q.GAIN))}.",
                mapOf("time" to f.diag(Q.TIME), "place" to place, "mood" to mood, "doing" to doing)),
            Say("denis.diag.teach", "이게 앞뒤 찾기야. 무슨 일 뒤에 켜고, 켜서 뭘 얻는지. 다음 습관 땐 네가 먼저 해 봐."),
        )
    }

    private fun moodWord(m: String) = when (m.trim()) {
        "심심해" -> "심심할"; "피곤해" -> "피곤할"; "불안해" -> "불안할"; "외로워" -> "외로울"
        else -> "'${m.trim()}'"
    }

    private fun gainWord(g: String) = when (g.trim()) {
        "머리가 쉬어" -> "머리가 쉬는 것 같지"
        "걱정이 잊혀" -> "걱정이 잠깐 잊히지"
        "재밌어" -> "재밌지"
        "시간이 가" -> "시간이 가지"
        else -> "'${g.trim()}'"
    }

    /** 얻는 것 → 그때 드는 허락하는 생각 */
    fun permitOf(gain: String): Permit? = when {
        "걱정" in gain || "잊" in gain -> Permit.AVOID
        "쉬" in gain || "피곤" in gain -> Permit.REWARD
        "재밌" in gain || "시간" in gain || "심심" in gain -> Permit.BORED
        else -> FocusCalc.permit(gain)
    }

    // ───────── 4. 만약-그러면 계획 카드 (최대 3장), 5. 2분 버전 ─────────

    const val MAX_CARDS = 3

    fun cardAsk(f: Focus): Say = Say("denis.card.ask",
        if (f.cards.isEmpty()) "이제 계획. '만약 ○○하면, 그때 □□한다' 한 줄로. 제안 하나 할게. '${suggestCard(f)}' 어때?"
        else "카드 하나 더. 다른 상황 하나만. '${suggestCard(f)}' 어때?",
        mapOf("fix" to suggestCard(f)))

    fun cardWrite() = Say("denis.card.write", "'만약 ○○하면, 그때 □□한다'. 네 말로 한 줄.")

    /** 진단에서 나온 걸로 만든 카드 제안 */
    fun suggestCard(f: Focus): String {
        val doing = f.diag(Q.DOING).trim().trimEnd('.')
        val place = f.diag(Q.PLACE)
        val at = if (f.found) FocusCalc.atWord(f.slot) else f.diag(Q.TIME).ifBlank { "그 시간" }
        val act = when {
            "침대" in place -> "폰을 충전기에 꽂고 거실에 둔다"
            "책상" in place -> "폰을 가방에 넣는다"
            "밖" in place -> "폰을 주머니에 넣고 이어폰을 뺀다"
            else -> "폰을 다른 방에 둔다"
        }
        return when {
            f.cards.isEmpty() && doing.isNotBlank() -> "만약 ${afterWord(doing)}, 그때 $act"
            f.cards.isEmpty() -> "만약 $at 되면, 그때 $act"
            f.cards.size == 1 -> "만약 '${f.diag(Q.MOOD).ifBlank { "심심해" }}' 소리 나오면, 그때 물 한 잔 마시고 온다"
            else -> "만약 폰을 다시 집으면, 그때 2분 타이머부터 켠다"
        }
    }

    /** '과제 끝내기' → '과제 끝내고 나면', '샤워' → '샤워 끝나면' */
    fun afterWord(doing: String): String = if (doing.endsWith("기") && doing.length > 1) doing.dropLast(1) + "고 나면" else "$doing 끝나면"

    /** 설계안 4번의 대사: '열심히 하기'처럼 언제가 없는 다짐 */
    private val VAGUE = Regex("열심히|노력|잘 ?하기|잘 ?할게|덜 ?하기|참기|참을게|안 하기$|조심")
    private val WHEN = Regex("하면|되면|면,|면 |때|후에|끝나고|끝나면|[0-9]+ ?시")

    fun vague(text: String): Say? = if (VAGUE.containsMatchIn(text) && !WHEN.containsMatchIn(text))
        Say("denis.card.vague", "'열심히 하기'는 계획 아니야. '밤 12시가 되면 폰을 거실에 둔다', 이게 계획.") else null

    fun cardSet(f: Focus): Say = Say("denis.card.set",
        "카드 ${f.cards.size}장. '${f.cards.last()}'. ${if (f.found) "${FocusCalc.hourWord(f.slot)} 30분 전에 먼저 말할게." else "내일 아침에 지켰는지 물어볼게."}",
        mapOf("card" to f.cards.last()))

    fun cardsFull() = Say("denis.card.full", "카드는 세 장까지야. 많으면 하나도 못 지켜. 하나 지우고 써.")

    val MINIS = listOf("책 2분 읽기", "스트레칭 2분")

    fun miniAsk(f: Focus): Say = Say("denis.mini.ask",
        "끊기만 하면 그 자리가 비어. ${if (f.found) "${FocusCalc.hourWord(f.slot)}, " else ""}같은 시간 같은 곳에서 2분이면 끝나는 거 하나 넣자.")

    fun miniWrite() = Say("denis.mini.write", "2분이면 끝나는 거. 짧게.")

    fun miniSet(m: String) = Say("denis.mini.set", "'$m'. 2분이면 돼. 더 하고 싶어도 2분에서 끊어.", mapOf("mini" to m))

    fun miniLater() = Say("denis.mini.later", "알았어. 카드부터 지키자.")

    /** 2분 버전도 결국 시간 안에 들어가야 한다: '2분'이 없으면 붙인다 */
    fun miniText(text: String): String {
        val t = text.trim().trimEnd('.')
        return if (Regex("[0-9]+ ?분|잠깐").containsMatchIn(t)) t else "$t 2분"
    }

    // ───────── 매일: 지킨 날은 쌓이고, 하루 빠져도 0이 되지 않는다 ─────────

    /** 쌓인 날: 지킨 날 수. 못 지킨 날이 있어도 줄지 않는다 */
    fun piled(kept: Set<LocalDate>) = kept.size

    /** 어제부터 거꾸로 내리 지킨 날 (강화 '3일 연속'에만 쓴다) */
    fun run(kept: Set<LocalDate>, today: LocalDate): Int {
        var n = 0
        var d = today.minusDays(1)
        while (d in kept) { n++; d = d.minusDays(1) }
        return n
    }

    /** 지킨 날의 짧은 인정 한마디. 3일 연속이면 숨은 분석을 하나 더 */
    fun keptLine(f: Focus, today: LocalDate): Say {
        val r = run(f.kept, today)
        return if (r == 3) Say("denis.kept.three", "오, 3일 연속이네. 약속대로 하나 보여 줄게.")
        else Say("denis.kept", "지켰네. 쌓인 날 ${piled(f.kept)}일.", mapOf("n" to "${piled(f.kept)}"))
    }

    fun missedLine(f: Focus, d: LocalDate): Say =
        if (d.minusDays(1) in f.broke) Say("denis.missed.again", "이틀째야. 그래도 0으로 안 돌아가. 쌓인 날 ${piled(f.kept)}일 그대로 있어.",
            mapOf("n" to "${piled(f.kept)}"))
        else Say("denis.missed", "하루 빠졌다고 끝난 거 아니야. 쌓인 날 ${piled(f.kept)}일 그대로야.", mapOf("n" to "${piled(f.kept)}"))

    val CAUSES = listOf("그 생각이 또 나왔어", "시간이 달랐어", "카드가 너무 컸어", "깜빡했어")

    fun causeAsk() = Say("denis.cause", "뭐 때문이었어? 하나만.")

    fun causeLine(cause: String, f: Focus): Say = when (cause) {
        CAUSES[0] -> Say("denis.cause.thought", "그럼 계획보다 그 생각이 센 거야. 그 생각부터 다시 보자.")
        CAUSES[1] -> Say("denis.cause.time", "그럼 카드 시간을 고치자. 언제였는지 넣어서 다시 한 줄.")
        CAUSES[2] -> Say("denis.cause.big", "그럼 줄이자. 오늘 2분만 해. 카드도 2분짜리로 다시 써.")
        else -> Say("denis.cause.forgot", "그럼 내가 30분 전에 확실히 부를게. 카드는 그대로 두자.")
    }

    fun cardsToday(f: Focus): Say = Say("denis.today",
        "오늘 카드: '${f.cards.firstOrNull().orEmpty()}'" + (if (f.mini.isNotBlank()) ". 그 시간엔 '${f.mini}'." else ".") +
            " 쌓인 날 ${piled(f.kept)}일.", mapOf("n" to "${piled(f.kept)}"))

    // ───────── 3. 위험 시간 예보: 30분 전, 한 번만 ─────────

    const val WARN_BEFORE_MIN = 30L
    const val GAP_HOURS = 2L
    const val DEFAULT_MAX = 3

    fun warn(f: Focus): List<Say> {
        val first = Say("denis.warn", "30분 뒤가 네가 제일 자주 무너지는 시간이야.")
        val card = f.cards.firstOrNull()
        val second = when {
            card != null && "충전기" in card -> Say("denis.warn.charger", "폰 충전기 거실에 둬.")
            card != null -> Say("denis.warn.card", "'${card}' 하기로 했잖아. 그거부터.", mapOf("card" to card))
            else -> Say("denis.warn.stop", "${f.app.ifBlank { "폰" }} 켜기 전에 한 번만 멈추자.")
        }
        val third = when {
            f.mini.isNotBlank() -> Say("denis.warn.mini", "그 시간엔 '${f.mini}'.", mapOf("mini" to f.mini))
            f.rework.isNotBlank() -> Say("denis.warn.rework", "그 소리 나오면, ${f.rework}.", mapOf("rework" to f.rework))
            else -> null
        }
        return listOfNotNull(first, second, third)
    }

    /**
     * 알림 피로 막기: 꺼져 있으면 안 부른다. 저녁 기록을 끝낸 날도 안 부른다(부적 강화).
     * 2시간에 1번, 하루 최대 횟수는 사용자가 정한다.
     */
    fun mayAlert(on: Boolean, max: Int, sent: List<LocalDateTime>, now: LocalDateTime, mutedDay: LocalDate?, today: LocalDate): Boolean {
        if (!on || max <= 0) return false
        if (mutedDay == today) return false
        val todays = sent.filter { UsageCalc.sheetDate(it) == today }
        if (todays.size >= max) return false
        val last = sent.maxOrNull() ?: return true
        return Duration.between(last, now).toMinutes() >= GAP_HOURS * 60
    }

    // ───────── 6. 생각 사실 확인 ─────────

    private val BLAME = Regex("맨날|매번|항상|절대|나는 원래|난 원래|늘 이|이 모양|평생")

    /** 자기를 깎는 말에 들어 있는 낱말. 없으면 null */
    fun blameWord(text: String): String? = BLAME.find(text)?.value

    /** 그 말과 다른 기록 하나 */
    data class Good(val date: LocalDate, val text: String)

    fun factLine(word: String, goods: List<Good>, today: LocalDate, punish: Boolean): Say {
        val w = if (word == "이 모양") "맨날 이 모양" else word
        if (goods.isEmpty()) return Say("denis.fact.none",
            "${rami(w)}. 일주일 기록으론 그렇게 말 못 해. 오늘 반대 기록 하나 만들자.", mapOf("w" to w))
        if (punish) return Say("denis.fact.pick", "${rami(w)}. 그럼 아닌 날 하나만 찾아 봐.", mapOf("w" to w))
        val g = goods.take(2).joinToString(", ") { "${StageCalc.dayWord(it.date, today)} ${it.text}" }
        return Say("denis.fact", "또 ${HabitCalc.quoteRae(w)}. $g 있거든? 기록 볼래?", mapOf("w" to w))
    }

    fun factPicked(word: String) = Say("denis.fact.done",
        "그거 봐. ${eunNeun(if (word == "이 모양") "맨날 이 모양" else word)} 아니잖아. 그날은 했어.", mapOf("w" to word))

    /** '맨날'이라며 / '항상'이라며 */
    fun rami(w: String) = "'$w'" + if (HabitCalc.batchimOf(w) == false) "라며" else "이라며"
    fun eunNeun(w: String) = "'$w'" + if (HabitCalc.batchimOf(w) == false) "는" else "은"

    fun goodText(g: Good, today: LocalDate) = "${StageCalc.dayWord(g.date, today)} ${g.text}"

    // ───────── 7. 주간 수업 (일요일 저녁) ─────────

    data class Lesson(val week: LocalDate, val finding: String, val experiment: String, val mineFirst: Boolean) {
        fun toJson(): JSONObject = JSONObject().put("week", week.toString()).put("finding", finding)
            .put("experiment", experiment).put("mine", mineFirst)

        companion object {
            fun listFrom(s: String?): List<Lesson> = runCatching {
                val a = JSONArray(s ?: "[]")
                (0 until a.length()).map { a.getJSONObject(it) }.map {
                    Lesson(LocalDate.parse(it.getString("week")), it.optString("finding"), it.optString("experiment"), it.optBoolean("mine"))
                }
            }.getOrDefault(emptyList())
            fun listToJson(l: List<Lesson>) = JSONArray().also { a -> l.forEach { a.put(it.toJson()) } }.toString()
        }
    }

    /** 그 주 월요일 */
    fun weekOf(d: LocalDate): LocalDate = d.minusDays((d.dayOfWeek.value - 1).toLong())

    fun lessonDue(now: LocalDateTime, lessons: List<Lesson>): Boolean {
        val today = UsageCalc.sheetDate(now)
        if (today.dayOfWeek != DayOfWeek.SUNDAY) return false
        if (now.toLocalDate() == today && now.hour < 18) return false
        return lessons.none { it.week == weekOf(today) }
    }

    /** 네 묶음: 평일 낮, 평일 밤, 주말 낮, 주말 밤 */
    val GROUPS = listOf("평일 낮", "평일 밤", "주말 낮", "주말 밤")

    fun groupOf(d: LocalDate, slot: Int): Int {
        val weekend = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
        val night = FocusCalc.hourOf(slot) !in 6..17
        return (if (weekend) 2 else 0) + (if (night) 1 else 0)
    }

    /** 한 주 기분 점수로 제일 높았던 묶음. 점수가 6칸 안 되면 null */
    fun bestGroup(moods: Map<LocalDate, Map<Int, Int>>): Pair<Int, Double>? {
        val by = mutableMapOf<Int, MutableList<Int>>()
        moods.forEach { (d, m) -> m.forEach { (slot, lv) -> by.getOrPut(groupOf(d, slot)) { mutableListOf() } += lv } }
        if (by.values.sumOf { it.size } < 6) return null
        return by.mapValues { it.value.average() }.maxByOrNull { it.value }?.let { it.key to it.value }
    }

    /** 그 묶음에서 제일 높았던 칸에 적힌 활동 (없으면 "") */
    fun bestAct(moods: Map<LocalDate, Map<Int, Int>>, acts: Map<LocalDate, Map<Int, String>>, group: Int): String =
        moods.flatMap { (d, m) -> m.filter { groupOf(d, it.key) == group }.map { Triple(d, it.key, it.value) } }
            .sortedByDescending { it.third }
            .firstNotNullOfOrNull { (d, s, _) -> acts[d]?.get(s)?.takeIf { it.isNotBlank() } }.orEmpty()

    fun lessonOpen(n: Int): Say = if (n >= 2)
        Say("denis.lesson.you", "이번 주엔 네가 먼저 찾아 봐. 언제 기분이 제일 높았어?")
        else Say("denis.lesson.open", "일요일이니까 수업. 이번 주 기록에서 하나 찾았어.")

    fun lessonFind(group: Int?, avg: Double?, act: String): Say = when {
        group == null -> Say("denis.lesson.thin", "이번 주는 기분 점수가 모자라. 다음 주엔 저녁에 숫자만 몇 칸 눌러 줘.")
        act.isNotBlank() -> Say("denis.lesson.find", "기분이 제일 높았던 건 ${GROUPS[group]}. 평균 ${"%.1f".format(avg)}. 그때 '${act}' 했어.",
            mapOf("group" to GROUPS[group], "act" to act))
        else -> Say("denis.lesson.find.noact", "기분이 제일 높았던 건 ${GROUPS[group]}. 평균 ${"%.1f".format(avg)}.", mapOf("group" to GROUPS[group]))
    }

    fun lessonCheck(guess: Int, best: Int?): Say = when {
        best == null -> Say("denis.lesson.check.thin", "점수가 모자라서 맞는지 못 봐. 다음 주엔 숫자 좀 눌러 줘.")
        guess == best -> Say("denis.lesson.check.ok", "맞아. 기록도 그래. 이제 기록 안 보고도 찾네.")
        else -> Say("denis.lesson.check.no", "기록으론 ${GROUPS[best]}였어. 느낌이랑 기록이 다를 때가 많아. 그래서 적는 거야.",
            mapOf("group" to GROUPS[best]))
    }

    fun experimentFor(group: Int?, act: String): String = when {
        group == null -> "저녁마다 기분 숫자 세 칸 누르기"
        act.isNotBlank() -> "다음 주에 '${act}' 한 번 더 하기"
        else -> "다음 주 ${GROUPS[group]}에 뭐 했는지 한 줄 적기"
    }

    fun lessonExp(exp: String) = Say("denis.lesson.exp", "다음 주 실험 하나. '$exp'. 해 볼래?", mapOf("exp" to exp))

    fun lessonSet(exp: String) = Say("denis.lesson.set", "좋아. 다음 일요일에 어땠는지 같이 보자.", mapOf("exp" to exp))

    // ───────── 8. 숨은 분석 열기 ─────────

    enum class Insight(val needDays: Int, val title: String) {
        HOUR(3, "시간대별 기분"), WEEKDAY(7, "요일별 기분"), SLEEP(14, "잠과 기분"), PHONE(21, "폰 시간과 기분"), HABIT(28, "습관 나온 날과 기분")
    }

    data class Shown(val kind: Insight, val date: LocalDate, val text: String) {
        fun toJson(): JSONObject = JSONObject().put("k", kind.name).put("d", date.toString()).put("x", text)
        companion object {
            fun listFrom(s: String?): List<Shown> = runCatching {
                val a = JSONArray(s ?: "[]")
                (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { o ->
                    runCatching { Shown(Insight.valueOf(o.getString("k")), LocalDate.parse(o.getString("d")), o.optString("x")) }.getOrNull()
                }
            }.getOrDefault(emptyList())
            fun listToJson(l: List<Shown>) = JSONArray().also { a -> l.forEach { a.put(it.toJson()) } }.toString()
        }
    }

    /** 분석에 쓰는 기록 */
    data class Data(
        val moods: Map<LocalDate, Map<Int, Int>> = emptyMap(),
        val sleepMin: Map<LocalDate, Int> = emptyMap(),   // 그날 아침까지 잔 분
        val phoneMin: Map<LocalDate, Int> = emptyMap(),
        val kept: Set<LocalDate> = emptySet(),
        val broke: Set<LocalDate> = emptySet(),
    ) {
        fun dayAvg(d: LocalDate): Double? = moods[d]?.values?.takeIf { it.isNotEmpty() }?.average()
    }

    sealed class Reveal {
        data class Open(val kind: Insight, val days: Int, val lines: List<Say>) : Reveal()
        data class Delay(val say: Say) : Reveal()
    }

    /**
     * 오늘 열 분석. 하루 하나만. 기록한 날이 차거나 3일 연속 지킨 덤이 있으면 연다.
     * 어젯밤 취침 시간을 넘겼으면 하루 미룬다(부적 처벌). 처벌은 하루 한 번만이라 이미 했으면 그냥 안 연다.
     */
    fun reveal(recordDays: Int, shown: List<Shown>, bonus: Boolean, today: LocalDate, late: Boolean, punishedToday: Boolean,
               bedWord: String, data: Data): Reveal? {
        if (shown.any { it.date == today }) return null
        val left = Insight.values().filter { k -> shown.none { it.kind == k } }
        val due = left.filter { recordDays >= it.needDays || bonus }
        val pick = due.firstNotNullOfOrNull { k -> compute(k, data)?.let { k to it } } ?: return null
        if (late) return if (punishedToday) null else Reveal.Delay(Say("denis.unlock.late", "${bedWord} 넘었네. 분석은 내일 하루 쉰다.", mapOf("bed" to bedWord)))
        val open = if (bonus && recordDays < pick.first.needDays) null
            else Say("denis.unlock.open", "기록 ${recordDays}일 채웠네. 그럼 하나 보여 줄게. 원래 안 보여 주는 건데.", mapOf("n" to "$recordDays"))
        return Reveal.Open(pick.first, recordDays, listOfNotNull(open, pick.second))
    }

    private val BANDS = listOf("아침" to 6..11, "오후" to 12..17, "저녁" to 18..21, "밤" to (22..29))

    private fun bandOf(slot: Int): String {
        val h = FocusCalc.hourOf(slot).let { if (it < 6) it + 24 else it }
        return BANDS.first { h in it.second }.first
    }

    private fun f1(x: Double) = "%.1f".format(x)

    /** 분석 하나를 계산한다. 숫자가 모자라면 null */
    fun compute(k: Insight, d: Data): Say? = when (k) {
        Insight.HOUR -> {
            val by = d.moods.values.flatMap { m -> m.map { bandOf(it.key) to it.value } }.groupBy({ it.first }, { it.second })
                .filterValues { it.size >= 2 }.mapValues { it.value.average() }
            if (by.size < 2) null else {
                val hi = by.maxByOrNull { it.value }!!; val lo = by.minByOrNull { it.value }!!
                Say("denis.insight.hour", "기분 제일 높은 때는 ${hi.key}, 평균 ${f1(hi.value)}. 제일 낮은 때는 ${lo.key}, ${f1(lo.value)}.",
                    mapOf("hi" to hi.key, "lo" to lo.key))
            }
        }
        Insight.WEEKDAY -> {
            val names = listOf("월", "화", "수", "목", "금", "토", "일")
            val by = d.moods.keys.mapNotNull { day -> d.dayAvg(day)?.let { day.dayOfWeek.value to it } }
                .groupBy({ it.first }, { it.second }).mapValues { it.value.average() }
            if (by.size < 3) null else {
                val hi = by.maxByOrNull { it.value }!!; val lo = by.minByOrNull { it.value }!!
                Say("denis.insight.weekday", "${names[hi.key - 1]}요일이 제일 높아, ${f1(hi.value)}. ${names[lo.key - 1]}요일이 제일 낮아, ${f1(lo.value)}.",
                    mapOf("hi" to names[hi.key - 1], "lo" to names[lo.key - 1]))
            }
        }
        Insight.SLEEP -> {
            val pairs = d.sleepMin.mapNotNull { (day, m) -> d.dayAvg(day)?.let { m to it } }
            val enough = pairs.filter { it.first >= 420 }.map { it.second }
            val short = pairs.filter { it.first < 420 }.map { it.second }
            if (enough.size < 2 || short.size < 2) null
            else Say("denis.insight.sleep", "7시간 넘게 잔 날 기분 ${f1(enough.average())}, 덜 잔 날 ${f1(short.average())}.",
                mapOf("enough" to f1(enough.average()), "short" to f1(short.average())))
        }
        Insight.PHONE -> {
            val pairs = d.phoneMin.mapNotNull { (day, m) -> d.dayAvg(day)?.let { m to it } }.sortedBy { it.first }
            if (pairs.size < 6) null else {
                val half = pairs.size / 2
                val lo = pairs.take(half).map { it.second }.average()
                val hi = pairs.drop(half).map { it.second }.average()
                val cut = pairs[half].first
                Say("denis.insight.phone", "폰을 ${HabitCalc.minText(cut)} 넘게 쓴 날 기분 ${f1(hi)}, 덜 쓴 날 ${f1(lo)}.",
                    mapOf("cut" to "$cut"))
            }
        }
        Insight.HABIT -> {
            val k = d.kept.mapNotNull { d.dayAvg(it) }
            val b = d.broke.mapNotNull { d.dayAvg(it) }
            if (k.size < 2 || b.size < 2) null
            else Say("denis.insight.habit", "카드 지킨 날 기분 ${f1(k.average())}, 못 지킨 날 ${f1(b.average())}.",
                mapOf("kept" to f1(k.average()), "broke" to f1(b.average())))
        }
    }

    // ───────── 2. 활동-기분 기록지, 저녁 마무리 ─────────

    fun sheetLine() = Say("denis.sheet", "쓰기 귀찮지? 숫자만 눌러. 나머진 내가 채워 놨어.")

    fun eveningAsk() = Say("denis.evening", "오늘 기분 숫자만 몇 칸 눌러. 끝나면 오늘은 더 안 부를게.")

    fun eveningDone() = Say("denis.evening.done", "기록 끝. 오늘은 더 안 부를게.")

    /** 저녁 마무리 물을 때: 저녁 8시 넘었거나 취침 두 시간 전부터 */
    fun eveningDue(now: LocalDateTime, bedHour: Int, done: Boolean): Boolean {
        if (done) return false
        val h = now.hour
        if (h < UsageCalc.SHEET_START_HOUR) return true
        val bed = if (bedHour < UsageCalc.SHEET_START_HOUR) bedHour + 24 else bedHour
        return h >= 20 || h >= bed - 2
    }

    /** 기록한 날: 기분 숫자를 하나라도 누르거나 글을 쓴 날 */
    fun recordDays(moodDays: Set<LocalDate>, noteDays: Set<LocalDate>) = (moodDays + noteDays).size
}

/** 안전장치. 여기서 나오는 말은 드니스 말투가 아니라 그대로 보여 준다 */
object Safety {
    const val DISCLAIMER = "이 앱은 상담이나 치료를 대신하지 않습니다."

    private val CRISIS = Regex(
        "죽고 ?싶|죽을래|죽어 ?버리|죽어야|자살|자해|사라지고 ?싶|없어지고 ?싶|살기 ?싫|살고 ?싶지 ?않|목숨|뛰어내리|손목|극단적 ?선택|끝내고 ?싶어|그만 ?살"
    )

    fun crisis(text: String): Boolean = CRISIS.containsMatchIn(text)

    const val CALL = "109"
    val CRISIS_LINES = listOf(
        "자살예방상담전화 109: 24시간, 전화로 바로 이야기할 수 있어요.",
        "109로 문자를 보내도 상담원과 이어져요. 문자 요금은 무료예요.",
        "마들랜: 카카오톡 검색에서 '마들랜'을 찾으면 24시간 메신저 상담을 받을 수 있어요.",
    )

    const val MENTAL = "1577-0199"

    /** 최근 2주 기분이 계속 낮은지: 점수 있는 날 10일 이상, 날마다 평균의 평균이 3 이하 */
    fun lowTwoWeeks(dayAvgs: Map<LocalDate, Double>, today: LocalDate): Boolean {
        val l = dayAvgs.filterKeys { !it.isAfter(today) && it.isAfter(today.minusDays(15)) }.values
        return l.size >= 10 && l.average() <= 3.0
    }

    val LOW = Say("safety.low",
        "최근 2주 동안 기분 점수가 계속 낮아요. 혼자 버티지 않아도 돼요. 정신건강 위기상담전화 1577-0199, 사는 곳의 정신건강복지센터, 학교 학생상담센터에서 이야기할 수 있어요.")
}
