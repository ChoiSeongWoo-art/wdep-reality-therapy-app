package com.sungwoo.wdep

import java.time.LocalDateTime

/** 워치 앱에서 온 기록 */
sealed class WatchEvent {
    data class Study(val start: LocalDateTime, val end: LocalDateTime) : WatchEvent()
    data class Voice(val time: LocalDateTime, val text: String) : WatchEvent()
    data class Bed(val at: LocalDateTime, val doing: String, val eval: String, val decision: String) : WatchEvent()
    object Hello : WatchEvent()
}

object WatchEvents {
    /** 경로("/wdep-watch/note/1702...")와 값으로 워치 기록을 읽는다. 모르는 것은 null */
    fun parse(path: String, v: Map<String, String>): WatchEvent? = runCatching {
        val kind = path.removePrefix("/wdep-watch/").substringBefore('/')
        fun t(k: String) = LocalDateTime.parse(v.getValue(k))
        when (kind) {
            "study" -> WatchEvent.Study(t("start"), t("end")).takeIf { it.end.isAfter(it.start) }
            "note" -> v["text"]?.trim()?.takeIf { it.isNotEmpty() }?.let { WatchEvent.Voice(t("time"), it) }
            "bed" -> WatchEvent.Bed(t("at"), v["doing"].orEmpty(), v["eval"].orEmpty(), v.getValue("decision"))
            "hello" -> WatchEvent.Hello
            else -> null
        }
    }.getOrNull()
}
