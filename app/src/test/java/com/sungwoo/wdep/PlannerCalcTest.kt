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
        val lines = PlannerCalc.nudge(t(18, 52), stats, "인스타그램", 14, 0, 1)
        assertEquals(listOf(
            "오빠. 지금 통계 과제 시간이야.",
            "오후 6:30부터 오후 8:00까지 통계 과제를 한다고 오빠가 직접 적어 놨거든. 근데 인스타그램 14분째야.",
            "오늘 계획 1개 지켰잖아. 이것도 지킬 수 있어.",
            "폰 내려놓고 지금 바로 통계 과제를 펴. 공부 시작은 내가 눌러 줄게.",
        ), lines)
        val started = PlannerCalc.nudge(t(19, 10), stats, "유튜브", 12, 25, 0)
        assertEquals("이번 시간에 벌써 25분 했잖아. 그거 여기서 버리지 마.", started[2])
        val none = PlannerCalc.nudge(t(19, 10), stats, "유튜브", 12, 0, 0)
        assertEquals("아직 이번 시간 시작도 안 했어. 지금 시작하면 그래도 50분 남았어.", none[2])
    }

    @Test
    fun keptPlansFeedTheSpirit() {
        val g = SpiritCalc.gains(SpiritDay(d, 0, false, 0, emptyList(), 0, 0, planDone = 4))
        assertEquals(9, g.single { it.feed == Feed.PLAN }.points)
    }
}
