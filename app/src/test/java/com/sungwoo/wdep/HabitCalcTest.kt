package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class HabitCalcTest {
    private fun day(date: String, slot: Int, app: String, min: Int) = DaySummary(
        date, min, List(24) { if (it == slot) min else 0 }, List(24) { if (it == slot) app else "" },
        List(24) { if (it == slot) min else 0 }, List(24) { 0 }, "", emptyList(), 0, 0, emptyList(),
    )

    @Test fun findsRepeatedHeavySlot() {
        // 오후 11-12시 칸 = 17
        val days = listOf(
            day("2026-12-01", 17, "유튜브", 50), day("2026-12-02", 17, "유튜브", 40),
            day("2026-12-03", 17, "유튜브", 45), day("2026-12-04", 17, "유튜브", 20),
            day("2026-12-05", 10, "인스타그램", 50),
        )
        val ps = HabitCalc.patterns(days)
        assertEquals(1, ps.size)
        assertEquals(HeavyPattern(17, "유튜브", 3, 45, 5), ps[0])
        assertEquals(ps[0], HabitCalc.match(ps, 18, "유튜브"))   // 바로 다음 칸도 같은 습관으로 봄
        assertNull(HabitCalc.match(ps, 17, "인스타그램"))
    }

    @Test fun nudgeRule() {
        val p = HeavyPattern(17, "유튜브", 3, 45, 14)
        assertTrue(HabitCalc.shouldNudge(20, p))
        assertFalse(HabitCalc.shouldNudge(19, p))
        assertFalse(HabitCalc.shouldNudge(59, null))
        assertTrue(HabitCalc.shouldNudge(60, null))
    }

    @Test fun spiritSpeaksLikeBluntSister() {
        val now = LocalDateTime.of(2026, 12, 11, 23, 20)
        val note = Note(1, LocalDateTime.of(2026, 12, 11, 22, 5), "나만 뒤처진 것 같다. 다들 벌써 끝냈다.", "월영동")
        val lines = HabitCalc.message(now, "유튜브", 25, HeavyPattern(17, "유튜브", 5, 50, 14), note, 70, 4000)
        assertEquals(
            listOf(
                "오빠, 유튜브 25분째 보고 있는 거 알지? 이제 내려놔.",
                "1시간 15분 전에 월영동에서 '나만 뒤처진 것 같다'라고 적어 놓고 지금 이거 보고 있는 거잖아.",
                "'나만 뒤처진 것 같다'래. 또 남 얘기야? 오늘 공부도 1시간 10분 했거든? 남 말고 어제 오빠랑 비교해.",
                "지난 14일 중에 5일이나 이 시간에 유튜브를 붙잡고 있었더라? 오늘은 여기서 끊어.",
                "폰 충전기에 꽂아 놓고 그냥 누워. 내일 아침에 봐도 안 늦거든?",
            ),
            lines.map { it.text },
        )
        assertEquals("reframe.compare.ev", lines[2].key)
        assertEquals("지훈아", HabitCalc.aYa("지훈"))
    }

    @Test fun insteadDependsOnTime() {
        val d = LocalDateTime.of(2026, 12, 11, 15, 0)
        assertTrue(HabitCalc.instead(d, 30, 8000).text.startsWith("공부 앱"))
        assertTrue(HabitCalc.instead(d.withHour(7), 0, 500).text.startsWith("밖에"))
        assertTrue(HabitCalc.instead(d.withHour(1), 0, 0).text.startsWith("폰 충전기"))
    }

    @Test fun particles() {
        assertEquals("인스타그램을", HabitCalc.eulReul("인스타그램"))
        assertEquals("카카오톡을", HabitCalc.eulReul("카카오톡"))
        assertEquals("YouTube을(를)", HabitCalc.eulReul("YouTube"))
        assertEquals("지훈은", HabitCalc.eunNeun("지훈"))
        assertEquals("망했음이라고", HabitCalc.iraGo("망했음"))
        assertEquals("'맨날 이 모양'이래", HabitCalc.quoteRae("맨날 이 모양"))
        assertEquals("'어차피 늦었다'래", HabitCalc.quoteRae("어차피 늦었다"))
    }
}
