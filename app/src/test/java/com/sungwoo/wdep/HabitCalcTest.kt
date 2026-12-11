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

    @Test fun messageIsObserverProseWithoutQuestion() {
        val now = LocalDateTime.of(2026, 12, 11, 23, 20)
        val note = Note(1, LocalDateTime.of(2026, 12, 11, 22, 5), "나만 뒤처진 것 같다. 다들 벌써 끝냈다.")
        val lines = HabitCalc.message("성우", now, "유튜브", 25, HeavyPattern(17, "유튜브", 5, 50, 14), note)
        assertEquals(
            listOf(
                "오후 11:20, 성우는 유튜브를 25분째 쓰고 있다.",
                "1시간 15분 전, 성우는 '나만 뒤처진 것 같다'라고 적었다.",
                "지난 14일 동안 오후 11-12시에 유튜브를 오래 쓴 날이 5일이었다.",
            ),
            lines,
        )
        assertTrue(lines.none { it.contains("?") })
    }

    @Test fun particles() {
        assertEquals("인스타그램을", HabitCalc.eulReul("인스타그램"))
        assertEquals("카카오톡을", HabitCalc.eulReul("카카오톡"))
        assertEquals("YouTube을(를)", HabitCalc.eulReul("YouTube"))
        assertEquals("지훈은", HabitCalc.eunNeun("지훈"))
        assertEquals("망했음이라고", HabitCalc.iraGo("망했음"))
    }
}
