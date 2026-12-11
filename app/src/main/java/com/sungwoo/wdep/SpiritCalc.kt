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

    /** 그날 해낸 일을 근거로 드는 말: "어제 공부도 40분 하고 5,000걸음 걷기도 했잖아." 없으면 null */
    fun evidence(d: SpiritDay?, dayWord: String): String? {
        if (d == null) return null
        val parts = buildList {
            if (d.studyMin >= 10) add("공부도 ${HabitCalc.minText(d.studyMin)} 하")
            if (d.steps >= 3000) add("${"%,d".format(d.steps)}걸음 걷기도 하")
            if (d.noticed > 0) add("폰 하다가 멈추기도 하")
            if (d.sleptOnPlan) add("약속한 시간에 눕기도 하")
        }
        if (parts.isEmpty()) return null
        return "$dayWord " + (parts.dropLast(1).map { it + "고" } + (parts.last().removeSuffix("하") + "했잖아.")).joinToString(" ")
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
     * 말투: 두세 살 어린 여동생. 하루 종일 옆에 있어서 오빠가 한 걸 오빠보다 더 잘 기억한다.
     * 차분하고 짧게, 본 것만 말하고 다음 할 거 하나만 정해 준다. 인터넷 말투, 비꼬기, 진단하듯 말하기는 안 한다.
     * 같은 일이 되풀이되면 화내지 않고 단호하게 할 일을 정해 준다.
     */
    fun reframe(text: String, ev: String?, firm: Boolean = false): Say? {
        fun find(vararg w: String) = w.firstOrNull { it in text }
        fun say(kind: String, line: String, q: String) =
            Say("reframe.$kind" + if (ev != null) ".ev" else "", line, buildMap { put("q", q); if (ev != null) put("ev", ev) })

        find("맨날", "항상", "매일 이", "늘 이", "아무것도", "하나도 못", "전혀", "절대", "다 망", "완전 망")?.let { w ->
            val q = clause(text, w)
            // 같은 말이 요즘 자꾸 나오면 받아 주지 않고 끊는다
            if (firm) return Say("reframe.all.firm", "그 말 그만해. 어제 한 거 내가 다 갖고 있어. 오늘 거나 하자.", mapOf("q" to q))
            return say("all", if (ev != null) "또 ${HabitCalc.quoteRae(q)}. $ev 기억 안 나면 기록 보여 줄게."
                else "${HabitCalc.quoteRae(q)}. 진짜 맨날 그랬는지는 기록 보면 나와.", q)
        }
        find("나만", "남들은", "다들 벌써", "뒤처")?.let { w ->
            val q = clause(text, w)
            return say("compare", if (ev != null) "${HabitCalc.quoteRae(q)}. 남 말고 어제 너랑 비교하자. $ev"
                else "${HabitCalc.quoteRae(q)}. 남 기록 말고 어제 네 기록이랑 비교해.", q)
        }
        find("볼 것 같", "싫어할 것 같", "한심하게 볼", "답답하게 볼", "욕할 것 같", "실망할 것 같", "다들 나를", "날 싫어")?.let { w ->
            val q = clause(text, w)
            return say("mind", "${HabitCalc.quoteRae(q)}. 그렇게 말한 사람 없잖아. 확인 안 된 건 내려놔.", q)
        }
        find("어차피", "늦었", "안 될 거", "못 할 거", "망할 거", "망할 것", "떨어질 거")?.let { w ->
            val q = clause(text, w)
            return say("future", if (ev != null) "${HabitCalc.quoteRae(q)}. 결과는 해 보고 정하자. $ev 지금 하나만 해 봐."
                else "${HabitCalc.quoteRae(q)}. 결과는 해 보고 정하자. 지금 하나만.", q)
        }
        find("한심", "쓰레기", "바보", "루저", "실패자", "멍청", "못난")?.let { w ->
            val q = clause(text, w)
            return say("label", if (ev != null) "${HabitCalc.quoteRae(q)}. 남이 너한테 그러면 나 가만 안 있어. 너도 너한테 그러지 마. $ev"
                else "${HabitCalc.quoteRae(q)}. 남이 너한테 그러면 나 가만 안 있어. 너도 너한테 그러지 마.", q)
        }
        find("해야 하는데", "해야 했는데", "했어야", "하면 안 되는데")?.let { w ->
            val q = clause(text, w)
            return say("should", "또 ${HabitCalc.quoteRae(q)}. 그 말로는 안 움직여. 지금 딱 하나만 하자.", q)
        }
        return null
    }

    /**
     * 정령 탭에서 정령이 오빠한테 하는 말. 차분한 여동생 말투로 짧게.
     * 오빠가 적은 글을 되받아치고, 기록을 근거로 들고, 마지막은 오빠가 실제로 한 일로 끝낸다.
     * peopleDaysRecent: 최근 4일 중 누군가와 이어진 글이 있던 날 수 (오늘 제외)
     */
    fun lines(now: LocalDateTime, today: SpiritDay, yesterday: SpiritDay?, peopleDaysRecent: Int,
              meal: Say? = null, extra: Say? = null, sit: SituationCtx? = null,
              lateRun: Int = 0, bed: String = "12시", firmAll: Boolean = false): List<Say> {
        val out = mutableListOf<Say>()
        out += when (now.hour) {
            in 5..10 -> Say("day.open.morning", "일어났어? 오늘 할 거부터 보자.")
            in 11..16 -> Say("day.open.day", "왔어? 오늘 있었던 거 얘기 좀 하자.")
            in 17..21 -> Say("day.open.evening", "왔네. 오늘 하루 정리해 줄게.")
            else -> Say("day.open.night", "아직 안 잤네. 짧게 얘기하고 자자.")
        }
        // 사흘 내리 늦게 잤으면
        if (lateRun >= 3) out += Say("day.late.firm", "오늘은 ${bed}에 불 끈다. 내일 아침에 몇 시에 잤는지 내가 확인할 거야.",
            mapOf("bed" to bed, "n" to "$lateRun"))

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
                "$whenText$where${HabitCalc.quoteRago(q)} 적어 놨더라.", vars)
        }
        // 오늘 적은 글 중 생각이 한쪽으로 치우친 말이 있으면 바로잡는다
        val ev = evidence(today, "오늘") ?: evidence(yesterday, "어제")
        notes.asReversed().firstNotNullOfOrNull { Cbt.challenge(it.text, ev, firmAll) }?.let { out += it }
        // 인지행동치료 한 줄 (버릇, 핵심 믿음, 옛 각본, 걸려 있는 일, 감정, 생활 중 하나)
        if (extra != null) out += extra
        // 끼니때 밥 사진 안 보냈으면
        if (meal != null) out.add(1, meal)

        if (extra != null) {
            // 이미 한 줄 더 했으면 사람 얘기는 건너뛴다
        } else if (notes.any(::withPeople)) {
            out += Say("day.people", "오늘 사람이랑 얘기도 했네. 그런 날은 덜 처지잖아. 내일도 한 명은 보자.")
        } else if (peopleDaysRecent == 0 && now.hour in 10..21) {
            out += Say("day.people.none", "요즘 누구랑 얘기한 날이 없어. 오늘은 한 명한테 연락해. 한 줄이면 돼.")
        }

        val g = gains(today)
        fun has(f: Feed) = g.firstOrNull { it.feed == f }
        out += when {
            has(Feed.PLAN) != null -> Say("day.good.plan",
                "오늘 정한 거 ${today.planDone}개 지켰네. 잘했어.", mapOf("n" to "${today.planDone}"))
            has(Feed.MEAL) != null -> Say("day.good.study",
                "오늘 공부 ${HabitCalc.minText(today.studyMin)} 했네. 내일도 이만큼만 하자.", mapOf("study" to HabitCalc.minText(today.studyMin)))
            has(Feed.NOTICE) != null -> Say("day.good.notice", "폰 하다가 멈췄잖아. 그거 쉬운 거 아니야.")
            yesterday?.sleptOnPlan == true -> Say("day.good.slept", "어젯밤 정한 시간에 누웠네. 오늘도 그렇게 하자.")
            has(Feed.PLAY) != null -> Say("day.good.walk",
                "오늘 ${"%,d".format(today.steps)}걸음 걸었네. 방에만 있는 것보다 훨씬 나아.", mapOf("steps" to "%,d".format(today.steps)))
            has(Feed.PET) != null -> Say("day.good.note", "마음 적어 둔 거 잘했어. 적어 둬야 나도 같이 보지.")
            else -> Say("day.good.none", "아직 한 게 별로 없네. 지금 하나만 하자.")
        }
        return out
    }
}
