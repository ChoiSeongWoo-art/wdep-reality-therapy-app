package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class GoalCheckTest {
    @Test fun vagueGoalsGetPushedBack() {
        val p = GoalCheck.text("열심히 하기")!!
        assertEquals(GoalCheck.Miss.MEASURABLE, p.miss)
        assertEquals("'열심히'가 뭔데. 언제, 몇 번 할 건지 써라.", p.say.text)
        assertNull(GoalCheck.text("'인생 끝' 소리 나오면 그 자리에서 증거 하나 적기"))
        assertNull(GoalCheck.text("자기 전에 통계 문제 5개 풀기"))
    }

    @Test fun othersSomedayTooBigTooMany() {
        assertEquals(GoalCheck.Miss.CONTROLLED, GoalCheck.text("교수님이 인정해 주면 자신감 갖기")!!.miss)
        assertEquals("교수님은 네 맘대로 안 되거든? 네가 할 수 있는 걸로 써라.", GoalCheck.text("교수님이 인정해 주면 자신감 갖기")!!.say.text)
        assertEquals(GoalCheck.Miss.IMMEDIATE, GoalCheck.text("방학 때 운동 시작하기")!!.miss)
        assertEquals(GoalCheck.Miss.ATTAINABLE, GoalCheck.text("하루 종일 공부하기")!!.miss)
        assertEquals(GoalCheck.Miss.SIMPLE, GoalCheck.text("아침 운동, 단어 30개, 통계 복습, 일기 쓰기")!!.miss)
    }

    @Test fun planBlocksAndDecisions() {
        assertEquals("'공부'가 뭔데. 무슨 과목 몇 쪽인지 써라.", GoalCheck.plan("공부", 60)!!.say.text)
        assertEquals(GoalCheck.Miss.ATTAINABLE, GoalCheck.plan("통계", 240)!!.miss)
        assertNull(GoalCheck.plan("통계 3단원", 90))
        // 새 약속은 남한테 달린 것만 짚는다
        assertNull(GoalCheck.decision("내 인생은 시험 하나로 무너지지 않는다"))
        assertEquals(GoalCheck.Miss.CONTROLLED, GoalCheck.decision("내 인생은 엄마가 인정해 주면 괜찮아진다")!!.miss)
    }

    @Test fun homeworkWeek() {
        val d0 = LocalDate.of(2026, 12, 1)
        fun th(day: Int) = Thought(LocalDateTime.of(2026, 12, day, 22, 0), "", "망하면 끝", Distortion.CATASTROPHE, emptySet())
        assertEquals(Distortion.CATASTROPHE to 3, HomeworkCalc.pick(listOf(th(1), th(2), th(3))))
        assertNull(HomeworkCalc.pick(listOf(th(1), th(1))))   // 하루에만 나온 건 아직
        val h = Homework(1, d0, Distortion.CATASTROPHE.habit, "그 자리에서 증거 하나 적기")
        assertEquals("3일째. '그 자리에서 증거 하나 적기' 오늘 했냐?", HomeworkCalc.ask(h, d0.plusDays(2)).text)
        val done = h.copy(done = (0..5L).map { d0.plusDays(it) }.toSet())
        assertEquals(true, done.over(d0.plusDays(7)))
        assertEquals("homework.end.good", HomeworkCalc.result(done).key)
        assertEquals(done, Homework.from(done.toJson().toString()))
    }
}
