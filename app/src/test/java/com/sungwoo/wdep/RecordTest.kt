package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class RecordTest {
    private val day = LocalDate.of(2026, 12, 11)

    @Test fun sheetDateAndSlot() {
        assertEquals(day, UsageCalc.sheetDate(LocalDateTime.of(2026, 12, 12, 3, 0)))
        assertEquals(day, UsageCalc.sheetDate(LocalDateTime.of(2026, 12, 11, 6, 0)))
        assertEquals(0, UsageCalc.slotOf(LocalDateTime.of(2026, 12, 11, 6, 59)))
        assertEquals(11, UsageCalc.slotOf(LocalDateTime.of(2026, 12, 11, 17, 15)))
        assertEquals(21, UsageCalc.slotOf(LocalDateTime.of(2026, 12, 12, 3, 0)))
    }

    @Test fun dayTextKeepsWordsAndOrder() {
        val notes = listOf(
            Note(2, LocalDateTime.of(2026, 12, 11, 21, 40), "과제가 막막해서\n유튜브를 켰다", place = "관악구 신림동", photo = "note-1.jpg"),
            Note(1, LocalDateTime.of(2026, 12, 11, 17, 15), "친구랑 밥 먹음"),
        )
        val entries = mapOf(11 to SlotEntry("저녁 먹기", "즐거운", 7))
        val text = Record.dayText(day, entries, null, emptyList(), emptyList(), null, notes)
        assertTrue(text.startsWith("WDEP 활동-기분기록지 2026-12-11 (금)"))
        assertTrue(text.contains("오후 5-6시\n- 활동: 저녁 먹기 (직접 적음)\n- 기분(강도): 즐거운(7)\n- 내가 쓴 글 (오후 5:15):\n    친구랑 밥 먹음"))
        assertTrue(text.contains("- 내가 쓴 글 (오후 9:40, 관악구 신림동):\n    과제가 막막해서\n    유튜브를 켰다"))
        assertTrue(text.indexOf("오후 5-6시") < text.indexOf("오후 9-10시"))
        assertFalse(text.contains("note-1.jpg"))      // 사진은 넣지 않음
        assertFalse(text.contains("오전 6-7시"))        // 빈 칸은 건너뜀
        assertEquals("WDEP-활동기록-2026-12-11.txt", Record.fileName(day))
    }

    @Test fun autoRecordsAreMarked() {
        val sleeps = listOf(Seg(LocalDateTime.of(2026, 12, 11, 23, 20), LocalDateTime.of(2026, 12, 12, 7, 0)))
        val study = listOf(Seg(LocalDateTime.of(2026, 12, 11, 20, 0), LocalDateTime.of(2026, 12, 11, 20, 45)))
        val text = Record.dayText(day, emptyMap(), null, sleeps, study, null, emptyList())
        assertTrue(text.contains("오후 11-12시\n- 활동: 오후 11:20에 잠 자기 (자동)\n- 자동 기록: 수면"))
        assertTrue(text.contains("- 자동 기록: 공부 45분"))
        assertTrue(text.contains("공부: 모두 45분"))
    }

    @Test fun emptyDaySaysSo() {
        val text = Record.dayText(day, emptyMap(), null, emptyList(), emptyList(), null, emptyList())
        assertTrue(text.contains("(이날은 적은 것이 없어요)"))
    }

    @Test fun heartAndStressStandIn() {
        val t = LocalDateTime.of(2026, 12, 11, 21, 0)
        val samples = listOf(t to 60, t.plusMinutes(20) to 100, t.plusHours(2) to 62)
        val h = HeartCalc.summarize(day, samples, emptyList(), 58)!!
        assertEquals("80/100", HeartCalc.heartText(h, 15))
        assertEquals("안정 심박보다 +22", HeartCalc.stressText(h, 15))
        assertNull(HeartCalc.stressText(h, 17))         // 62 = 평소와 비슷
        assertNull(HeartCalc.heartText(h, 0))
        val withHrv = HeartCalc.summarize(day, samples, listOf(t.plusMinutes(5) to 35.4), 58)!!
        assertEquals("HRV 35ms", HeartCalc.stressText(withHrv, 15))
        val text = Record.dayText(day, emptyMap(), null, emptyList(), emptyList(), null, emptyList(), h)
        assertTrue(text.contains("오후 9-10시\n- 심박(평균/최고): 80/100\n- 스트레스 대신: 안정 심박보다 +22"))
        assertEquals(58, HeartCalc.baseline(listOf(57, 58, 61), emptyList()))
        assertEquals(0, HeartCalc.baseline(emptyList(), listOf(70, 80)))
    }

    @Test fun exerciseFillsActivity() {
        val s = LocalDateTime.of(2026, 12, 11, 19, 30)
        val move = MoveDay(
            "2026-12-11", List(24) { if (it == 13) 1200 else 0 },
            listOf(Exercise(s, s.plusMinutes(50), "웨이트 트레이닝", kcal = 320, avgHr = 112, place = "관악구 보라매동")),
        )
        assertEquals("웨이트 트레이닝 50분 (평균 심박 112, 320kcal, 관악구 보라매동)", MoveCalc.exerciseText(move, day, 13))
        assertEquals("웨이트 트레이닝 계속", MoveCalc.exerciseText(move, day, 14))
        assertEquals("웨이트 트레이닝 50분 (평균 심박 112, 320kcal, 관악구 보라매동)", UsageCalc.autoFor(null, emptyList(), day, 13, emptyList(), move))
        val text = Record.dayText(day, emptyMap(), null, emptyList(), emptyList(), null, emptyList(), move = move)
        assertTrue(text.contains("오후 7-8시\n- 활동: 웨이트 트레이닝 50분 (평균 심박 112, 320kcal, 관악구 보라매동) (자동)\n- 장소: 관악구 보라매동"))
        assertTrue(text.contains("- 걸음: 1200"))
    }

    @Test fun placesUseNamesAndPhoneLeftHome() {
        val home = NamedPlace("집", 37.4840, 126.9290)
        val pts = listOf(
            PlacePoint(LocalDateTime.of(2026, 12, 11, 8, 0), 37.4841, 126.9291, "관악구 신림동"),
            PlacePoint(LocalDateTime.of(2026, 12, 11, 10, 20), 37.4600, 126.9500, "관악구 대학동"),
        )
        assertEquals("집", MoveCalc.placeText(pts, listOf(home), day, 3))              // 오전 9-10시: 집에 있었음
        assertEquals("집 → 관악구 대학동", MoveCalc.placeText(pts, listOf(home), day, 4))  // 오전 10-11시: 옮김
        assertEquals("관악구 신림동", MoveCalc.placeText(pts, emptyList(), day, 3))
        // 폰은 집에서 안 움직이고 안 썼는데 워치 걸음이 많으면 폰 없이 나간 것
        val move = MoveDay("2026-12-11", List(24) { if (it == 7) 2400 else 0 }, emptyList())
        assertEquals(MoveCalc.AWAY, MoveCalc.placeFor(pts, listOf(home), day, 7, move, 0))
        assertEquals("관악구 대학동", MoveCalc.placeFor(pts, emptyList(), day, 7, move, 12))
        assertTrue(MoveCalc.distance(37.4840, 126.9290, 37.4841, 126.9291) < 20)
    }
}
