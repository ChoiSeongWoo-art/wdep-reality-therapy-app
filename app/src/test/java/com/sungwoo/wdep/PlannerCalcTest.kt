package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class PlannerCalcTest {
    private val d = LocalDate.of(2026, 12, 10)
    private fun t(h: Int, m: Int = 0) = d.atTime(h, m)
    private val stats = PlanBlock(1, d, LocalTime.of(18, 30), LocalTime.of(20, 0), "통계 과제")

    @Test
    fun blockCrossingMidnight() {
        val b = PlanBlock(2, d, LocalTime.of(23, 30), LocalTime.of(0, 30), "영어 단어")
        assertEquals(60, b.minutes)
        assertEquals(d.plusDays(1).atTime(0, 30), b.to)
        assertEquals(b, PlanBlock.from(b.toJson()))
    }

    @Test
    fun resultStates() {
        val study = listOf(Seg(t(18, 20), t(19, 40)))   // 계획 90분 중 70분
        assertEquals(PlanResult.State.UPCOMING, PlannerCalc.result(stats, study, t(18, 0)).state)
        assertEquals(PlanResult.State.NOW, PlannerCalc.result(stats, study, t(19, 0)).state)
        val done = PlannerCalc.result(stats, study, t(21, 0))
        assertEquals(70, done.studied)
        assertEquals(PlanResult.State.DONE, done.state)
        assertEquals(PlanResult.State.PARTLY, PlannerCalc.result(stats, listOf(Seg(t(18, 30), t(18, 50))), t(21, 0)).state)
        assertEquals(PlanResult.State.MISSED, PlannerCalc.result(stats, emptyList(), t(21, 0)).state)
    }

    @Test
    fun currentBlock() {
        assertEquals(stats, PlannerCalc.current(listOf(stats), t(18, 30)))
        assertNull(PlannerCalc.current(listOf(stats), t(20, 0)))
    }

    @Test
    fun nudgeNamesSubjectAndTime() {
        val lines = PlannerCalc.nudge(t(18, 52), stats, "인스타그램", 14, 0, 1).map { it.text }
        assertEquals(listOf(
            "지금 통계 과제 시간이잖아. 인스타그램 14분째야.",
            "오늘 1개 지켰잖아. 이것도 지키자.",
            "폰 엎어 놓고 책 펴. 시작은 내가 눌러 줄게.",
        ), lines)
        val started = PlannerCalc.nudge(t(19, 10), stats, "유튜브", 12, 25, 0)
        assertEquals("벌써 25분 해 놨는데 여기서 끊기면 아깝지.", started[1].text)
        val none = PlannerCalc.nudge(t(19, 10), stats, "유튜브", 12, 0, 0)
        assertEquals("아직 시작 전이네. 지금 하면 50분 남아.", none[1].text)
        // 같은 칸에서 또 그러면 한 줄로 단호하게
        assertEquals(listOf("변명은 나중에 들을게. 지금 책 펴. 10분만 하고 얘기해."),
            PlannerCalc.nudge(t(19, 10), stats, "유튜브", 12, 0, 0, again = 1).map { it.text })
        assertEquals(listOf("오빠, 폰 이리 줘. 30분 뒤에 돌려줄게. 그동안 통계 과제 해."),
            PlannerCalc.nudge(t(19, 10), stats, "유튜브", 35, 0, 0, again = 1).map { it.text })
        assertEquals("통계 3장 끝내", PlannerCalc.order("통계 3장 끝내기", "통계"))
        assertEquals("집단심리학 41~55쪽 읽어", PlannerCalc.order("집단심리학 41~55쪽 읽기", "집단심리학"))
    }

    @Test
    fun keptPlansFeedTheSpirit() {
        val g = SpiritCalc.gains(SpiritDay(d, 0, false, 0, emptyList(), 0, 0, planDone = 4))
        assertEquals(9, g.single { it.feed == Feed.PLAN }.points)
    }

    @Test fun studyWordNamesTheActivity() {
        assertEquals("통계 공부", PlannerCalc.studyWord("통계"))
        assertEquals("통계 과제", PlannerCalc.studyWord("통계 과제"))
        assertEquals("영어 단어", PlannerCalc.studyWord("영어 단어"))
    }
}
