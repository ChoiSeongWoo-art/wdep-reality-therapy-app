package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class UsageTest {
    private val m = 60_000L
    private val h = 60 * m

    @Test fun segmentsFollowForegroundApp() {
        val ev = listOf(
            UEv(0, UsageCalc.RESUMED, "yt"),
            UEv(10 * m, UsageCalc.RESUMED, "kakao"),   // 다른 앱으로 넘어감
            UEv(15 * m, UsageCalc.PAUSED, "kakao"),
            UEv(20 * m, UsageCalc.RESUMED, "yt"),
            UEv(30 * m, UsageCalc.SCREEN_OFF, ""),      // 화면 꺼짐
            UEv(50 * m, UsageCalc.RESUMED, "yt"),       // 끝날 때까지 켜 둠
        )
        val segs = UsageCalc.segments(ev, 60 * m)
        assertEquals(
            listOf(USeg("yt", 0, 10 * m), USeg("kakao", 10 * m, 15 * m), USeg("yt", 20 * m, 30 * m), USeg("yt", 50 * m, 60 * m)),
            segs
        )
        assertEquals(mapOf("yt" to 30 * m, "kakao" to 5 * m), UsageCalc.totals(segs))
    }

    @Test fun hoursSplitAcrossBoundary() {
        // 0시 50분 ~ 1시 20분 유튜브 → 첫 칸 10분, 둘째 칸 20분
        val segs = listOf(USeg("yt", 50 * m, 80 * m))
        val day = UsageCalc.summarize("2026-12-11", segs, 0, emptyList(), emptyList()) { if (it == "yt") "유튜브" else it }
        assertEquals(10, day.hours[0])
        assertEquals(20, day.hours[1])
        assertEquals("유튜브", day.hourTop[1])
        assertEquals(20, day.hourTopMin[1])
        assertEquals(30, day.totalMin)
        assertEquals("유튜브 20분", UsageCalc.autoText(day, 1))
        assertNull(UsageCalc.autoText(day, 2))
        // 저장했다가 다시 읽어도 같다
        assertEquals(day, DaySummary.from(day.toJson()))
    }

    @Test fun slotLabelsLikeWorkbook() {
        assertEquals("오전 6-7", UsageCalc.slotLabel(0))
        assertEquals("오전 11-12", UsageCalc.slotLabel(5))
        assertEquals("오후 12-1", UsageCalc.slotLabel(6))
        assertEquals("오후 11-12", UsageCalc.slotLabel(17))
        assertEquals("오전 12-1", UsageCalc.slotLabel(18))
        assertEquals("오전 5-6", UsageCalc.slotLabel(23))
    }

    @Test fun sleepFillsSlots() {
        val d = LocalDate.of(2026, 12, 11)
        val sleep = listOf(Seg(LocalDateTime.of(2026, 12, 11, 23, 20), LocalDateTime.of(2026, 12, 12, 7, 10)))
        // 칸 17 = 오후 11-12, 칸 18 = 오전 12-1
        assertEquals("오후 11:20에 잠 자기", UsageCalc.sleepText(sleep, d, 17))
        assertEquals("잠 자기", UsageCalc.sleepText(sleep, d, 18))
        assertNull(UsageCalc.sleepText(sleep, d, 16))
        // 다음 날 기록지의 칸 1 = 오전 7-8
        assertEquals("오전 7:10에 일어나기", UsageCalc.sleepText(sleep, d.plusDays(1), 1))
    }

    @Test fun sleepAndPhoneCombined() {
        val d = LocalDate.of(2026, 12, 11)
        val start = LocalDateTime.of(2026, 12, 11, 6, 0)
        val dayStart = 0L
        // 칸 17(오후 11시)에 유튜브 30분
        val day = UsageCalc.summarize(d.toString(), listOf(USeg("yt", 17 * h, 17 * h + 30 * m)), dayStart, emptyList(), emptyList()) { "유튜브" }
        val sleep = listOf(Seg(start.plusHours(17).plusMinutes(40), start.plusHours(25)))
        assertEquals("유튜브 30분, 오후 11:40에 잠 자기", UsageCalc.autoFor(day, sleep, d, 17))
        assertEquals("잠 자기", UsageCalc.autoFor(day, sleep, d, 18))
    }

    @Test fun studySessionsFillSlot() {
        val d = LocalDate.of(2026, 12, 11)
        // 칸 14 = 오후 8-9시. 8:10~8:50 공부, 겹쳐 넣은 8:30~8:40은 한 번만 센다
        val s = listOf(
            Seg(LocalDateTime.of(2026, 12, 11, 20, 10), LocalDateTime.of(2026, 12, 11, 20, 50)),
            Seg(LocalDateTime.of(2026, 12, 11, 20, 30), LocalDateTime.of(2026, 12, 11, 20, 40)),
        )
        assertEquals(40, UsageCalc.overlapMin(s, d, 14))
        assertEquals("공부(열품타) 40분", UsageCalc.autoFor(null, emptyList(), d, 14, s))
        assertNull(UsageCalc.autoFor(null, emptyList(), d, 15, s))
    }
}

