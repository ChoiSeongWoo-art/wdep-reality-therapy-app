package com.sungwoo.wdep

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ImportTest {
    // 삼성 헬스 내보내기와 같은 모양: 첫 줄은 파일 정보, 둘째 줄이 열 이름, 끝에 쉼표
    private val csv = """com.samsung.shealth.sleep,6323001,9
original_efficiency,mental_recovery,"factor_01",com.samsung.health.sleep.start_time,com.samsung.health.sleep.custom,com.samsung.health.sleep.end_time,com.samsung.health.sleep.time_offset,com.samsung.health.sleep.datauuid,
91.2,70,"{""a"":1,""b"":2}",2026-12-08 16:20:00.000,,2026-12-08 23:05:00.000,UTC+0900,abc,
88.0,65,,2026-12-09 15:40:00.000,,2026-12-09 22:50:00.000,UTC+0900,def,
"""

    @Test fun csvRowsAreUtc() {
        val r = SleepImporter.readText(csv)
        assertEquals(2, r.size)
        assertEquals(Instant.parse("2026-12-08T16:20:00Z"), r[0].first)   // 한국 시각 12/9 01:20
        assertEquals(Instant.parse("2026-12-08T23:05:00Z"), r[0].second)  // 한국 시각 12/9 08:05
    }

    @Test fun jsonAndMillis() {
        val json = """[{"com.samsung.health.sleep.start_time": 1765297200000, "com.samsung.health.sleep.end_time": 1765322400000}]"""
        val r = SleepImporter.readText(json)
        assertEquals(1, r.size)
        assertEquals(7 * 60L, (r[0].second.toEpochMilli() - r[0].first.toEpochMilli()) / 60000)
    }

    @Test fun zipPicksOnlySleepFile() {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            z.putNextEntry(ZipEntry("Samsung Health/com.samsung.shealth.sleep.20261210.csv")); z.write(csv.toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("Samsung Health/com.samsung.health.sleep_stage.20261210.csv")); z.write(csv.toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("Samsung Health/com.samsung.shealth.exercise.20261210.csv")); z.write(csv.toByteArray()); z.closeEntry()
        }
        val r = SleepImporter.readAny("x.zip", ByteArrayInputStream(bos.toByteArray()))
        assertEquals(2, r.size)
    }
}
