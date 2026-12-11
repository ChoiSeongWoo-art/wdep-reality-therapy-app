package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class SituationTest {
    private val day = LocalDate.of(2026, 12, 11)
    private fun at(h: Int, m: Int) = day.atTime(h, m)
    private val named = listOf(NamedPlace("집", 35.18, 128.56), NamedPlace("학교", 35.17, 128.55))
    private val pts = listOf(
        PlacePoint(at(9, 5), 35.17, 128.55, "월영동"),
        PlacePoint(at(16, 50), 35.17, 128.55, "월영동"),
        PlacePoint(at(17, 30), 35.18, 128.56, "월영동"),
    )
    private val ctx = SituationCtx(pts, named,
        listOf(PlanBlock(1, day, LocalTime.of(20, 0), LocalTime.of(21, 0), "통계")),
        listOf(Exercise(at(18, 10), at(19, 0), "웨이트")))

    @Test fun neverSaysRawAreaNames() {
        assertEquals("", Situation.of(Note(1, at(13, 0), "글", "월영동"), null))
        assertEquals("", Situation.of(Note(1, at(13, 0), "글", "월영동"), SituationCtx()))
    }

    @Test fun saysWhatHeWasDoing() {
        assertEquals("하교하다가 ", Situation.of(Note(1, at(17, 10), "글", "월영동"), ctx))
        assertEquals("학교에서 ", Situation.of(Note(1, at(16, 45), "글", "월영동"), ctx))
        assertEquals("운동하다가 ", Situation.of(Note(1, at(18, 30), "글", "월영동"), ctx))
        assertEquals("통계 공부 하다가 ", Situation.of(Note(1, at(20, 30), "글", "월영동"), ctx))
        assertEquals("집에서 ", Situation.of(Note(1, at(22, 0), "글", "집"), ctx))
        assertEquals("학교에만 가면", Situation.placeWhen("학교"))
        assertEquals(null, Situation.placeWhen("월영동"))
    }
}
