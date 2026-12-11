package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class StageTest {
    private val mon = LocalDate.of(2026, 12, 14)

    @Test
    fun autoPlanFillsFreeTimeWithRanges() {
        val subjects = listOf(
            Subject(1, "통계", mon.plusDays(9), "장", 8, 2, 1),
            Subject(2, "집단심리학", mon.plusDays(4), "쪽", 120, 40, 15),
        )
        val slots = listOf(WeekSlot(1, 1, LocalTime.of(19, 0), LocalTime.of(22, 0)))
        val events = listOf(CalEvent("수업", mon.atTime(20, 0), mon.atTime(20, 30)))
        val r = AutoPlan.make(mon, subjects, slots, events, mon.atTime(8, 0), 100)
        assertEquals(false, r.usedDefault)
        assertEquals(listOf(LocalTime.of(19, 0), LocalTime.of(20, 30), LocalTime.of(21, 30)), r.blocks.map { it.start })
        assertEquals(listOf("41~55쪽 읽기", "56~70쪽 읽기", "71~79쪽 읽기"), r.blocks.map { it.task })
        assertTrue(r.blocks.all { it.auto && it.subjectId == 2L })
        assertEquals("오늘 할 일 3개 짜 놨어. 수업 시간은 뺐어. 첫 칸은 오후 7:00 집단심리학 41~55쪽 읽기. 바꿀 거 있으면 바꿔.",
            AutoPlan.madeLine(r, events).text)
    }

    @Test
    fun autoPlanUsesEveningWhenNoSlots() {
        val r = AutoPlan.make(mon, listOf(Subject(1, "통계", null, "장", 8, 2, 1)), emptyList(), emptyList(), mon.atTime(19, 4), 1)
        assertTrue(r.usedDefault)
        assertEquals(listOf(LocalTime.of(19, 10), LocalTime.of(20, 10)), r.blocks.map { it.start })
        assertEquals("3장 끝내기", r.blocks[0].task)
        assertEquals("문제 10개 풀기", AutoPlan.range(Subject(9, "영어", unit = "문제"), 0, 10))
        assertEquals("3~4강 듣기", AutoPlan.range(Subject(9, "영어", unit = "강"), 2, 2))
    }

    @Test
    fun stageBeatsComeOneAtATime() {
        val now = mon.atTime(19, 0)
        val base = StageInput(now, mon, listOf(Say("a", "첫마디"), Say("b", "둘째 말")), meal = MealKind.DINNER, hasSubjects = false)
        val b = StageCalc.beats(base)
        assertEquals(listOf(BeatKind.LINE, BeatKind.MEAL, BeatKind.FOCUS_START, BeatKind.LINE, BeatKind.PLAN_NONE, BeatKind.END), b.map { it.kind })
        assertEquals(listOf("사진 찍기", "이따가"), b[1].acts)
        assertEquals(listOf("처음부터"), b.last().acts)

        val block = PlanBlock(1, mon, LocalTime.of(18, 30), LocalTime.of(20, 0), "통계", "3장 끝내기")
        val withPlan = StageCalc.beats(base.copy(meal = null, planNow = block, plansToday = 1))
        assertEquals("지금 통계 3장 끝내기 할 시간이야. 폰 엎어 놓고 시작하자.", withPlan.first { it.kind == BeatKind.PLAN_NOW }.say.text)

        val exp = Experiment(5, mon.minusDays(1), "perfect", "계획 하나를 80%만 하고 끝내기", "큰일 날 것 같다")
        val asked = StageCalc.beats(base.copy(meal = null, experiments = listOf(exp)))
        assertEquals("어제 '계획 하나를 80%만 하고 끝내기' 해 보기로 했잖아. 해 봤어?", asked.first { it.kind == BeatKind.EXP_ASK }.say.text)

        // 밥 사진을 다시 물을 때는 '이따가'가 없다
        assertEquals(listOf("사진 찍기", "먹고 올게"), StageCalc.beats(base.copy(mealAgain = true))[1].acts)
        // 어제 약속한 칸을 안 했으면 오늘 시간을 정해 준다
        val y = PlanBlock(2, mon.minusDays(1), LocalTime.of(21, 0), LocalTime.of(22, 0), "통계", "3장 끝내기")
        val first = PlanBlock(3, mon, LocalTime.of(20, 30), LocalTime.of(21, 30), "통계", "3장 끝내기")
        val missed = StageCalc.beats(base.copy(meal = null, missed = y, firstToday = first))
        assertEquals("어제 오후 9:00에 통계 3장 끝내기 한다고 했지? 안 했어. 오늘은 오후 8:30부터 하자. 내가 볼게.",
            missed.first { it.say.key == "stage.missed.firm" }.say.text)
    }
}
