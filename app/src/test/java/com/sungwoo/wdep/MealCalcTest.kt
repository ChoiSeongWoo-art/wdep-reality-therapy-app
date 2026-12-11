package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MealCalcTest {
    private val day = LocalDate.of(2026, 12, 11)

    @Test fun asksAfterMealTimeUntilPhotoSent() {
        assertNull(MealCalc.due(emptyList(), day.atTime(12, 0)))        // 아직 물어볼 시각 전
        assertEquals(MealKind.LUNCH, MealCalc.due(emptyList(), day.atTime(12, 50)))
        val ate = Note(1, day.atTime(12, 55), "점심 먹음", photo = "x.jpg")
        assertTrue(MealCalc.isMeal(ate))
        assertNull(MealCalc.due(listOf(ate), day.atTime(13, 10)))
        assertNull(MealCalc.due(emptyList(), day.atTime(15, 0)))        // 끼니 시간 밖
        assertEquals("점심 먹었어? 먹었으면 사진 하나 찍어 줘. 아직이면 지금 먹고 와.", MealCalc.line(MealKind.LUNCH, false).text)
        // 다시 물을 때는 단호하게
        assertEquals("지금 일어나서 밥 먹고 와. 사진 안 오면 다음 거 안 넘어가.", MealCalc.line(MealKind.LUNCH, true).text)
    }

    @Test fun nextAskTimes() {
        assertEquals(day.atTime(12, 40), MealCalc.nextAsk(day.atTime(9, 30)))
        assertEquals(day.atTime(13, 20), MealCalc.nextAsk(day.atTime(12, 40)))
        assertEquals(day.plusDays(1).atTime(8, 30), MealCalc.nextAsk(day.atTime(19, 30)))
    }

    @Test fun mealPhotosAreNotThoughts() {
        val d = SpiritDay(day, notes = listOf(Note(1, day.atTime(12, 55), "점심 먹음", photo = "x.jpg")))
        assertTrue(d.written.isEmpty())
        assertEquals(listOf(Feed.EAT), SpiritCalc.gains(d).map { it.feed })
    }
}
