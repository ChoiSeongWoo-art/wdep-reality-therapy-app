package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CbtTest {
    private val day = LocalDate.of(2026, 12, 11)

    @Test fun findsCatastrophizing() {
        val (d, _) = Cbt.find("임용 망치면 인생 망함")!!
        assertEquals(Distortion.CATASTROPHE, d)
        val c = Cbt.challenge("임용 망치면 인생 망함", null)!!
        assertEquals("reframe.catastrophe.exam", c.key)
        assertTrue(c.text.startsWith("'임용 망치면 인생 망함'이래."))
        assertTrue(c.text.endsWith("그 말은 지우자."))
        assertEquals(Distortion.ALL_OR_NOTHING, Cbt.find("완벽하게 해야 한다")!!.first)
        assertNull(Cbt.find("오늘 학식 맛있었다"))
        // 원래 여섯 가지는 그대로
        assertEquals("reframe.all", Cbt.challenge("나는 맨날 이 모양이야", null)!!.key)
    }

    @Test fun repeatedThoughtsBecomePatternBeliefAndScript() {
        val days = listOf(
            SpiritDay(day, notes = listOf(Note(1, day.atTime(23, 40), "임용 망치면 인생 망함", "집"))),
            SpiritDay(day.minusDays(2), notes = listOf(Note(2, day.minusDays(2).atTime(23, 10), "시험 하나 망하면 끝장이다", "집"))),
            SpiritDay(day.minusDays(4), notes = listOf(Note(3, day.minusDays(4).atTime(22, 50), "성적 떨어지면 다 끝났다", "집"))),
        )
        val r = Cbt.read(days, listOf("칭찬은 1등 했을 때만 들었다."), emptyList(), Script())
        assertEquals(3, r.thoughts.size)
        assertEquals(Theme.ACHIEVE, r.theme)
        assertEquals(2, r.step)
        assertEquals("칭찬은 1등 했을 때만 들었다", r.lifeQuote)
        val p = Cbt.patternLine(r.thoughts)!!
        assertTrue(p.text.startsWith("너 밤만 되면 또 이 소리 하더라? 2주 동안 3번이거든?"))
        assertTrue(p.text.contains("파국화인 거 알지?"))
        assertTrue(Cbt.scriptLine(Theme.ACHIEVE, r.lifeQuote).text.contains("'잘해야 인정받는다'"))
        // 새 결정을 쓰면 옛 각본이 다시 나올 때 그걸 들이민다
        val s = Script(agreed = true, decision = "내 인생은 시험 하나로 정해지지 않는다", decidedAt = "2026-12-11T10:00")
        val r2 = Cbt.read(days, emptyList(), emptyList(), s)
        val extra = Cbt.extraLine(r2, s, r2.thoughts.take(1), emptyList(), null, null, day)!!
        assertEquals("script.back", extra.key)
    }

    @Test fun experimentsAreProposedAndRemembered() {
        val t = Cbt.thoughts(listOf(Note(1, day.atTime(22, 0), "임용 망치면 인생 망함")))
        val r = Cbt.read(listOf(SpiritDay(day, notes = listOf(Note(1, day.atTime(22, 0), "임용 망치면 인생 망함")))), emptyList(), emptyList(), Script())
        val plan = Cbt.proposal(r, t.first())!!
        assertEquals("perfect", plan.group)
        val e = Experiment(1, day.minusDays(1), plan.group, plan.task, plan.predict)
        assertEquals(e, Cbt.pending(listOf(e), day))
        val done = e.copy(done = true, better = true)
        assertNull(Cbt.pending(listOf(done), day))
        assertEquals("봐라. '큰일 날 것 같다'며. 근데 아니었잖아. 이거 내가 기억해 둔다.", Cbt.resultLine(done).text)
        assertNotNull(Cbt.proofLine(listOf(done), "perfect"))
        assertEquals(done, Experiment.listFrom(Experiment.listToJson(listOf(done))).first())
        assertEquals(1, SpiritCalc.gains(SpiritDay(day, tried = 1)).count { it.feed == Feed.TRY })
    }

    @Test fun feelingsAndNights() {
        assertEquals(Feeling.ANXIOUS to true, Cbt.feeling("너무 불안해서 잠이 안 온다"))
        assertTrue(Cbt.feelingLine(Feeling.ANXIOUS, true, true).text.endsWith("오늘은 일찍 내려놓자."))
        val life = Cbt.lifeLine(listOf(true, true, true, false, false), listOf(true, true, true, false, false))
        assertNotNull(life)
        assertNull(Cbt.lifeLine(listOf(true, true, true), listOf(false, false, true)))
    }
}
