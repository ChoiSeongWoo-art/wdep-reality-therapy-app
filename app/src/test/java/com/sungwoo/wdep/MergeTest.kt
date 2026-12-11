package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class MergeTest {
    private fun t(d: Int, h: Int, m: Int) = LocalDateTime.of(2026, 12, d, h, m)

    @Test fun splitNightIsMergedAndNapSeparated() {
        val segs = listOf(
            Seg(t(7, 5, 10), t(7, 10, 20)),   // 두 번째 조각
            Seg(t(7, 2, 10), t(7, 4, 30)),    // 첫 조각
            Seg(t(7, 2, 30), t(7, 4, 0)),     // 다른 앱이 넣은 겹치는 기록
            Seg(t(7, 15, 0), t(7, 16, 10)),   // 낮잠
        )
        val (main, naps) = SleepRepo.splitBlocks(SleepRepo.union(segs))
        assertEquals(2, main.size)
        assertEquals(t(7, 2, 10), main.first().start)
        assertEquals(t(7, 10, 20), main.last().end)
        assertEquals(450L, main.sumOf { it.minutes })   // 2시간 20분 + 5시간 10분
        assertEquals(1, naps.size)
    }

    @Test fun targetTimes() {
        val key = java.time.LocalDate.of(2026, 12, 9)
        assertEquals(t(10, 0, 30), targetBed(key, java.time.LocalTime.of(0, 30)))
        assertEquals(t(9, 23, 30), targetBed(key, java.time.LocalTime.of(23, 30)))
        assertEquals(t(10, 7, 30), targetWake(key, java.time.LocalTime.of(7, 30)))
    }
}
