package com.sungwoo.wdep.watch

import android.content.Context
import java.time.LocalDateTime
import java.time.LocalTime

/** 워치 안에 남겨 두는 값 */
class WatchStore(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("wdep_watch", Context.MODE_PRIVATE)

    var settings: BedSettings
        get() = BedSettings(
            LocalTime.parse(p.getString("bed", "00:30")), LocalTime.parse(p.getString("wake", "07:30")),
            p.getInt("repeat", 5), p.getBoolean("enforce", true),
        )
        set(v) = p.edit().putString("bed", v.bed.toString()).putString("wake", v.wake.toString())
            .putInt("repeat", v.repeat).putBoolean("enforce", v.enforce).apply()

    /** 폰에서 설정을 한 번이라도 받았는지 */
    var gotSettings: Boolean
        get() = p.getBoolean("got", false)
        set(v) = p.edit().putBoolean("got", v).apply()

    /** '지금 잘게요'를 누른 밤 (폰이나 워치) */
    var sleptKey: String
        get() = p.getString("slept", "") ?: ""
        set(v) = p.edit().putString("slept", v).apply()

    fun sleptTonight(now: LocalDateTime = LocalDateTime.now()) = sleptKey == BedPlan.nightKey(now).toString()

    /** 오늘 밤 '조금 더'를 고른 횟수 */
    fun later(now: LocalDateTime = LocalDateTime.now()): Int =
        if (p.getString("laterKey", "") == BedPlan.nightKey(now).toString()) p.getInt("later", 0) else 0

    fun addLater(now: LocalDateTime = LocalDateTime.now()) {
        p.edit().putString("laterKey", BedPlan.nightKey(now).toString()).putInt("later", later(now) + 1).apply()
    }

    /** 공부 시작 시각 (null = 공부 중 아님) */
    var studyStart: LocalDateTime?
        get() = p.getString("studyStart", null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        set(v) = if (v == null) p.edit().remove("studyStart").apply() else p.edit().putString("studyStart", v.withNano(0).toString()).apply()
}
