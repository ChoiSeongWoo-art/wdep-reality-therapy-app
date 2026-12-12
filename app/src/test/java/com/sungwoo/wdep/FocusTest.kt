package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class FocusTest {
    private val today = LocalDate.of(2026, 12, 11)
    private fun slot(h: Int) = (h - UsageCalc.SHEET_START_HOUR + 24) % 24

    /** 14일 중 9일은 밤 11시에 유튜브를 오래 본 기록 */
    private fun days(): List<DaySummary> = (1..14).map { i ->
        val hours = MutableList(24) { 0 }; val top = MutableList(24) { "" }; val topMin = MutableList(24) { 0 }
        top[slot(9)] = "카카오톡"; hours[slot(9)] = 25; topMin[slot(9)] = 25
        if (i <= 9) { top[slot(23)] = "YouTube"; hours[slot(23)] = 55; topMin[slot(23)] = 50 }
        DaySummary(today.minusDays(i.toLong()).toString(), hours.sum(), hours, top, topMin, List(24) { 0 }, "", emptyList(), 0, 0, emptyList())
    }

    @Test
    fun findsWhenTheHabitStarts() {
        val t = FocusCalc.find("자기 전에 쇼츠 보는 거", days(), { _, _ -> "집에 와서 " })
        assertNotNull(t)
        assertEquals(slot(23), t!!.slot)
        assertEquals("YouTube", t.app)
        assertEquals(9, t.hits)
        assertEquals(14, t.outOf)
        assertEquals(50, t.avgMin)
        assertEquals("집에 와서 ", t.where)
        assertEquals("밤 11시", FocusCalc.hourWord(t.slot))
        val f = Focus(1, today, "자기 전에 쇼츠 보는 거").with(t)
        assertEquals("찾았어. 14일 중에 9일, 집에 와서 밤 11시쯤 YouTube 켰어. 한 번 켜면 평균 50분이야.", FocusCalc.foundLine(f).text)
        // 너무 적게 나온 건 못 찾았다고 한다
        assertNull(FocusCalc.find("인스타 보는 거", days()))
    }

    @Test
    fun nearBedtimeMeansBeforeSleep() {
        val t = FocusCalc.find("쇼츠", days(), bedSlot = slot(0))!!
        assertEquals("자기 전에 ", t.where)
    }

    @Test
    fun challengesTheAutomaticThought() {
        val f = Focus(1, today, "자기 전에 쇼츠", slot = slot(23), app = "YouTube", hits = 9, outOf = 14, avgMin = 50)
        assertEquals(Permit.SOON, FocusCalc.permit("잠깐만 보고 자야지"))
        assertEquals("'잠깐만'이 잠깐이었던 적 있어? 그 시간에 켜면 평균 50분이었어.", FocusCalc.challenge("잠깐만 보고 자야지", f).text)
        assertEquals("잠깐이 아니라 보통 50분이다", FocusCalc.suggest("잠깐만 보고 자야지", f))
        assertEquals(Permit.AVOID, FocusCalc.permit("내일 발표 생각 안 하려고"))
        // 바꾼 생각에 또 '잠깐만'이 들어가면 한 번 더
        assertNotNull(FocusCalc.reworkCheck("딱 하나만 보고 끈다"))
        assertNull(FocusCalc.reworkCheck("잠깐이 아니라 보통 50분이다"))
    }

    @Test
    fun ifThenPlanGoesThroughSami2c3() {
        // 너: "폰 덜 보기" → 덜이 얼마야?
        val less = GoalCheck.ifThen("폰 덜 보기", "12시")!!
        assertEquals(GoalCheck.Miss.MEASURABLE, less.miss)
        assertTrue(less.say.text.startsWith("'덜'이 얼마야? 몇 분인지 정해."))
        // 너: "자기 전에 폰 안 보기" → 매일 밤 다 하긴 크다
        val big = GoalCheck.ifThen("자기 전에 폰 안 보기", "12시")!!
        assertEquals("매일 밤 다 하긴 크다. 오늘 밤 하나만 해 보자. '오늘 12시에 폰 충전기에 꽂아 두기'.", big.say.text)
        // 너: "오늘 12시에 폰 충전기에 꽂아 두기" → 통과
        assertNull(GoalCheck.ifThen("오늘 12시에 폰 충전기에 꽂아 두기", "12시"))
        assertNull(GoalCheck.ifThen(big.fix, "12시"))
        // 언제가 빠지면 그 순간을 붙인다
        assertEquals(GoalCheck.Miss.IMMEDIATE, GoalCheck.ifThen("폰 충전기에 꽂아 두기", "11시")!!.miss)
        // 남한테 달린 건 내가 할 수 있는 걸로
        assertEquals(GoalCheck.Miss.CONTROLLED, GoalCheck.ifThen("엄마가 폰 가져가 주면 자기", "12시")!!.miss)
    }

    @Test
    fun stepsMoveInOrder() {
        val f0 = Focus(1, today, "자기 전에 쇼츠", rethink = true)
        assertEquals(BeatKind.FOCUS_START, StageCalc.focusBeats(null, null, null, today).single().kind)
        // 1. 앞뒤 찾기: 다섯 개를 하나씩 묻는다
        val d0 = StageCalc.focusBeats(f0, null, null, today).single()
        assertEquals(BeatKind.DIAG, d0.kind)
        assertEquals(Denis.Q.TIME, d0.q)
        var f = f0
        Denis.Q.values().forEach { q ->
            assertEquals(q, Denis.nextQ(f))
            f = f.withDiag(q, when (q) { Denis.Q.TIME -> "밤 11시"; Denis.Q.PLACE -> "침대"; Denis.Q.MOOD -> "심심해"; Denis.Q.DOING -> "과제 끝내기"; Denis.Q.GAIN -> "머리가 쉬어" })
        }
        assertTrue(f.diagDone)
        // 2. 그때 드는 생각 다시 보기
        assertEquals(listOf(BeatKind.FOCUS_THOUGHT), StageCalc.focusBeats(f, null, null, today).map { it.kind })
        val f1 = f.copy(thought = "잠깐만 보고 자야지")
        assertEquals(listOf(BeatKind.LINE, BeatKind.FOCUS_REWORK), StageCalc.focusBeats(f1, null, null, today).map { it.kind })
        val f2 = f1.copy(rework = "잠깐이 아니라 보통 50분이다", rethink = false)
        // 3. 만약-그러면 카드
        val card = StageCalc.focusBeats(f2, null, null, today).single()
        assertEquals(BeatKind.CARD, card.kind)
        assertEquals("만약 과제 끝내고 나면, 그때 폰을 충전기에 꽂고 거실에 둔다", card.say.vars["fix"])
        val f3 = f2.copy(cards = listOf("12시에 폰 충전기에 꽂아 두기"), plan = "12시에 폰 충전기에 꽂아 두기", planFrom = today.minusDays(1))
        val check = StageCalc.focusBeats(f3, null, null, today).single()
        assertEquals(BeatKind.FOCUS_CHECK, check.kind)
        assertEquals("어제 '12시에 폰 충전기에 꽂아 두기' 지켰어?", check.say.text)
        // 4. 2분 버전
        val f4 = f3.copy(kept = setOf(today.minusDays(1)))
        val mini = StageCalc.focusBeats(f4, null, null, today).single()
        assertEquals(BeatKind.MINI, mini.kind)
        assertEquals(Denis.MINIS + listOf("내가 쓸게", "나중에"), mini.acts)
        val f5 = f4.copy(mini = "책 2분 읽기", miniAsked = true)
        assertEquals("denis.today", StageCalc.focusBeats(f5, null, null, today).single().say.key)
        // 못 지킨 날 '그 생각이 또 나왔어'면 생각으로 돌아간다
        assertEquals(3, f5.copy(rethink = true, thought = "", rework = "").step)
    }

    @Test
    fun warnsThirtyMinutesBefore() {
        val f = Focus(1, today, "자기 전에 쇼츠", slot = slot(23), app = "YouTube", hits = 9, outOf = 14, avgMin = 50, where = "집에 와서 ",
            thought = "잠깐만 보고 자야지", rework = "잠깐이 아니라 보통 50분이다", cards = listOf("11시에 폰 충전기에 꽂아 두기"))
        assertEquals(listOf("30분 뒤가 네가 제일 자주 무너지는 시간이야.", "폰 충전기 거실에 둬.", "그 소리 나오면, 잠깐이 아니라 보통 50분이다."),
            FocusCalc.warn(f).map { it.text })
        assertEquals(today.atTime(22, 30), FocusCalc.nextWarn(f, today.atTime(20, 0)))
        assertEquals(today.plusDays(1).atTime(22, 30), FocusCalc.nextWarn(f, today.atTime(23, 0)))
        assertNull(FocusCalc.nextWarn(f.copy(slot = -1), LocalDateTime.now()))
    }

    @Test
    fun savesAndLoads() {
        val f = Focus(7, today, "쇼츠", slot = 17, app = "YouTube", thought = "잠깐만", plan = "x", planFrom = today, kept = setOf(today))
        assertEquals(f, Focus.from(f.toJson().toString()))
        val g = f.withDiag(Denis.Q.PLACE, "침대").copy(cards = listOf("a", "b"), mini = "책 2분 읽기", miniAsked = true, rethink = true)
        assertEquals(g, Focus.from(g.toJson().toString()))
        // 6.0 기록: 카드 없이 계획만 있으면 첫 카드로 옮긴다
        val old = org.json.JSONObject(f.toJson().toString()).apply { remove("cards") }
        assertEquals(listOf("x"), Focus.from(old.toString())!!.cards)
    }
}
