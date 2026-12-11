package com.sungwoo.wdep.watch

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class BedPlanTest {
    private val s = BedSettings(LocalTime.of(0, 30), LocalTime.of(7, 30), 10, true)

    @Test
    fun ringsAtBedtimeThenRepeats() {
        val evening = LocalDateTime.of(2026, 12, 11, 22, 0)
        assertEquals(LocalDateTime.of(2026, 12, 12, 0, 30), BedPlan.next(evening, s, slept = false, later = 0))
        val inWindow = LocalDateTime.of(2026, 12, 12, 0, 40)
        assertEquals(LocalDateTime.of(2026, 12, 12, 0, 50), BedPlan.next(inWindow, s, slept = false, later = 0))
        // '조금 더'를 두 번 고르면 5분마다
        assertEquals(LocalDateTime.of(2026, 12, 12, 0, 45), BedPlan.next(inWindow, s, slept = false, later = 2))
    }

    @Test
    fun stopsAfterSleepOrWhenOff() {
        val inWindow = LocalDateTime.of(2026, 12, 12, 0, 40)
        assertEquals(LocalDateTime.of(2026, 12, 13, 0, 30), BedPlan.next(inWindow, s, slept = true, later = 0))
        assertNull(BedPlan.next(inWindow, s.copy(enforce = false), slept = false, later = 0))
    }

    @Test
    fun nightKeyAndElapsed() {
        assertEquals(LocalDate.of(2026, 12, 11), BedPlan.nightKey(LocalDateTime.of(2026, 12, 12, 1, 0)))
        assertEquals(LocalDate.of(2026, 12, 12), BedPlan.nightKey(LocalDateTime.of(2026, 12, 12, 23, 0)))
        assertEquals("1:05", BedPlan.elapsed(LocalDateTime.of(2026, 12, 12, 9, 0), LocalDateTime.of(2026, 12, 12, 10, 5)))
        assertTrue(BedPlan.inWindow(LocalTime.of(1, 0), s))
        assertFalse(BedPlan.inWindow(LocalTime.of(12, 0), s))
    }
}
