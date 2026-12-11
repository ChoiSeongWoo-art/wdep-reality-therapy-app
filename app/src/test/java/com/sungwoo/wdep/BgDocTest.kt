package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BgDocTest {
    @Test
    fun testTextAndName() {
        val d = BgDoc(1, BgDoc.TEST, "MBTI", "2025-03-02", "INFP", listOf(BgFile("결과지.pdf", "x.pdf", "application/pdf")))
        val t = d.asText()
        assertTrue(t.startsWith("심리검사: MBTI\n날짜: 2025-03-02\n첨부: 결과지.pdf"))
        assertTrue(t.trimEnd().endsWith("INFP"))
        assertEquals("MBTI 2025-03-02", d.baseName())
        assertEquals("심리검사", BgDoc.folderOf(d.kind))
    }

    @Test
    fun lifeNameIsSafe() {
        val d = BgDoc(2, BgDoc.LIFE, "초등학교/중학교 시절", "", "기억")
        assertEquals("초등학교_중학교 시절", d.baseName())
        assertEquals("생애사", BgDoc.folderOf(d.kind))
        assertEquals("생애사", BgDoc(3, BgDoc.LIFE, "", "", "x").baseName())
    }
}
