package com.sungwoo.wdep

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 습관 하나 잡기. 앱의 뼈대가 되는 네 단계.
 * 1. 끊고 싶은 습관 하나를 성우가 말한다.
 * 2. 폰 사용, 시간, 그때 하던 일, 적은 글로 언제·무엇 뒤에 나오는지 찾고,
 *    그 순간 드는 자동적 사고를 같이 따져서 고친다.
 * 3. 그 순간이 오기 전에 정령이 먼저 말을 건다.
 * 4. '~하면 ~한다' 계획 하나를 SAMI2C3에 맞을 때까지 같이 다듬고, 매일 지켰는지 묻는다.
 *
 * 참고: 실행 의도(implementation intention) Gollwitzer(1999), Gollwitzer & Sheeran(2006) 메타분석.
 * 허용적 사고(permission-giving beliefs) Beck, Wright, Newman & Liese(1993) 'Cognitive Therapy of Substance Abuse'.
 * 좋은 계획의 조건 SAMI2C3 Wubbolding(1988).
 */
data class Focus(
    val id: Long, val start: LocalDate, val habit: String,
    // 기록에서 찾은 것
    val slot: Int = -1, val app: String = "", val hits: Int = 0, val outOf: Int = 0, val avgMin: Int = 0, val where: String = "",
    // 못 지킨 날 '그 생각이 또 나왔어'면 그 순간의 생각과 바꾼 생각을 다룬다
    val thought: String = "", val rework: String = "",
    // 계획 카드 (첫 장 = plan, 예전 기록과 맞추려고 남겨 둠)
    val plan: String = "", val planFrom: LocalDate? = null,
    val kept: Set<LocalDate> = emptySet(), val broke: Set<LocalDate> = emptySet(), val closed: Boolean = false,
    // 드니스 습관 진단 다섯 개: 언제, 어디서, 기분, 그 전에 하던 일, 하고 나서 얻는 것
    val diagMap: Map<String, String> = emptyMap(),
    val cards: List<String> = emptyList(),
    val mini: String = "", val miniAsked: Boolean = false,
    val rethink: Boolean = false,
) {
    val found: Boolean get() = slot >= 0
    fun diag(q: Denis.Q): String = diagMap[q.name].orEmpty()
    fun withDiag(q: Denis.Q, v: String) = copy(diagMap = diagMap + (q.name to v.trim()))
    val diagDone: Boolean get() = Denis.Q.values().all { diag(it).isNotBlank() }
    /** 지금 하는 단계. 2: 진단, 3: 생각 다시 보기, 4: 계획 카드, 5: 매일 지키기 */
    val step: Int get() = when {
        !diagDone -> 2
        rethink && (thought.isBlank() || rework.isBlank()) -> 3
        cards.isEmpty() -> 4
        else -> 5
    }
    fun answered(d: LocalDate) = d in kept || d in broke
    fun with(t: Trigger) = copy(slot = t.slot, app = t.app, hits = t.hits, outOf = t.outOf, avgMin = t.avgMin, where = t.where)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("start", start.toString()).put("habit", habit)
        .put("slot", slot).put("app", app).put("hits", hits).put("outOf", outOf).put("avgMin", avgMin).put("where", where)
        .put("thought", thought).put("rework", rework).put("plan", plan).put("planFrom", planFrom?.toString() ?: "")
        .put("kept", JSONArray(kept.map { it.toString() })).put("broke", JSONArray(broke.map { it.toString() })).put("closed", closed)
        .put("diag", JSONObject().also { o -> diagMap.forEach { (k, v) -> o.put(k, v) } })
        .put("cards", JSONArray(cards)).put("mini", mini).put("miniAsked", miniAsked).put("rethink", rethink)

    companion object {
        private fun dates(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { LocalDate.parse(a!!.getString(it)) }.toSet()
        fun from(s: String?): Focus? = runCatching {
            val o = JSONObject(s ?: return null)
            val plan = o.optString("plan")
            val cards = o.optJSONArray("cards")?.let { a -> (0 until a.length()).map { a.getString(it) } }
                ?: if (plan.isNotBlank()) listOf(plan) else emptyList()
            val d = o.optJSONObject("diag")
            Focus(o.getLong("id"), LocalDate.parse(o.getString("start")), o.optString("habit"),
                o.optInt("slot", -1), o.optString("app"), o.optInt("hits"), o.optInt("outOf"), o.optInt("avgMin"), o.optString("where"),
                o.optString("thought"), o.optString("rework"), plan,
                o.optString("planFrom").takeIf { it.isNotBlank() }?.let(LocalDate::parse),
                dates(o.optJSONArray("kept")), dates(o.optJSONArray("broke")), o.optBoolean("closed"),
                d?.keys()?.asSequence()?.associateWith { d.getString(it) } ?: emptyMap(),
                cards, o.optString("mini"), o.optBoolean("miniAsked"), o.optBoolean("rethink"))
        }.getOrNull()
    }
}

/** 기록에서 찾은 '언제·무엇 뒤에': 시간 칸, 앱, 14일 중 며칠, 한 번에 평균 몇 분, 그때 하던 일 */
data class Trigger(val slot: Int, val app: String, val hits: Int, val outOf: Int, val avgMin: Int, val where: String)

/** 켜기 직전에 스스로 허락해 주는 생각 (허용적 사고) */
enum class Permit(val word: String, val re: Regex) {
    SOON("잠깐만", Regex("잠깐|[0-9]+ ?분만|조금만|하나만|딱 ?하나|금방")),
    AVOID("생각 안 하려고", Regex("생각[을를]? ?(안 ?하|않|하기 싫)|안 하려고|머리 ?(좀 )?식히|잊으려고|불안해서|걱정돼서|도망")),
    REWARD("이 정도는 괜찮아", Regex("피곤|힘들|수고|고생|열심히 했으니|보상|쉬어야|쉴 자격|이 정도는")),
    GIVEUP("어차피", Regex("어차피|이미 늦|망했|글렀|틀렸")),
    LATER("내일 하면 돼", Regex("내일|나중에|이따가|있다가")),
    BORED("심심해", Regex("심심|할 ?게 없|할 ?거 없|지루|따분")),
}

object FocusCalc {
    /** 한 칸에서 이만큼 넘게 쓰면 그 습관이 나온 날로 본다 */
    const val HIT_MIN = 20
    /** 이만큼 되풀이되면 찾았다고 한다 */
    const val MIN_DAYS = 3

    private val APPS = listOf(
        Regex("쇼츠|유튜브|유투브|영상") to Regex("(?i)youtube|유튜브"),
        Regex("인스타|릴스") to Regex("(?i)instagram|인스타"),
        Regex("틱톡") to Regex("(?i)tiktok|틱톡"),
        Regex("웹툰|만화") to Regex("(?i)webtoon|웹툰|카카오페이지"),
        Regex("카톡|카카오톡") to Regex("(?i)kakao|카카오톡"),
        Regex("넷플|넷플릭스|드라마") to Regex("(?i)netflix|넷플릭스|티빙|웨이브|쿠팡플레이"),
        Regex("커뮤|에타|에브리타임|디시") to Regex("(?i)everytime|에브리타임|dcinside|디시|chrome|삼성 인터넷"),
    )
    private val NIGHT = Regex("자기 ?전|잠들기 ?전|누워서|침대|밤|새벽|잘 ?때")

    /** 습관 글에 나온 앱. 모르면 null (그러면 어떤 앱이든 본다) */
    fun appRe(habit: String, labels: Collection<String> = emptyList()): Regex? =
        APPS.firstOrNull { it.first.containsMatchIn(habit) }?.second
            ?: labels.filter { it.isNotBlank() && it in habit }.maxByOrNull { it.length }?.let { Regex(Regex.escape(it)) }

    fun hourOf(slot: Int) = (slot + UsageCalc.SHEET_START_HOUR) % 24

    /** 칸 번호 → '밤 11시', '새벽 1시', '저녁 7시' */
    fun hourWord(slot: Int): String {
        val h = hourOf(slot)
        val h12 = if (h % 12 == 0) 12 else h % 12
        return when (h) {
            0 -> "밤 12시"
            in 1..4 -> "새벽 ${h}시"
            in 5..11 -> "아침 ${h}시"
            in 12..17 -> "오후 ${h12}시"
            in 18..20 -> "저녁 ${h12}시"
            else -> "밤 ${h12}시"
        }
    }

    /** 계획에 넣는 시각 말: '11시', '12시' */
    fun atWord(slot: Int): String = hourOf(slot).let { h -> "${if (h % 12 == 0) 12 else h % 12}시" }

    /**
     * 최근 기록에서 그 습관이 언제 시작되는지 찾는다.
     * 같은 칸에서 되풀이된 날이 제일 많은 칸을 고르고, 바로 앞 칸도 거의 그러면 앞 칸을 시작으로 본다.
     * whereOf(날짜, 칸)은 그때 하던 일 ("집에 와서 "). bedSlot은 목표 취침 시각의 칸.
     */
    fun find(habit: String, days: List<DaySummary>, whereOf: (LocalDate, Int) -> String = { _, _ -> "" }, bedSlot: Int = -1): Trigger? {
        if (days.isEmpty()) return null
        val re = appRe(habit, days.flatMap { it.hourTop })
        val night = NIGHT.containsMatchIn(habit)
        data class Hit(val date: LocalDate, val min: Int, val app: String)
        val bySlot = mutableMapOf<Int, MutableList<Hit>>()
        days.forEach { d ->
            val date = runCatching { LocalDate.parse(d.date) }.getOrNull() ?: return@forEach
            for (slot in 0 until 24) {
                if (night && hourOf(slot) !in setOf(21, 22, 23, 0, 1, 2, 3)) continue
                val app = d.hourTop.getOrNull(slot).orEmpty()
                val min = if (re == null) d.hours.getOrNull(slot) ?: 0
                    else if (re.containsMatchIn(app)) d.hourTopMin.getOrNull(slot) ?: 0 else 0
                if (min >= HIT_MIN && app.isNotEmpty()) bySlot.getOrPut(slot) { mutableListOf() } += Hit(date, min, app)
            }
        }
        var best = bySlot.maxWithOrNull(compareBy<Map.Entry<Int, MutableList<Hit>>> { it.value.size }.thenBy { it.value.sumOf { h -> h.min } })
            ?.key ?: return null
        if ((bySlot[best]?.size ?: 0) < MIN_DAYS) return null
        // 바로 앞 칸도 거의 같은 날들이면 거기서 시작하는 것
        repeat(2) {
            val prev = (best + 23) % 24
            val n = bySlot[prev]?.size ?: 0
            if (n >= MIN_DAYS && n * 10 >= (bySlot[best]?.size ?: 0) * 7) best = prev
        }
        val hits = bySlot.getValue(best)
        val app = hits.groupingBy { it.app }.eachCount().maxByOrNull { it.value }!!.key
        val whereCount = hits.map { whereOf(it.date, best) }.filter { it.isNotBlank() }.groupingBy { it }.eachCount()
        val where = whereCount.maxByOrNull { it.value }?.takeIf { it.value * 2 >= hits.size }?.key
            ?: if (bedSlot >= 0 && ((bedSlot - best + 24) % 24) in 0..2) "자기 전에 " else ""
        return Trigger(best, app, hits.map { it.date }.distinct().size, days.size, hits.map { it.min }.average().toInt(), where)
    }

    /** 1단계: 끊고 싶은 습관 묻기. 기록에 눈에 띄는 게 있으면 먼저 짚는다 */
    fun startAsk(guess: Trigger?): Say = if (guess != null) Say("focus.start.guess",
        "요즘 ${hourWord(guess.slot)}마다 ${guess.app} 오래 보더라. ${guess.outOf}일 중에 ${guess.hits}일. 이거 하나 잡을까? 다른 거면 직접 말해.",
        mapOf("app" to guess.app, "hits" to "${guess.hits}"))
    else Say("focus.start", "끊고 싶은 습관 하나만 말해 봐. '자기 전에 쇼츠 보는 거'처럼. 하나만 잡자.")

    fun habitAsk() = Say("focus.habit.write", "끊고 싶은 거 하나만. 짧게.")

    fun guessHabit(t: Trigger) = "${hourWord(t.slot)}에 ${t.app} 오래 보는 거"

    /** 2단계: 찾은 것 */
    fun foundLine(f: Focus): Say = Say("focus.found",
        "찾았어. ${f.outOf}일 중에 ${f.hits}일, ${f.where}${hourWord(f.slot)}쯤 ${f.app} 켰어. 한 번 켜면 평균 ${HabitCalc.minText(f.avgMin)}이야.",
        mapOf("app" to f.app, "hits" to "${f.hits}", "where" to f.where.trim()))

    fun notFound() = Say("focus.notfound", "기록이 아직 적어서 언제 나오는지는 못 찾았어. 며칠 더 보고 알려 줄게. 생각부터 보자.")

    /** 그 시간 앞뒤 두 시간 안에 적은 글 중, 켜기 직전 생각으로 보이는 것 */
    fun nearThought(notes: List<Note>, f: Focus): String? {
        if (!f.found) return null
        val near = notes.filter { n -> ((f.slot - UsageCalc.slotOf(n.time) + 24) % 24) in 0..2 && !MealCalc.isMeal(n) }
            .sortedByDescending { it.time }
        val n = near.firstOrNull { permit(it.text) != null || Cbt.find(it.text) != null } ?: return null
        val w = permit(n.text)?.let { p -> p.re.find(n.text)?.value } ?: Cbt.find(n.text)?.second ?: return null
        // 그 말이 든 문장 그대로. 너무 길면 앞뒤를 자른다
        val sentence = Cbt.sentences(n.text).firstOrNull { w in it }?.trim()?.trimEnd('.', '!', '?') ?: return SpiritCalc.clause(n.text, w)
        return if (sentence.length <= 40) sentence else SpiritCalc.clause(n.text, w)
    }

    fun thoughtAsk(f: Focus, quote: String?): Say = if (quote != null) Say("focus.thought.quote",
        "그 시간쯤 ${HabitCalc.quoteRago(quote)} 적은 날이 있어. 켜기 직전에 드는 생각이 이거야?", mapOf("quote" to quote))
    else Say("focus.thought", "${f.app.ifBlank { "그거" }} 켜기 직전에 무슨 생각 들어? 머릿속에 지나가는 말 그대로.", mapOf("app" to f.app))

    fun thoughtWrite() = Say("focus.thought.write", "켜기 직전에 지나가는 말 그대로 써 봐.")

    fun permit(text: String): Permit? = Permit.values().firstOrNull { it.re.containsMatchIn(text) }

    private fun usualMin(f: Focus) = if (f.avgMin > 0) HabitCalc.minText(f.avgMin) else "한 시간"

    /** 그 생각을 따진다: 기록에 있는 걸 근거로. 증거는 '정말 그래?'에 대한 답 */
    fun challenge(thought: String, f: Focus): Say {
        val m = usualMin(f)
        val q = HabitCalc.firstSentence(thought)
        return when (permit(thought)) {
            Permit.SOON -> Say("focus.c.soon", "'잠깐만'이 잠깐이었던 적 있어? 그 시간에 켜면 평균 ${m}이었어.", mapOf("min" to m))
            Permit.AVOID -> Say("focus.c.avoid", "보는 동안 걱정은 안 없어져. 뒤로 밀릴 뿐이야. 끄고 나면 그대로 있잖아.")
            Permit.REWARD -> Say("focus.c.reward", "쉬는 건 맞아. 근데 그거 보고 나면 더 피곤했잖아. 쉬는 거랑 보는 건 달라.")
            Permit.GIVEUP -> Say("focus.c.giveup", "'어차피'는 끝난 게 아니야. 지금 끄면 오늘 남은 거 아직 건져.")
            Permit.LATER -> Say("focus.c.later", "내일의 너도 오늘 너만큼 피곤해. 미루면 내일 할 게 두 배야.")
            Permit.BORED -> Say("focus.c.bored", "심심한 건 10분이면 지나가. 그 10분만 넘기면 돼.")
            null -> Cbt.challenge(thought, null)
                ?: Say("focus.c.other", "'$q'. 이 말 나오면 결국 켜게 되는 거야. 이 말부터 바꿔 두자.", mapOf("q" to q))
        }
    }

    /** 바꾼 생각으로 내밀 한 줄 */
    fun suggest(thought: String, f: Focus): String {
        val m = usualMin(f)
        return when (permit(thought)) {
            Permit.SOON -> "잠깐이 아니라 보통 ${m}이다"
            Permit.AVOID -> "봐도 걱정은 그대로다. 할 거 하나 하면 줄어든다"
            Permit.REWARD -> "쉬려면 폰을 내려놔야 쉬어진다"
            Permit.GIVEUP -> "늦었어도 남은 건 건질 수 있다"
            Permit.LATER -> "미뤄도 덜 피곤해지지 않는다. 오늘 할 건 오늘 한다"
            Permit.BORED -> "그 기분은 10분이면 지나간다"
            null -> Cbt.find(thought)?.let { "그건 생각일 뿐이고, 기록은 다르다" } ?: "지금 안 켜도 아무 일 없다"
        }
    }

    fun reworkAsk(fix: String) = Say("focus.rework", "그 생각 대신 그 순간에 너한테 할 말 하나 정하자. '$fix' 어때?", mapOf("fix" to fix))

    fun reworkWrite() = Say("focus.rework.write", "네 말로 한 줄. 그 순간 너한테 할 말.")

    /** 바꾼 생각에 또 허락하는 말이나 치우친 말이 들어 있으면 한 번 더 */
    fun reworkCheck(text: String): Say? {
        // '잠깐이 아니라 …'처럼 그 말을 부정하는 건 괜찮다
        val t = text.replace(Regex("\\S+ 아니라"), "")
        val w = permit(t)?.let { p -> p.re.find(t)?.value } ?: Cbt.find(t)?.second ?: return null
        return Say("focus.rework.again", "그것도 '$w' 들어가 있어. 그 말이 또 켜게 만드는 거야. 사실만 남겨서 다시.", mapOf("w" to w))
    }

    fun reworkSet(f: Focus): Say = if (f.found) Say("focus.rework.set",
        "좋아. '${f.rework}'. ${hourWord(f.slot)} 되기 전에 이 말 먼저 해 줄게.", mapOf("rework" to f.rework))
    else Say("focus.rework.set.nofind", "좋아. '${f.rework}'. 언제 나오는지 찾으면 그 전에 이 말 먼저 해 줄게.", mapOf("rework" to f.rework))

    /** 4단계 */
    fun planAsk(f: Focus): Say = Say("focus.plan",
        "이제 '~하면 ~한다'로 하나만 정하자. ${if (f.found) "${f.where}${hourWord(f.slot)} 되면" else "그 순간이 오면"} 뭘 할 건지.")

    fun planWrite() = Say("focus.plan.write", "한 줄로 써 봐. 언제, 뭘 할지.")

    /** 매일 묻는 말에서는 '오늘'을 뗀다 */
    fun planText(f: Focus) = (f.cards.firstOrNull() ?: f.plan).replace(Regex("^(오늘|내일) ?(밤 )?"), "")

    fun planSet(f: Focus): Say = Say("focus.plan.set",
        if (f.found) "${hourWord(f.slot)} 10분 전에 내가 먼저 말할게. 내일 아침에 지켰는지 물어볼 거야."
        else "내일 아침에 지켰는지 물어볼게.")

    fun checkAsk(f: Focus, d: LocalDate, today: LocalDate) = Say("focus.check",
        "${StageCalc.dayWord(d, today)} '${planText(f)}' 지켰어?", mapOf("plan" to planText(f)))

    fun checked(f: Focus, d: LocalDate): Say = when {
        d in f.kept -> Say("focus.kept", "지켰네. ${f.kept.size}번째야. 오늘도 그 전에 먼저 말할게.", mapOf("n" to "${f.kept.size}"))
        d.minusDays(1) in f.broke -> Say("focus.broke.firm",
            "어제도 못 지켰잖아. 오늘은 ${if (f.found) hourWord(f.slot) else "그 시간"} 되기 전에 내가 부를게. 부르면 바로 해.")
        else -> Say("focus.broke", "못 지켰구나. 오늘 다시 하자.")
    }

    /** 사흘 내리 못 지키면 계획보다 생각이 센 것: 2단계로 돌아간다 */
    fun stuck(f: Focus, today: LocalDate) = (1L..3L).all { today.minusDays(it) in f.broke }

    fun thinkAgain() = Say("focus.think", "사흘 내리 못 지켰어. 계획보다 그때 드는 생각이 더 센 거야. 그 생각부터 다시 보자.")

    fun todayLine(f: Focus): Say = Say("focus.today",
        "오늘도 '${planText(f)}'. ${if (f.found) "${hourWord(f.slot)} 전에 먼저 말할게." else "내일 물어볼게."}", mapOf("plan" to planText(f)))

    /** 3단계: 그 시간 30분 전에 먼저 거는 말 (드니스 예보) */
    fun warn(f: Focus): List<Say> = Denis.warn(f)

    /** 예전 6.0의 10분 전 말 */
    fun warnOld(f: Focus): List<Say> {
        val first = when {
            f.where.startsWith("집에 와서") -> Say("focus.warn.home", "이제 집 도착이지?")
            f.where.startsWith("자기 전에") -> Say("focus.warn.bed", "이제 곧 잘 시간이야.")
            else -> Say("focus.warn.time", "곧 ${hourWord(f.slot)}야. ${f.app} 켜는 시간.", mapOf("app" to f.app))
        }
        val plan = if (f.plan.isNotBlank()) Say("focus.warn.plan", "'${planText(f)}' 하기로 했잖아. 그거부터.", mapOf("plan" to planText(f)))
            else Say("focus.warn.stop", "${f.app.ifBlank { "폰" }} 켜기 전에 한 번만 멈추자.")
        val think = f.rework.takeIf { it.isNotBlank() }?.let {
            Say("focus.warn.rework", "'${Permit.values().firstOrNull { p -> p.re.containsMatchIn(f.thought) }?.word ?: HabitCalc.firstSentence(f.thought)}' 소리 나오면, $it.",
                mapOf("rework" to it))
        }
        return listOfNotNull(first, plan, think)
    }

    /** 다음에 먼저 말 걸 시각: 그 칸 30분 전 */
    fun nextWarn(f: Focus, now: LocalDateTime): LocalDateTime? {
        if (!f.found || f.closed) return null
        var t = now.toLocalDate().atTime(hourOf(f.slot), 0).minusMinutes(Denis.WARN_BEFORE_MIN)
        while (!t.isAfter(now)) t = t.plusDays(1)
        return t
    }
}

// ───────────── 휴대폰 쪽: 기록에서 찾기, 미리 말 걸기 ─────────────

/** 최근 14일 기록에서 그 습관이 나오는 때를 찾는다 */
fun Store.findTrigger(habit: String, now: LocalDateTime = LocalDateTime.now()): Trigger? {
    val today = UsageCalc.sheetDate(now)
    val days = (1L..14L).mapNotNull { usage(today.minusDays(it)) }
    val bedSlot = UsageCalc.slotOf(today.atTime(bedtime))
    return FocusCalc.find(habit, days, { d, slot ->
        val h = FocusCalc.hourOf(slot)
        val t = if (h < UsageCalc.SHEET_START_HOUR) d.plusDays(1).atTime(h, 0) else d.atTime(h, 0)
        Situation.around(t, situation(d))
    }, bedSlot)
}

/** 아직 습관을 안 정했을 때 먼저 짚어 볼 것: 제일 자주 되풀이된 오래 쓰기 */
fun Store.focusGuess(now: LocalDateTime = LocalDateTime.now()): Trigger? {
    val today = UsageCalc.sheetDate(now)
    val days = (1L..14L).mapNotNull { usage(today.minusDays(it)) }
    val p = HabitCalc.patterns(days).firstOrNull() ?: return null
    return Trigger(p.slot, p.app, p.days, days.size, p.avgMin, "")
}

/** 아직 못 찾았으면 다시 찾아 본다 */
fun Store.focusNow(now: LocalDateTime = LocalDateTime.now()): Focus? {
    val f = focus ?: return null
    if (f.found || f.closed) return f
    val t = findTrigger(f.habit, now)
    if (t != null) return f.with(t).also { focus = it }
    // 기록에서 못 찾았어도 진단에서 말한 시각이 있으면 그 시간으로 예보한다
    val h = Denis.hourIn(f.diag(Denis.Q.TIME)) ?: return f
    return f.copy(slot = UsageCalc.slotOf(now.toLocalDate().atTime(h, 0))).also { focus = it }
}

object FocusAlarm {
    private const val CHANNEL = "focus_v1"
    private const val NOTI_ID = 1301

    fun scheduleNext(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = alarm(ctx)
        am.cancel(pi)
        val st = Store(ctx)
        if (!st.alertsOn) return
        val f = st.focus ?: return
        val at = FocusCalc.nextWarn(f, LocalDateTime.now()) ?: return
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi) }
        catch (_: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi) }
    }

    private fun alarm(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 21, Intent(ctx, FocusReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun show(ctx: Context, f: Focus) {
        val s = Store(ctx)
        val lines = Voice.apply(FocusCalc.warn(f), s.voiceFixes())
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "위험 시간 예보", NotificationManager.IMPORTANCE_HIGH))
        val open = Intent(ctx, HabitNudgeActivity::class.java).putExtra("says", Say.listToJson(lines))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(ctx, 22, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = lines.joinToString(" ") { it.text }
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_moon)
            .setContentTitle(s.spiritName)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTI_ID, n)
        // 앱 막기(접근성)가 켜져 있으면 바로 정령 화면을 띄울 수 있다
        try { ctx.startActivity(open) } catch (_: Exception) {}
    }
}

class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val s = Store(ctx)
        val now = LocalDateTime.now()
        // 꺼 두었거나, 저녁 기록을 끝냈거나, 2시간 안에 불렀거나, 오늘 정한 횟수를 다 썼으면 부르지 않는다
        if (s.mayAlert(now)) s.focus?.takeIf { it.found && !it.closed }?.let { FocusAlarm.show(ctx, it); s.markAlert(now) }
        FocusAlarm.scheduleNext(ctx)
    }
}
