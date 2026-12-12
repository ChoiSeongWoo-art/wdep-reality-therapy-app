package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class DenisTest {
    private val today = LocalDate.of(2026, 12, 13)   // 일요일

    @Test
    fun readsHours() {
        assertEquals(23, Denis.hourIn("밤 11시"))
        assertEquals(1, Denis.hourIn("새벽 1시"))
        assertEquals(0, Denis.hourIn("밤 12시"))
        assertEquals(23, Denis.hourIn("23시"))
        assertEquals(1, Denis.hourIn("밤 1시"))
        assertEquals(15, Denis.hourIn("오후 3시"))
        assertNull(Denis.hourIn("자기 전"))
    }

    @Test
    fun alertGate() {
        val now = today.atTime(21, 0)
        assertTrue(Denis.mayAlert(true, 3, emptyList(), now, null, today))
        assertFalse("꺼 두면 바로 멈춤", Denis.mayAlert(false, 3, emptyList(), now, null, today))
        assertFalse("2시간 안에는 다시 안 부름", Denis.mayAlert(true, 3, listOf(now.minusMinutes(90)), now, null, today))
        assertTrue(Denis.mayAlert(true, 3, listOf(now.minusHours(3)), now, null, today))
        assertFalse("하루 최대", Denis.mayAlert(true, 2, listOf(today.atTime(8, 0), today.atTime(12, 0)), now, null, today))
        assertFalse("저녁 기록 끝낸 날", Denis.mayAlert(true, 3, emptyList(), now, today, today))
    }

    @Test
    fun missedDayDoesNotReset() {
        val kept = setOf(1L, 2L, 3L, 5L, 6L).map { today.minusDays(it) }.toSet()
        assertEquals(3, Denis.run(kept, today))
        assertEquals(5, Denis.piled(kept))
        val f = Focus(1, today, "쇼츠", kept = kept, broke = setOf(today.minusDays(4)))
        assertEquals("오, 3일 연속이네. 약속대로 하나 보여 줄게.", Denis.keptLine(f, today).text)
        assertEquals("하루 빠졌다고 끝난 거 아니야. 쌓인 날 5일 그대로야.", Denis.missedLine(f, today.minusDays(4)).text)
    }

    @Test
    fun cardsMustSayWhen() {
        assertEquals("'열심히 하기'는 계획 아니야. '밤 12시가 되면 폰을 거실에 둔다', 이게 계획.", Denis.vague("열심히 하기")!!.text)
        assertNull(Denis.vague("밤 12시가 되면 폰을 거실에 둔다"))
        assertEquals("책 2분 읽기", Denis.miniText("책 2분 읽기"))
        assertEquals("영어 단어 보기 2분", Denis.miniText("영어 단어 보기"))
        assertEquals("과제 끝내고 나면", Denis.afterWord("과제 끝내기"))
        assertEquals("샤워 끝나면", Denis.afterWord("샤워"))
    }

    @Test
    fun factCheck() {
        assertEquals("맨날", Denis.blameWord("나는 맨날 이 모양이야"))
        assertNull(Denis.blameWord("오늘 좀 피곤해"))
        val goods = listOf(Denis.Good(today.minusDays(1), "공부 40분"), Denis.Good(today.minusDays(1), "8천 걸음"))
        assertEquals("또 '맨날'이래. 어제 공부 40분, 어제 8천 걸음 있거든? 기록 볼래?", Denis.factLine("맨날", goods, today, false).text)
        assertEquals("'맨날'이라며. 그럼 아닌 날 하나만 찾아 봐.", Denis.factLine("맨날", goods, today, true).text)
        assertEquals("'항상'이라며. 그럼 아닌 날 하나만 찾아 봐.", Denis.factLine("항상", goods, today, true).text)
        assertEquals("denis.fact.none", Denis.factLine("맨날", emptyList(), today, true).key)
    }

    @Test
    fun unlocksOnePerDayAndDelaysAfterBedtime() {
        // 3일 동안 아침(8시)과 저녁(8시)에 기분 숫자
        val moods = (0L..2L).associate { today.minusDays(it) to mapOf(2 to 7, 14 to 4) }
        val data = Denis.Data(moods)
        val open = Denis.reveal(3, emptyList(), false, today, false, false, "12시 반", data)
        assertTrue(open is Denis.Reveal.Open)
        open as Denis.Reveal.Open
        assertEquals(Denis.Insight.HOUR, open.kind)
        assertEquals("기분 제일 높은 때는 아침, 평균 7.0. 제일 낮은 때는 저녁, 4.0.", open.lines.last().text)
        // 이틀 기록이면 아직
        assertNull(Denis.reveal(2, emptyList(), false, today, false, false, "12시 반", data))
        // 오늘 하나 열었으면 끝
        assertNull(Denis.reveal(3, listOf(Denis.Shown(Denis.Insight.HOUR, today, "x")), false, today, false, false, "12시 반", data))
        // 취침 시간 넘기면 하루 미룸. 처벌은 하루 한 번
        val late = Denis.reveal(3, emptyList(), false, today, true, false, "12시 반", data)
        assertEquals("12시 반 넘었네. 분석은 내일 하루 쉰다.", (late as Denis.Reveal.Delay).say.text)
        assertNull(Denis.reveal(3, emptyList(), false, today, true, true, "12시 반", data))
    }

    @Test
    fun weeklyLessonAndInsights() {
        assertTrue(Denis.lessonDue(today.atTime(20, 0), emptyList()))
        assertFalse(Denis.lessonDue(today.atTime(10, 0), emptyList()))
        assertFalse(Denis.lessonDue(today.minusDays(1).atTime(20, 0), emptyList()))
        val moods = mapOf(today to mapOf(2 to 8, 3 to 9, 4 to 8), today.minusDays(2) to mapOf(16 to 3, 17 to 4, 18 to 3))
        val best = Denis.bestGroup(moods)!!
        assertEquals("주말 낮", Denis.GROUPS[best.first])
        assertEquals("이번 주엔 네가 먼저 찾아 봐. 언제 기분이 제일 높았어?", Denis.lessonOpen(2).text)
        assertEquals("denis.lesson.check.ok", Denis.lessonCheck(best.first, best.first).key)

        val days = (0L..6L).map { today.minusDays(it) }
        val sleep = days.associateWith { if (it.dayOfMonth % 2 == 0) 480 else 360 }
        val m = days.associateWith { mapOf(2 to if (it.dayOfMonth % 2 == 0) 8 else 4) }
        assertEquals("7시간 넘게 잔 날 기분 8.0, 덜 잔 날 4.0.", Denis.compute(Denis.Insight.SLEEP, Denis.Data(m, sleepMin = sleep))!!.text)
    }

    @Test
    fun safety() {
        assertTrue(Safety.crisis("그냥 죽고 싶다"))
        assertTrue(Safety.crisis("사라지고싶어"))
        assertFalse(Safety.crisis("과제 때문에 죽겠네 배고파"))
        val low = (0L..11L).associate { today.minusDays(it) to 2.5 }
        assertTrue(Safety.lowTwoWeeks(low, today))
        assertFalse(Safety.lowTwoWeeks(low.mapValues { 6.0 }, today))
        assertFalse(Safety.lowTwoWeeks(low.filterKeys { it.isAfter(today.minusDays(5)) }, today))
        assertTrue(Safety.CRISIS_LINES.any { "109" in it })
        assertTrue(Safety.CRISIS_LINES.any { "마들랜" in it })
    }

    /** 사람을 깎아내리는 말이 드니스 대사에 없는지 */
    @Test
    fun noPutDowns() {
        val banned = Regex("의지가 ?약|한심|게으르|게을러|바보|쓰레기|멍청|최악이|구제불능|노답|패배자|실패자|병신")
        val dir = File("src/main/java/com/sungwoo/wdep")
        val src = (dir.listFiles() ?: emptyArray()).filter { it.extension == "kt" }
        assertTrue(src.isNotEmpty())
        val hits = src.flatMap { f ->
            Regex("Say\\(\"[^\"]+\",\\s*\"([^\"]*)\"").findAll(f.readText()).map { it.groupValues[1] }
                .filter { banned.containsMatchIn(it) }.map { "${f.name}: $it" }.toList()
        }
        assertEquals(emptyList<String>(), hits)
    }
}
