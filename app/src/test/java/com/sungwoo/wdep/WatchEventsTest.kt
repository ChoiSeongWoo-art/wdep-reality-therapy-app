package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class WatchEventsTest {
    @Test fun study() {
        val e = WatchEvents.parse("/wdep-watch/study/1", mapOf("start" to "2026-12-11T14:00", "end" to "2026-12-11T15:30:10", "stamp" to "1"))
        assertEquals(WatchEvent.Study(LocalDateTime.of(2026, 12, 11, 14, 0), LocalDateTime.of(2026, 12, 11, 15, 30, 10)), e)
    }

    @Test fun studyBackwardsIsIgnored() {
        assertNull(WatchEvents.parse("/wdep-watch/study/1", mapOf("start" to "2026-12-11T15:00", "end" to "2026-12-11T14:00")))
    }

    @Test fun voiceNote() {
        val e = WatchEvents.parse("/wdep-watch/note/2", mapOf("time" to "2026-12-11T21:05:00", "text" to "  발표 생각에 계속 불안했다 "))
        assertEquals(WatchEvent.Voice(LocalDateTime.of(2026, 12, 11, 21, 5), "발표 생각에 계속 불안했다"), e)
        assertNull(WatchEvents.parse("/wdep-watch/note/3", mapOf("time" to "2026-12-11T21:05:00", "text" to " ")))
    }

    @Test fun bedCheck() {
        val e = WatchEvents.parse("/wdep-watch/bed/4", mapOf("at" to "2026-12-12T00:10:00", "doing" to "유튜브", "eval" to "도움 안 돼요", "decision" to "지금 잘게요"))
        assertEquals(WatchEvent.Bed(LocalDateTime.of(2026, 12, 12, 0, 10), "유튜브", "도움 안 돼요", "지금 잘게요"), e)
    }

    @Test fun helloAndUnknown() {
        assertEquals(WatchEvent.Hello, WatchEvents.parse("/wdep-watch/hello", mapOf("stamp" to "1")))
        assertNull(WatchEvents.parse("/wdep-watch/other/1", emptyMap()))
        assertNull(WatchEvents.parse("/wdep-watch/study/1", mapOf("start" to "엉망")))
    }
}
