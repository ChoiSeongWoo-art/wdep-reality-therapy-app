package com.sungwoo.wdep

import org.json.JSONArray
import org.json.JSONObject

/**
 * 정령이 하는 말 한 줄.
 * key = 어떤 상황에서 나온 말인지 (같은 상황이면 같은 key),
 * vars = 그 말에 들어간 바뀌는 값 (앱 이름, 분, 과목, 오빠가 적은 말 등).
 * 오빠가 "이건 아니야"를 누르고 고쳐 쓰면, 같은 key의 말은 다음부터 오빠가 쓴 말투로 나온다.
 */
data class Say(val key: String, val text: String, val vars: Map<String, String> = emptyMap()) {
    fun toJson(): JSONObject = JSONObject().put("key", key).put("text", text)
        .put("vars", JSONObject().apply { vars.forEach { (k, v) -> put(k, v) } })

    companion object {
        fun from(o: JSONObject) = Say(
            o.getString("key"), o.getString("text"),
            o.optJSONObject("vars")?.let { v -> v.keys().asSequence().associateWith { v.getString(it) } } ?: emptyMap(),
        )

        fun listToJson(l: List<Say>): String = JSONArray().apply { l.forEach { put(it.toJson()) } }.toString()
        fun listFrom(s: String?): List<Say> = runCatching {
            val a = JSONArray(s)
            (0 until a.length()).map { from(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }
}

/** 오빠가 고쳐 쓴 말 하나. template = 바뀌는 값을 {이름}으로 바꿔 둔 모양 */
data class VoiceFix(val key: String, val original: String, val mine: String, val template: String, val at: String) {
    fun toJson(): JSONObject = JSONObject().put("key", key).put("original", original).put("mine", mine)
        .put("template", template).put("at", at)

    companion object {
        fun from(o: JSONObject) = VoiceFix(o.getString("key"), o.optString("original"), o.getString("mine"),
            o.optString("template", o.getString("mine")), o.optString("at"))
    }
}

/** 고쳐 쓴 말을 다음 말에 쓰는 계산. 안드로이드 기능을 쓰지 않아서 컴퓨터에서 시험할 수 있다 */
object Voice {
    private val JOSA = listOf("이라고", "라고", "이래", "래", "을", "를", "이", "가", "은", "는", "과", "와", "으로", "로")
    private val PAIR = mapOf(
        "이라고" to ("이라고" to "라고"), "라고" to ("이라고" to "라고"),
        "이래" to ("이래" to "래"), "래" to ("이래" to "래"),
        "을" to ("을" to "를"), "를" to ("을" to "를"),
        "이" to ("이" to "가"), "가" to ("이" to "가"),
        "은" to ("은" to "는"), "는" to ("은" to "는"),
        "과" to ("과" to "와"), "와" to ("과" to "와"),
        "으로" to ("으로" to "로"), "로" to ("으로" to "로"),
    )

    /** 오빠가 쓴 말에서 이번에 들어간 값(앱 이름, 분 등)을 {이름}으로 바꾼다. 값 뒤에 붙은 조사도 함께 기억한다 */
    fun template(mine: String, vars: Map<String, String>): String {
        var t = mine.trim()
        vars.entries.filter { it.value.isNotBlank() && (it.value.length >= 2 || it.value.all(Char::isDigit)) }
            .sortedByDescending { it.value.length }
            .forEach { (name, value) ->
                val v = Regex.escape(value)
                val re = if (value.all(Char::isDigit)) Regex("(?<![0-9])$v(?![0-9])") else Regex(v)
                t = re.replace(t) { "\u0000$name\u0000" }
            }
        // {이름} 바로 뒤의 조사는 {이름|조사}로 적어 두었다가, 다음 값의 받침에 맞게 고른다
        val josa = JOSA.joinToString("|")
        t = Regex("\u0000(\\w+)\u0000($josa)(?![가-힣])").replace(t) { "{${it.groupValues[1]}|${it.groupValues[2]}}" }
        return t.replace(Regex("\u0000(\\w+)\u0000")) { "{${it.groupValues[1]}}" }
    }

    /** 모양에 이번 값을 채운다. 채울 값이 없는 자리가 있으면 null (그럴 땐 원래 말을 쓴다) */
    fun fill(template: String, vars: Map<String, String>): String? {
        var missing = false
        val out = Regex("\\{(\\w+)(?:\\|([가-힣]+))?\\}").replace(template) { m ->
            val v = vars[m.groupValues[1]]
            if (v.isNullOrBlank()) { missing = true; "" }
            else {
                val j = m.groupValues[2]
                if (j.isEmpty()) v else v + pick(v, j)
            }
        }
        return if (missing) null else out
    }

    private fun pick(word: String, josa: String): String {
        val (withB, without) = PAIR[josa] ?: return josa
        return when (HabitCalc.batchimOf(word)) { true -> withB; false -> without; null -> josa }
    }

    /** 같은 상황에서 오빠가 고쳐 쓴 말이 있으면 그 말투로 바꾼다 (가장 최근에 고친 것) */
    fun apply(says: List<Say>, fixes: List<VoiceFix>): List<Say> {
        if (fixes.isEmpty()) return says
        val latest = fixes.groupBy { it.key }.mapValues { (_, l) -> l.last() }
        return says.map { s -> latest[s.key]?.let { f -> fill(f.template, s.vars)?.let { s.copy(text = it) } } ?: s }
    }

    /** 드라이브에 함께 올려서, 아침에 하루 얘기를 쓸 때 말투 예시로 쓰게 하는 글 */
    fun examplesText(fixes: List<VoiceFix>): String = buildString {
        appendLine("정령 말투 고친 것 (성우가 '이건 아니야'를 누르고 직접 고쳐 쓴 말. 아래 '고친 말'의 말투를 따를 것)")
        appendLine()
        fixes.forEach { f ->
            appendLine("- ${f.at}")
            appendLine("  원래 말: ${f.original}")
            appendLine("  고친 말: ${f.mine}")
        }
    }
}
