package com.sungwoo.wdep

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 키우는 정령. 성우가 잘한 일만 정령에게 힘이 되고, 못 한 날에도 깎이는 건 없다 (정적 강화만).
 * 안드로이드 기능을 쓰지 않아서 컴퓨터에서 시험할 수 있다.
 */
enum class Feed(val what: String, val forSpirit: String) {
    MEAL("공부", "밥"),
    SLEEP("약속한 시간에 눕기", "잘 자기"),
    PLAY("걷기", "같이 놀기"),
    PET("기록하기", "쓰다듬기"),
    NOTICE("폰 앞에서 알아차리기", "마음 돌보기"),
    PEOPLE("사람과 이어지기", "함께하기"),
    PLAN("플래너 계획 지키기", "약속 지키기"),
    EAT("밥 챙겨 먹기", "같이 먹기"),
    TRY("행동 실험 해 보기", "같이 도전하기"),
    SCRIPT("새 각본 쓰기", "새로 약속하기"),
}

/** 하루 동안 한 일 (기록지 하루: 오전 6시 ~ 다음 날 오전 6시) */
data class SpiritDay(
    val date: LocalDate,
    val studyMin: Int = 0,
    val sleptOnPlan: Boolean = false,
    val steps: Int = 0,
    val notes: List<Note> = emptyList(),
    val noticed: Int = 0,
    val changed: Int = 0,
    val planDone: Int = 0,
    val tried: Int = 0,       // 그날 해 본 행동 실험 수
    val decided: Boolean = false, // 그날 새 각본(새 결정)을 썼는지
) {
    /** 밥 사진 글을 뺀, 성우가 직접 적은 글 */
    val written: List<Note> get() = notes.filterNot(MealCalc::isMeal)
    val meals: Int get() = notes.count(MealCalc::isMeal)
}

data class Gain(val feed: Feed, val points: Int, val detail: String)

data class Stage(val from: Int, val name: String)

object SpiritCalc {
    val STAGES = listOf(
        Stage(0, "아기 정령"), Stage(60, "어린 정령"), Stage(200, "소녀 정령"),
        Stage(450, "자라는 정령"), Stage(900, "어른 정령"),
    )

    /** 사람을 만나거나 연락한 걸 알아보는 말 */
    private val PEOPLE_WORDS = listOf(
        "만났", "만나서", "만나고", "통화", "전화했", "전화 했", "연락했", "연락 했", "같이", "함께",
        "친구", "엄마", "아빠", "어머니", "아버지", "형이랑", "형한테", "누나", "동생", "선배", "후배", "동기",
        "교수님", "조원", "팀원", "밥 먹었", "카톡 했", "얘기했", "얘기 했", "이야기했",
    )

    fun withPeople(n: Note): Boolean = PEOPLE_WORDS.any { it in n.text }

    fun gains(d: SpiritDay): List<Gain> = buildList {
        if (d.studyMin >= 10) add(Gain(Feed.MEAL, minOf(12, d.studyMin / 10), HabitCalc.minText(d.studyMin)))
        if (d.sleptOnPlan) add(Gain(Feed.SLEEP, 5, "약속한 시간에 누움"))
        if (d.steps >= 1000) add(Gain(Feed.PLAY, minOf(8, d.steps / 1000), "%,d걸음".format(d.steps)))
        if (d.written.isNotEmpty()) add(Gain(Feed.PET, minOf(6, d.written.size * 2), "${d.written.size}번 적음"))
        if (d.meals > 0) add(Gain(Feed.EAT, minOf(6, d.meals * 2), "${d.meals}끼 사진"))
        if (d.tried > 0) add(Gain(Feed.TRY, minOf(10, d.tried * 5), "${d.tried}번 해 봄"))
        if (d.decided) add(Gain(Feed.SCRIPT, 20, "내 각본을 새로 씀"))
        if (d.noticed > 0) add(Gain(Feed.NOTICE, minOf(8, d.noticed * 2 + d.changed * 2),
            if (d.changed > 0) "${d.noticed}번 알아차리고 ${d.changed}번 멈춤" else "${d.noticed}번 알아차림"))
        if (d.notes.any(::withPeople)) add(Gain(Feed.PEOPLE, 4, "누군가와 이어진 시간"))
        if (d.planDone > 0) add(Gain(Feed.PLAN, minOf(9, d.planDone * 3), "${d.planDone}개 지킴"))
    }

    fun total(days: List<SpiritDay>): Int = days.sumOf { d -> gains(d).sumOf { it.points } }

    fun stageIndex(total: Int): Int = STAGES.indexOfLast { total >= it.from }.coerceAtLeast(0)

    /** 다음 단계까지 얼마나 왔는지 (0~1). 마지막 단계면 1 */
    fun progress(total: Int): Float {
        val i = stageIndex(total)
        val next = STAGES.getOrNull(i + 1) ?: return 1f
        val from = STAGES[i].from
        return ((total - from).toFloat() / (next.from - from)).coerceIn(0f, 1f)
    }

    fun toNext(total: Int): Int? = STAGES.getOrNull(stageIndex(total) + 1)?.let { it.from - total }

    /** 그날 해낸 일을 근거로 들이미는 말: "어제 공부도 40분 하고 5,000걸음 걷기도 했거든?" 없으면 null */
    fun evidence(d: SpiritDay?, dayWord: String): String? {
        if (d == null) return null
        val parts = buildList {
            if (d.studyMin >= 10) add("공부도 ${HabitCalc.minText(d.studyMin)} 하")
            if (d.steps >= 3000) add("${"%,d".format(d.steps)}걸음 걷기도 하")
            if (d.noticed > 0) add("폰 하다가 멈추기도 하")
            if (d.sleptOnPlan) add("약속한 시간에 눕기도 하")
        }
        if (parts.isEmpty()) return null
        return "$dayWord " + (parts.dropLast(1).map { it + "고" } + (parts.last().removeSuffix("하") + "했거든?")).joinToString(" ")
    }

    /** 오빠가 적은 글에서 그 말이 들어간 문장을 따온다. 길면 그 말 언저리만 */
    fun clause(text: String, word: String): String {
        val sentences = text.split(Regex("[.?!。\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }
        val s = sentences.firstOrNull { word in it } ?: word
        if (s.length <= 22) return s
        val words = s.split(' ')
        val at = words.indexOfFirst { word.split(' ').first() in it }.coerceAtLeast(0)
        var from = at; var to = at + 1
        fun len() = words.subList(from, to).joinToString(" ").length
        while (to < words.size && len() + words[to].length + 1 <= 22) to++
        while (from > 0 && len() + words[from - 1].length + 1 <= 22) from--
        return words.subList(from, to).joinToString(" ")
    }

    /**
     * 적은 글에 생각이 한쪽으로 치우친 말이 있으면 바로잡는 한 줄.
     * 말투: 툭툭 던지는 여동생 (성우가 고른 기준 문장:
     * "또 '맨날 이 모양'이래. 어제 공부도 하고 걷기도 했거든? 기억 안 나면 내가 기록 보여 줄까?").
     * 오빠가 쓴 말을 그대로 되받아치고, 기록을 근거로 들이민다. 다정하게 챙기지 않고, 아픈 마음을 비웃지도 않는다.
     */
    fun reframe(text: String, ev: String?): Say? {
        fun find(vararg w: String) = w.firstOrNull { it in text }
        fun say(kind: String, line: String, q: String) =
            Say("reframe.$kind" + if (ev != null) ".ev" else "", line, buildMap { put("q", q); if (ev != null) put("ev", ev) })

        find("맨날", "항상", "매일 이", "늘 이", "아무것도", "하나도 못", "전혀", "절대", "다 망", "완전 망")?.let { w ->
            val q = clause(text, w)
            return say("all", if (ev != null) "또 ${HabitCalc.quoteRae(q)}. $ev 기억 안 나면 내가 기록 보여 줄까?"
                else "또 ${HabitCalc.quoteRae(q)}. 진짜 맨날 그랬는지 기록 보면 바로 나오거든?", q)
        }
        find("나만", "남들은", "다들 벌써", "뒤처")?.let { w ->
            val q = clause(text, w)
            return say("compare", if (ev != null) "${HabitCalc.quoteRae(q)}. 또 남 얘기냐? $ev 남 말고 어제 너랑 비교하자."
                else "${HabitCalc.quoteRae(q)}. 또 남 얘기냐? 남 말고 어제 너랑 비교하라니까.", q)
        }
        find("볼 것 같", "싫어할 것 같", "한심하게 볼", "답답하게 볼", "욕할 것 같", "실망할 것 같", "다들 나를", "날 싫어")?.let { w ->
            val q = clause(text, w)
            return say("mind", "${HabitCalc.quoteRae(q)}. 누가 그렇게 말했냐? 아무도 안 했거든. 혼자 정해 놓고 혼자 속상해하는 거 다 알거든. 확인 안 된 건 버리자.", q)
        }
        find("어차피", "늦었", "안 될 거", "못 할 거", "망할 거", "망할 것", "떨어질 거")?.let { w ->
            val q = clause(text, w)
            return say("future", if (ev != null) "${HabitCalc.quoteRae(q)}. 해 보지도 않고 결과부터 정했냐? $ev 지금 하나만 해 봐."
                else "${HabitCalc.quoteRae(q)}. 해 보지도 않고 결과부터 정했냐? 그냥 지금 하나만 해 봐.", q)
        }
        find("한심", "쓰레기", "바보", "루저", "실패자", "멍청", "못난")?.let { w ->
            val q = clause(text, w)
            return say("label", if (ev != null) "${HabitCalc.quoteRae(q)}. 남이 너한테 그러면 나 가만 안 있거든? 네가 너한테 그러는 것도 똑같은 거야. $ev"
                else "${HabitCalc.quoteRae(q)}. 남이 너한테 그러면 나 가만 안 있거든? 네가 너한테 그러는 것도 똑같은 거야.", q)
        }
        find("해야 하는데", "해야 했는데", "했어야", "하면 안 되는데")?.let { w ->
            val q = clause(text, w)
            return say("should", "또 ${HabitCalc.quoteRae(q)}. 그 말 백 번 해 봤자 안 움직이잖아. 지금 딱 하나만 하자.", q)
        }
        return null
    }

    /**
     * 정령 탭에서 정령이 오빠한테 하는 말. 툭툭 던지는 여동생 말투로, 주도권은 정령이 쥔다.
     * 오빠가 적은 글을 되받아치고, 기록을 근거로 들이밀고, 마지막은 오빠가 실제로 한 일로 끝낸다.
     * peopleDaysRecent: 최근 4일 중 누군가와 이어진 글이 있던 날 수 (오늘 제외)
     */
    fun lines(now: LocalDateTime, today: SpiritDay, yesterday: SpiritDay?, peopleDaysRecent: Int,
              meal: Say? = null, extra: Say? = null, sit: SituationCtx? = null): List<Say> {
        val out = mutableListOf<Say>()
        out += when (now.hour) {
            in 5..10 -> Say("day.open.morning", "일어났네? 오늘 뭐 하는지 내가 다 볼 거거든. 각오해.")
            in 11..16 -> Say("day.open.day", "왔냐? 오늘 뭐 했는지 나 다 보고 있었거든?")
            in 17..21 -> Say("day.open.evening", "왔네. 오늘 하루 어땠는지 내가 말해 줄게.")
            else -> Say("day.open.night", "아직도 안 자냐? 그럼 오늘 얘기나 좀 하자.")
        }

        val notes = today.written.filter { !it.time.isAfter(now) }.sortedBy { it.time }
        val last = notes.lastOrNull()
        if (last != null) {
            val q = HabitCalc.firstSentence(last.text)
            val m = java.time.Duration.between(last.time, now).toMinutes()
            val vars = buildMap {
                put("q", q)
                if (m < 600) put("ago", HabitCalc.ago(m))
                Situation.of(last, sit).takeIf { it.isNotEmpty() }?.let { put("place", it.trim()) }
            }
            val whenText = if (m < 600) "${HabitCalc.ago(m)} 전에 " else "오늘 "
            val where = Situation.of(last, sit)
            out += Say("day.note" + (if (m < 600) ".ago" else "") + (if (where.isNotEmpty()) ".place" else ""),
                "$whenText$where${HabitCalc.quoteRago(q)} 적었더라? 내가 못 본 줄 알았지?", vars)
        }
        // 오늘 적은 글 중 생각이 한쪽으로 치우친 말이 있으면 바로잡는다
        val ev = evidence(today, "오늘") ?: evidence(yesterday, "어제")
        notes.asReversed().firstNotNullOfOrNull { Cbt.challenge(it.text, ev) }?.let { out += it }
        // 인지행동치료 한 줄 (버릇, 핵심 믿음, 옛 각본, 걸려 있는 일, 감정, 생활 중 하나)
        if (extra != null) out += extra
        // 끼니때 밥 사진 안 보냈으면
        if (meal != null) out.add(1, meal)

        if (extra != null) {
            // 이미 한 줄 더 했으면 사람 얘기는 건너뛴다
        } else if (notes.any(::withPeople)) {
            out += Say("day.people", "오늘 사람이랑 얘기도 했더라? 그런 날은 확실히 덜 처지잖아. 내일도 한 명은 만나자.")
        } else if (peopleDaysRecent == 0 && now.hour in 10..21) {
            out += Say("day.people.none", "요즘 누구랑 얘기한 날이 하나도 없던데? 오늘은 한 명한테 연락이라도 해 봐. 한 줄이면 돼.")
        }

        val g = gains(today)
        fun has(f: Feed) = g.firstOrNull { it.feed == f }
        out += when {
            has(Feed.PLAN) != null -> Say("day.good.plan",
                "플래너 ${today.planDone}개 지켰더라? 자기가 정한 거 자기가 지킨 거니까 그건 인정.", mapOf("n" to "${today.planDone}"))
            has(Feed.MEAL) != null -> Say("day.good.study",
                "오늘 공부 ${HabitCalc.minText(today.studyMin)} 한 건 인정. 내일도 그 정도는 하자.", mapOf("study" to HabitCalc.minText(today.studyMin)))
            has(Feed.NOTICE) != null -> Say("day.good.notice", "폰 하다가 멈춘 거, 그거 쉬운 거 아니거든? 그건 잘했다.")
            yesterday?.sleptOnPlan == true -> Say("day.good.slept", "어젯밤 약속한 시간에 누운 건 잘했다. 오늘도 그렇게 하자.")
            has(Feed.PLAY) != null -> Say("day.good.walk",
                "오늘 ${"%,d".format(today.steps)}걸음 걸었더라? 방에만 있는 것보다 훨씬 낫잖아.", mapOf("steps" to "%,d".format(today.steps)))
            has(Feed.PET) != null -> Say("day.good.note", "오늘 마음 적어 둔 건 잘했다. 적어 놔야 내가 뭐라도 말해 주지.")
            else -> Say("day.good.none", "오늘은 아직 한 게 별로 없네? 지금부터 하나만 하자. 그래야 내가 칭찬할 거리가 생기지.")
        }
        return out
    }
}
