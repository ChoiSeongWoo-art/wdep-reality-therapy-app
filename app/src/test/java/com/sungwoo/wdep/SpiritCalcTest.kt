package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class SpiritCalcTest {
    private val day = LocalDate.of(2026, 12, 11)
    private fun at(h: Int, m: Int = 0) = day.atTime(h, m)

    @Test fun onlyGoodThingsGivePoints() {
        val g = SpiritCalc.gains(SpiritDay(day, studyMin = 70, sleptOnPlan = true, steps = 6200,
            notes = listOf(Note(1, at(13), "친구랑 학식 먹었다")), noticed = 2, changed = 1))
        assertEquals(listOf(Feed.MEAL, Feed.SLEEP, Feed.PLAY, Feed.PET, Feed.NOTICE, Feed.PEOPLE), g.map { it.feed })
        assertEquals(7 + 5 + 6 + 2 + 6 + 4, g.sumOf { it.points })
        // 아무것도 안 한 날도 깎이지 않는다
        assertTrue(SpiritCalc.gains(SpiritDay(day)).isEmpty())
    }

    @Test fun stages() {
        assertEquals(0, SpiritCalc.stageIndex(0))
        assertEquals(1, SpiritCalc.stageIndex(60))
        assertEquals(4, SpiritCalc.stageIndex(5000))
        assertEquals(0.5f, SpiritCalc.progress(30), 0.001f)
        assertEquals(1f, SpiritCalc.progress(5000), 0.001f)
        assertNull(SpiritCalc.toNext(5000))
        assertEquals(10, SpiritCalc.toNext(50))
    }

    @Test fun reframesDistortionWithEvidence() {
        val ev = SpiritCalc.evidence(SpiritDay(day, studyMin = 40, steps = 5000), "어제")
        assertEquals("어제 공부도 40분 하고 5,000걸음 걷기도 했거든?", ev)
        val all = SpiritCalc.reframe("나는 맨날 이 모양이야", ev)!!
        assertEquals("또 '나는 맨날 이 모양이야'래. 어제 공부도 40분 하고 5,000걸음 걷기도 했거든? 기억 안 나면 내가 기록 보여 줄까?", all.text)
        assertEquals("reframe.all.ev", all.key)
        assertTrue(SpiritCalc.reframe("다들 나를 답답하게 볼 것 같았다", null)!!.text.contains("아무도 안 했거든"))
        assertEquals("'어차피 늦었다'래. 해 보지도 않고 결과부터 정했냐? 그냥 지금 하나만 해 봐라.", SpiritCalc.reframe("어차피 늦었다", null)!!.text)
        assertNull(SpiritCalc.reframe("오늘 학식 맛있었다", ev))
        assertEquals("오늘도 맨날 이 모양이라서 짜증 난다", SpiritCalc.clause("발표 준비를 하나도 못 했고 오늘도 맨날 이 모양이라서 짜증 난다", "맨날"))
    }

    @Test fun linesRememberTheDayAndEndOnSomethingDone() {
        val today = SpiritDay(day, studyMin = 70, steps = 6200, notes = listOf(
            Note(1, at(12, 10), "친구랑 학식 먹었다", "학생식당"),
            Note(2, at(16, 40), "다들 나를 답답하게 볼 것 같았다.", "월영동"),
        ))
        val lines = SpiritCalc.lines(at(19, 0), today, null, 2).map { it.text }
        assertEquals("왔네. 오늘 하루 어땠는지 내가 말해 줄게.", lines[0])
        assertEquals("2시간 20분 전에 월영동에서 '다들 나를 답답하게 볼 것 같았다'라고 적었더라? 내가 그거 못 본 줄 알았지?", lines[1])
        assertTrue(lines[2].contains("아무도 안 했거든"))
        assertEquals("오늘 사람이랑 얘기도 했더라? 그런 날은 확실히 덜 처지잖아. 내일도 한 명은 만나라.", lines[3])
        assertEquals("오늘 공부 1시간 10분 한 건 인정. 내일도 그 정도는 하자.", lines.last())
    }

    @Test fun nudgesTowardPeopleWhenQuiet() {
        val lines = SpiritCalc.lines(LocalDateTime.of(2026, 12, 11, 15, 0), SpiritDay(day), null, 0).map { it.text }
        assertTrue(lines.any { it.contains("한 명한테 연락이라도") })
        assertEquals("오늘은 아직 한 게 별로 없네? 지금부터 하나만 해라. 그래야 내가 할 말이 생기지.", lines.last())
    }
}
