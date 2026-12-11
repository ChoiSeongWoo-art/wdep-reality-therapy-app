package com.sungwoo.wdep.watch

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** 폰 앱에서 받은 취침 설정 */
data class BedSettings(
    val bed: LocalTime = LocalTime.of(0, 30),
    val wake: LocalTime = LocalTime.of(7, 30),
    val repeat: Int = 5,
    val enforce: Boolean = true,
)

/** 언제 워치를 울릴지 계산 (폰 앱과 같은 규칙) */
object BedPlan {
    /** 지금이 취침 시각 ~ 기상 시각 사이인지 */
    fun inWindow(now: LocalTime, s: BedSettings): Boolean =
        if (s.bed.isAfter(s.wake)) !now.isBefore(s.bed) || now.isBefore(s.wake)
        else !now.isBefore(s.bed) && now.isBefore(s.wake)

    /** 오늘 밤을 가리키는 날짜 (낮 12시 전이면 전날 밤) */
    fun nightKey(now: LocalDateTime): LocalDate =
        if (now.hour < 12) now.toLocalDate().minusDays(1) else now.toLocalDate()

    /** '조금 더'를 두 번 고른 뒤부터는 5분마다 */
    fun repeatMinutes(s: BedSettings, later: Int): Int = if (later >= 2) minOf(5, s.repeat) else s.repeat

    /** 다음에 울릴 시각. 끄면 null */
    fun next(now: LocalDateTime, s: BedSettings, slept: Boolean, later: Int): LocalDateTime? {
        if (!s.enforce) return null
        if (inWindow(now.toLocalTime(), s) && !slept) {
            return now.plusMinutes(repeatMinutes(s, later).toLong()).withSecond(0).withNano(0)
        }
        var t = now.toLocalDate().atTime(s.bed)
        if (!t.isAfter(now)) t = t.plusDays(1)
        return t
    }

    /** 공부 중 시간 글 ("1:05") */
    fun elapsed(start: LocalDateTime, now: LocalDateTime): String {
        val m = java.time.Duration.between(start, now).toMinutes().coerceAtLeast(0)
        return "${m / 60}:${(m % 60).toString().padStart(2, '0')}"
    }
}
