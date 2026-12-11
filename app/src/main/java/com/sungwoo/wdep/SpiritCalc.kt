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
)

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
        if (d.notes.isNotEmpty()) add(Gain(Feed.PET, minOf(6, d.notes.size * 2), "${d.notes.size}번 적음"))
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

    /** 그날 해낸 일을 근거로 말할 때 쓰는 짧은 말. 없으면 null */
    fun evidence(d: SpiritDay?, dayWord: String): String? {
        if (d == null) return null
        val parts = buildList {
            if (d.studyMin >= 10) add("공부 ${HabitCalc.minText(d.studyMin)} 했")
            if (d.steps >= 3000) add("${"%,d".format(d.steps)}걸음 걸었")
            if (d.noticed > 0) add("폰 앞에서 멈췄")
            if (d.sleptOnPlan) add("약속한 시간에 누웠")
        }
        if (parts.isEmpty()) return null
        return "$dayWord " + parts.joinToString("고 ") + "거든?"
    }

    /**
     * 적은 글에 생각이 한쪽으로 치우친 말이 있으면 바로잡아 주는 한 줄.
     * 말투: 툭툭 던지는 여동생. 대화 주도권을 정령이 쥐고, 허락을 구하지 않고 근거를 직접 들이민다.
     * 어려운 용어는 쓰지 않고, 그날 실제로 한 일을 근거로 든다. 편이 되어 주되 아픈 마음을 비웃지 않는다.
     */
    fun reframe(text: String, ev: String?): String? {
        // 찾는 말 → 정령이 되짚어 말할 때 쓰는 모양
        fun find(vararg w: Pair<String, String>) = w.firstOrNull { it.first in text }?.second
        fun rago(d: String) = "'$d'${HabitCalc.iraGo(d).removePrefix(d)}"
        val e = if (ev != null) "$ev " else ""
        val show = if (ev != null) "기억 안 나면 내가 기록 보여 줄게." else ""

        find("맨날" to "맨날", "항상" to "항상", "매일 이" to "매일", "늘 이" to "늘", "아무것도" to "아무것도",
            "하나도 못" to "하나도 못 했다", "전혀" to "전혀", "절대" to "절대", "다 망" to "다 망했다", "완전 망" to "완전 망했다")?.let { d ->
            return "또 ${rago(d)} 그러네. ${e}$show".trim()
        }
        find("나만" to "", "남들은" to "", "다들 벌써" to "", "뒤처" to "")?.let {
            return "또 남이랑 비교하고 있네. ${e}오빠는 어제의 오빠랑만 비교하면 돼.".trim()
        }
        find("볼 것 같" to "", "싫어할 것 같" to "", "한심하게 볼" to "", "답답하게 볼" to "", "욕할 것 같" to "",
            "실망할 것 같" to "", "다들 나를" to "", "날 싫어" to "")?.let {
            return "그렇게 볼 거라고 누가 그랬는데. 아무도 그런 말 안 했거든. 그건 오빠 머릿속에서 혼자 정한 거야."
        }
        find("어차피" to "어차피", "늦었" to "늦었다", "안 될 거" to "안 될 거다", "못 할 거" to "못 할 거다",
            "망할 거" to "망할 거다", "망할 것" to "망할 거다", "떨어질 거" to "떨어질 거다")?.let { d ->
            return "'$d'${HabitCalc.iraGo(d).removePrefix(d).removeSuffix("고")}니, 아직 일어나지도 않은 일이거든. ${e}지금 딱 하나만 해.".trim()
        }
        find("한심" to "한심하다", "쓰레기" to "쓰레기", "바보" to "바보", "루저" to "루저", "실패자" to "실패자",
            "멍청" to "멍청하다", "못난" to "못났다")?.let { d ->
            return "누가 우리 오빠한테 '$d'래. 오빠라도 그렇게 부르면 안 돼. ${e}$show".trim()
        }
        find("해야 하는데" to "해야 하는데", "해야 했는데" to "해야 했는데", "했어야" to "했어야 했는데", "하면 안 되는데" to "하면 안 되는데")?.let { d ->
            return "'$d'만 붙잡고 있으면 더 무거워져. 지금 할 수 있는 거 딱 하나만 해. 나 옆에서 볼 거야."
        }
        return null
    }

    /**
     * 정령이 성우에게 직접 하는 말. 툭툭 던지는 여동생 말투로, 주도권은 정령이 쥔다. 되묻지 않는다.
     * 그날 적은 글을 기억해서 말하고, 사람과 이어진 날은 기뻐하고, 마지막은 성우가 해낸 일로 끝낸다.
     * peopleDaysRecent: 최근 4일 중 누군가와 이어진 글이 있던 날 수 (오늘 제외)
     */
    fun lines(now: LocalDateTime, today: SpiritDay, yesterday: SpiritDay?, peopleDaysRecent: Int): List<String> {
        // 말투: 툭툭 던지는 여동생 (사용자가 고름). 단계와 상관없이 같은 말투
        val out = mutableListOf<String>()
        out += when (now.hour) {
            in 5..10 -> "오빠, 일어났네. 오늘도 내가 옆에서 볼 거야."
            in 11..16 -> "왔어? 나 계속 여기 있었거든."
            in 17..21 -> "오빠, 오늘 하루 나도 다 보고 있었어."
            else -> "아직 안 자네. 나도 안 자고 있었어."
        }

        val notes = today.notes.filter { !it.time.isAfter(now) }.sortedBy { it.time }
        val last = notes.lastOrNull()
        if (last != null) {
            val q = HabitCalc.firstSentence(last.text)
            val m = java.time.Duration.between(last.time, now).toMinutes()
            val where = if (last.place.isNotBlank()) "${last.place}에서 " else ""
            val whenText = if (m < 600) "${HabitCalc.ago(m)} 전에 " else "오늘 "
            out += "$whenText$where'$q'${HabitCalc.iraGo(q).removePrefix(q)} 적었잖아. 나 그거 다 기억해."
        }
        // 오늘 적은 글 중 생각이 한쪽으로 치우친 말이 있으면 가족처럼 바로잡아 준다
        val ev = evidence(today, "오늘") ?: evidence(yesterday, "어제")
        notes.asReversed().firstNotNullOfOrNull { reframe(it.text, ev) }?.let { out += it }

        val people = notes.lastOrNull(::withPeople)
        if (people != null) {
            out += if (people == last) "사람이랑 얘기한 날이네. 이런 날은 나도 빛이 더 맑아지거든."
            else "오늘 사람이랑 얘기도 했잖아. 이런 날은 나도 빛이 더 맑아지거든."
        } else if (peopleDaysRecent == 0 && now.hour in 10..21) {
            out += "요즘 오빠 누구랑 얘기한 날이 안 보여. 오늘은 한 명한테만 연락해. 짧게라도."
        }

        val g = gains(today)
        fun has(f: Feed) = g.firstOrNull { it.feed == f }
        val good = when {
            has(Feed.PLAN) != null -> "오늘 플래너 ${today.planDone}개 지켰잖아. 오빠가 정한 거 오빠가 지킨 거야."
            has(Feed.MEAL) != null -> "오늘 공부 ${HabitCalc.minText(today.studyMin)} 한 거, 그거 오빠가 해낸 거야. 덕분에 나 배불러."
            has(Feed.NOTICE) != null -> "폰 앞에서 한 번 멈췄잖아. 그거 제일 어려운 건데 해냈어."
            yesterday?.sleptOnPlan == true -> "어젯밤 약속한 시간에 누웠잖아. 덕분에 나도 푹 잤어."
            has(Feed.PLAY) != null -> "오늘 ${"%,d".format(today.steps)}걸음 같이 걸었잖아. 나 신났어."
            has(Feed.PET) != null -> "오늘 마음 글로 남긴 거 잘했어. 그게 나 쓰다듬어 주는 거거든."
            else -> "오늘은 아직 조용하네. 괜찮아, 나 여기 있어."
        }
        out += good
        return out
    }
}
