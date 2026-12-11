package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceTest {
    private val said = Say("plan.written", "오후 6:30부터 오후 8:00까지 통계 과제를 한다고 적어 놓은 거 오빠잖아. 근데 지금 인스타그램 14분째야.",
        mapOf("subject" to "통계 과제", "span" to "오후 6:30부터 오후 8:00까지", "app" to "인스타그램", "min" to "14"))
    private val mine = "통계 과제 한다며. 인스타그램 14분이나 보고 앉아 있냐? 빨리 통계 과제를 펴."

    @Test fun rememberWhatChangesAndTheParticle() {
        assertEquals("{subject} 한다며. {app} {min}분이나 보고 앉아 있냐? 빨리 {subject|를} 펴.", Voice.template(mine, said.vars))
    }

    @Test fun nextTimeUsesMyWordingWithNewValues() {
        val fix = VoiceFix("plan.written", said.text, mine, Voice.template(mine, said.vars), "2026-12-11T19:00")
        val next = said.copy(text = "…", vars = mapOf("subject" to "수학 문제집", "span" to "", "app" to "유튜브", "min" to "30"))
        assertEquals("수학 문제집 한다며. 유튜브 30분이나 보고 앉아 있냐? 빨리 수학 문제집을 펴.",
            Voice.apply(listOf(next), listOf(fix)).single().text)
        // 다른 상황의 말은 그대로
        val other = Say("plan.go", "폰 엎어 놓고 바로 펴.")
        assertEquals(other, Voice.apply(listOf(other), listOf(fix)).single())
    }

    @Test fun fallsBackWhenAValueIsMissing() {
        assertNull(Voice.fill("{q}래. 또 그러네.", emptyMap()))
        assertEquals("'맨날 이 모양'이래. 또 그러네.", Voice.fill("'{q}'이래. 또 그러네.", mapOf("q" to "맨날 이 모양")))
    }

    @Test fun saysSurviveTheTrip() {
        assertEquals(listOf(said), Say.listFrom(Say.listToJson(listOf(said))))
    }
}
