package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class GoalCheckTest {
    private val hint = GoalCheck.Hint(listOf("통계"), mapOf("통계" to "3장 끝내기"), "9시")

    /** 정령이 내민 문장을 그대로 받으며 끝까지 가 본다 */
    private fun walk(start: String, kind: GoalCheck.Kind = GoalCheck.Kind.FREE): List<GoalCheck.Step> {
        val steps = mutableListOf<GoalCheck.Step>()
        var g = start
        repeat(8) {
            val s = GoalCheck.coach(g, kind, hint) ?: return steps
            steps += s; g = s.fix
        }
        error("끝나지 않음: $steps")
    }

    @Test fun vagueGoalGetsLedToAGoodOne() {
        val steps = walk("열심히 공부하기")
        assertEquals(listOf(GoalCheck.Miss.MEASURABLE, GoalCheck.Miss.IMMEDIATE), steps.map { it.miss })
        assertEquals("통계 3장 끝내기", steps[0].fix)
        assertEquals("'열심히'만 있으면 했는지 안 했는지 모르잖아. 얼마나 할지 넣자. '통계 3장 끝내기'로 하자.", steps[0].say.text)
        assertEquals("오늘 9시에 통계 3장 끝내기", steps.last().fix)
        assertNull(GoalCheck.coach("자기 전에 통계 문제 5개 풀기"))
    }

    @Test fun othersSomedayTooBigTooMany() {
        val o = GoalCheck.coach("교수님이 인정해 주면 자신감 갖기")!!
        assertEquals(GoalCheck.Miss.CONTROLLED, o.miss)
        assertEquals("자기 전에 오늘 내가 한 거 세 개 적기", o.fix)
        assertTrue(o.say.text.startsWith("교수님은 네가 어쩔 수 없잖아."))
        val s = GoalCheck.coach("방학 때 운동 시작하기")!!
        assertEquals(GoalCheck.Miss.IMMEDIATE, s.miss)
        assertEquals("오늘 운동 시작하기", s.fix)
        assertEquals(GoalCheck.Miss.ATTAINABLE, GoalCheck.coach("하루 종일 공부하기")!!.miss)
        assertEquals("2시간 공부하기", GoalCheck.coach("하루 종일 공부하기")!!.fix)
        assertEquals("아침 운동", GoalCheck.coach("아침 운동, 단어 30개, 통계 복습, 일기 쓰기")!!.fix)
        // 어떤 목표든 정령 말대로 받으면 몇 번 안에 끝난다
        listOf("방학 때 운동 시작하기", "하루 종일 공부하기", "아침 운동, 단어 30개, 통계 복습, 일기 쓰기", "교수님이 인정해 주면 자신감 갖기", "좀 잘 살기")
            .forEach { walk(it) }
    }

    @Test fun planBlocksHabitsAndDecisions() {
        assertEquals("통계 3장 끝내기", GoalCheck.plan("공부", 60, hint)!!.fix)
        assertEquals(90, GoalCheck.plan("통계", 240)!!.fixMinutes)
        assertNull(GoalCheck.plan("통계 3단원", 90))
        val h = walk("증거 적기", GoalCheck.Kind.HABIT)
        assertEquals("그 생각 나오면 그 자리에서 증거 적기 1번", h.last().fix)
        assertNull(GoalCheck.coach("'인생 끝' 소리 나오면 그 자리에서 증거 하나 적기", GoalCheck.Kind.HABIT))
        assertNull(GoalCheck.decision("내 인생은 시험 하나로 무너지지 않는다"))
        assertEquals("내 인생은 엄마가 인정 안 해도 내가 정한다", GoalCheck.decision("내 인생은 엄마가 인정해 주면 괜찮아진다")!!.fix)
    }

    @Test fun homeworkWeek() {
        val d0 = LocalDate.of(2026, 12, 1)
        fun th(day: Int) = Thought(LocalDateTime.of(2026, 12, day, 22, 0), "", "망하면 끝", Distortion.CATASTROPHE, emptySet())
        assertEquals(Distortion.CATASTROPHE to 3, HomeworkCalc.pick(listOf(th(1), th(2), th(3))))
        assertNull(HomeworkCalc.pick(listOf(th(1), th(1))))   // 하루에만 나온 건 아직
        val h = Homework(1, d0, Distortion.CATASTROPHE.habit, "그 자리에서 증거 하나 적기")
        assertEquals("3일째야. '그 자리에서 증거 하나 적기' 오늘 했어?", HomeworkCalc.ask(h, d0.plusDays(2)).text)
        val done = h.copy(done = (0..5L).map { d0.plusDays(it) }.toSet())
        assertEquals(true, done.over(d0.plusDays(7)))
        assertEquals("homework.end.good", HomeworkCalc.result(done).key)
        assertEquals(done, Homework.from(done.toJson().toString()))
    }
}
