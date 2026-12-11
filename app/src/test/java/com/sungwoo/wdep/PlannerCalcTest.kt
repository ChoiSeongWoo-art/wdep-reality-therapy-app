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
            "야, 통계 과제 한다며.",
            "오후 6:30부터 오후 8:00까지 통계 과제 한다고 적은 거 너잖아. 근데 인스타그램 14분째거든?",
            "오늘 계획 1개 지켜 놓고 이건 안 지킬 거냐?",
            "폰 엎어 놓고 책 펴라. 공부 시작은 내가 눌러 줄게.",
        ), lines)
        val started = PlannerCalc.nudge(t(19, 10), stats, "유튜브", 12, 25, 0)
        assertEquals("이번 시간에 벌써 25분 해 놓고 여기서 놓을 거냐? 아깝잖아.", started[2].text)
        val none = PlannerCalc.nudge(t(19, 10), stats, "유튜브", 12, 0, 0)
        assertEquals("아직 시작도 안 했더라? 지금 하면 그래도 50분 남았거든?", none[2].text)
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
