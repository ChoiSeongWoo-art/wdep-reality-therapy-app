package com.sungwoo.wdep

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** 현실치료 5가지 기본 욕구 */
val NEEDS = listOf("생존", "사랑·소속", "힘·성취", "자유", "재미")

/** SAMIC3: 좋은 계획의 조건 */
val SAMIC = listOf(
    "S 단순한가요? (한 문장으로 말할 수 있어요)",
    "A 달성할 수 있나요? (너무 어렵지도 쉽지도 않아요)",
    "M 측정할 수 있나요? (시각·횟수·분이 들어 있어요)",
    "I 바로 시작할 수 있나요? (오늘·내일 할 수 있어요)",
    "I 내가 직접 정했나요? (남이 시킨 게 아니에요)",
    "C 내가 통제할 수 있나요? (남이 도와줘야만 되는 게 아니에요)",
    "C 꾸준히 할 수 있나요? (한 번 하고 끝나지 않아요)",
    "C 약속하고 지킬 건가요? (지키겠다고 다짐해요)",
)

val EVAL_CHOICES = listOf("도움 돼요", "조금 돼요", "도움 안 돼요")

data class WdepRecord(
    val id: Long,
    val createdAt: String,
    val want: String,
    val needs: List<String>,
    val doing: String,
    val thinking: String,
    val feeling: String,
    val body: String,
    val evalChoice: String,
    val evalReason: String,
    val plan: String,
    val planWhen: String,
    val kept: String, // "", "지켰어요", "못 지켰어요"
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("createdAt", createdAt).put("want", want)
        .put("needs", JSONArray(needs)).put("doing", doing).put("thinking", thinking)
        .put("feeling", feeling).put("body", body).put("evalChoice", evalChoice)
        .put("evalReason", evalReason).put("plan", plan).put("planWhen", planWhen)
        .put("kept", kept)

    companion object {
        fun from(o: JSONObject) = WdepRecord(
            o.getLong("id"), o.optString("createdAt"), o.optString("want"),
            o.optJSONArray("needs")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(),
            o.optString("doing"), o.optString("thinking"), o.optString("feeling"),
            o.optString("body"), o.optString("evalChoice"), o.optString("evalReason"),
            o.optString("plan"), o.optString("planWhen"), o.optString("kept"),
        )
    }
}

/** 취침 점검 화면에서 남긴 기록 한 건 */
data class BedCheck(val at: String, val doing: String, val eval: String, val decision: String)

class Store(ctx: Context) {
    private val p: SharedPreferences =
        ctx.applicationContext.getSharedPreferences("wdep", Context.MODE_PRIVATE)

    // ---------- 설정 ----------
    var bedtime: LocalTime
        get() = LocalTime.parse(p.getString("bedtime", "00:30"))
        set(v) = p.edit().putString("bedtime", v.toString()).apply()
    var waketime: LocalTime
        get() = LocalTime.parse(p.getString("waketime", "07:30"))
        set(v) = p.edit().putString("waketime", v.toString()).apply()
    var repeatMinutes: Int
        get() = p.getInt("repeat", 5)
        set(v) = p.edit().putInt("repeat", v).apply()
    var enforce: Boolean
        get() = p.getBoolean("enforce", true)
        set(v) = p.edit().putBoolean("enforce", v).apply()
    var blockedApps: Set<String>
        get() = p.getStringSet("blocked", emptySet()) ?: emptySet()
        set(v) = p.edit().putStringSet("blocked", v).apply()

    // ---------- 취침 시간 계산 ----------
    /** 지금이 취침 시각 ~ 기상 시각 사이인지 */
    fun inWindow(now: LocalTime = LocalTime.now()): Boolean {
        val b = bedtime; val w = waketime
        return if (b.isAfter(w)) !now.isBefore(b) || now.isBefore(w)
        else !now.isBefore(b) && now.isBefore(w)
    }

    /** 오늘 밤을 가리키는 날짜 (낮 12시 전이면 전날 밤으로 봄) */
    fun nightKey(now: LocalDateTime = LocalDateTime.now()): LocalDate =
        if (now.hour < 12) now.toLocalDate().minusDays(1) else now.toLocalDate()

    /** 오늘 밤 '지금 잘게요'를 눌렀는지 */
    fun sleptTonight(): Boolean = p.getString("sleptKey", "") == nightKey().toString()

    fun markSlept() {
        val key = nightKey().toString()
        p.edit().putString("sleptKey", key).apply()
        val logs = nightLogs()
        val o = logs.optJSONObject(key) ?: JSONObject()
        o.put("pressAt", LocalDateTime.now().withNano(0).toString())
        logs.put(key, o)
        p.edit().putString("nightLogs", logs.toString()).apply()
    }

    // ---------- 밤별 기록 ----------
    private fun nightLogs(): JSONObject = JSONObject(p.getString("nightLogs", "{}")!!)

    fun addBedCheck(c: BedCheck) {
        val key = nightKey().toString()
        val logs = nightLogs()
        val o = logs.optJSONObject(key) ?: JSONObject()
        val arr = o.optJSONArray("checks") ?: JSONArray()
        arr.put(JSONObject().put("at", c.at).put("doing", c.doing).put("eval", c.eval).put("decision", c.decision))
        o.put("checks", arr)
        logs.put(key, o)
        p.edit().putString("nightLogs", logs.toString()).apply()
    }

    /** 그 밤에 '조금 더 할게요'를 고른 횟수 */
    fun laterCount(key: LocalDate = nightKey()): Int = bedChecks(key).count { it.decision == "조금 더 할게요" }

    /** 다음 알림까지 간격. 한 밤에 '조금 더'를 2번 이상 고르면 5분으로 줄인다 */
    fun nextRepeatMinutes(): Int = if (laterCount() >= 2) minOf(5, repeatMinutes) else repeatMinutes

    /** 취침 점검 화면에 보여 줄 내 W. 잠과 관련된 W를 먼저, 없으면 가장 최근 W */
    fun sleepWant(): String? {
        val rs = records().filter { it.want.isNotBlank() }
        val words = listOf("잠", "자고", "자기", "자는", "일찍 자", "일어나", "아침", "수면", "기상", "피곤")
        return (rs.firstOrNull { r -> words.any { it in r.want } } ?: rs.firstOrNull())?.want
    }

    /** 그 밤에 '지금 잘게요'를 누른 시각 */
    fun pressAt(key: LocalDate): LocalDateTime? =
        nightLogs().optJSONObject(key.toString())?.optString("pressAt")
            ?.takeIf { it.isNotEmpty() }?.let { LocalDateTime.parse(it) }

    fun bedChecks(key: LocalDate): List<BedCheck> {
        val arr = nightLogs().optJSONObject(key.toString())?.optJSONArray("checks") ?: return emptyList()
        return List(arr.length()) {
            val o = arr.getJSONObject(it)
            BedCheck(o.optString("at"), o.optString("doing"), o.optString("eval"), o.optString("decision"))
        }
    }

    // ---------- 직접 입력한 수면 (워치 기록이 없을 때) ----------
    fun setManualSleep(key: LocalDate, start: LocalDateTime, end: LocalDateTime) {
        val o = JSONObject(p.getString("manualSleep", "{}")!!)
        o.put(key.toString(), JSONObject().put("start", start.toString()).put("end", end.toString()))
        p.edit().putString("manualSleep", o.toString()).apply()
    }

    fun manualSleep(key: LocalDate): Pair<LocalDateTime, LocalDateTime>? {
        val o = JSONObject(p.getString("manualSleep", "{}")!!).optJSONObject(key.toString()) ?: return null
        return LocalDateTime.parse(o.getString("start")) to LocalDateTime.parse(o.getString("end"))
    }

    // ---------- 삼성 헬스 파일에서 불러온 수면 ----------
    fun importedSleep(): List<Pair<java.time.Instant, java.time.Instant>> {
        val a = JSONArray(p.getString("importedSleep", "[]")!!)
        return List(a.length()) {
            val o = a.getJSONArray(it)
            java.time.Instant.ofEpochMilli(o.getLong(0)) to java.time.Instant.ofEpochMilli(o.getLong(1))
        }
    }

    /** 새로 더해진 개수를 돌려준다 */
    fun addImportedSleep(list: List<Pair<java.time.Instant, java.time.Instant>>): Int {
        val old = importedSleep().map { it.first.toEpochMilli() to it.second.toEpochMilli() }.toSet()
        val merged = old + list.map { it.first.toEpochMilli() to it.second.toEpochMilli() }
        val a = JSONArray()
        merged.sortedBy { it.first }.forEach { a.put(JSONArray().put(it.first).put(it.second)) }
        p.edit().putString("importedSleep", a.toString()).apply()
        return merged.size - old.size
    }

    // ---------- WDEP 기록 ----------
    fun records(): List<WdepRecord> {
        val a = JSONArray(p.getString("records", "[]")!!)
        return List(a.length()) { WdepRecord.from(a.getJSONObject(it)) }.sortedByDescending { it.id }
    }

    fun saveRecord(r: WdepRecord) {
        val list = records().filter { it.id != r.id } + r
        val a = JSONArray(); list.sortedBy { it.id }.forEach { a.put(it.toJson()) }
        p.edit().putString("records", a.toString()).apply()
    }

    fun deleteRecord(id: Long) {
        val a = JSONArray(); records().filter { it.id != id }.sortedBy { it.id }.forEach { a.put(it.toJson()) }
        p.edit().putString("records", a.toString()).apply()
    }

    // ---------- 쓰던 점검 (저장하기 전까지 임시로 보관) ----------
    var draft: JSONObject
        get() = runCatching { JSONObject(p.getString("draft", "{}")!!) }.getOrDefault(JSONObject())
        set(v) = p.edit().putString("draft", v.toString()).apply()

    fun clearDraft() = p.edit().remove("draft").apply()

    // ---------- 백업 파일 ----------
    /** 마지막으로 백업 파일을 만든 시각 (없으면 null) */
    var lastBackup: LocalDateTime?
        get() = p.getString("lastBackup", null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        set(v) = p.edit().putString("lastBackup", v?.toString()).apply()

    /** 이 앱에 저장된 모든 기록과 설정을 JSON 글로 만든다 */
    fun exportJson(): String {
        val data = JSONObject()
        p.all.forEach { (k, v) ->
            val item = when (v) {
                is String -> JSONObject().put("t", "s").put("v", v)
                is Int -> JSONObject().put("t", "i").put("v", v)
                is Long -> JSONObject().put("t", "l").put("v", v)
                is Boolean -> JSONObject().put("t", "b").put("v", v)
                is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                else -> null
            }
            if (item != null) data.put(k, item)
        }
        return JSONObject()
            .put("app", BACKUP_APP).put("backupVersion", 1)
            .put("exportedAt", LocalDateTime.now().withNano(0).toString())
            .put("data", data)
            .toString(2)
    }

    /** 백업 파일 내용으로 지금 저장된 것을 모두 바꾼다. 되살린 기록 수를 돌려준다. 형식이 틀리면 아무것도 바꾸지 않고 예외를 던진다. */
    fun importJson(text: String): Int {
        val o = JSONObject(text)
        require(o.optString("app") == BACKUP_APP) { "이 앱에서 만든 백업 파일이 아니에요" }
        val data = o.getJSONObject("data")
        // 먼저 전부 읽어 보고, 문제가 없을 때만 바꾼다
        val ops = mutableListOf<(SharedPreferences.Editor) -> Unit>()
        data.keys().forEach { k ->
            val x = data.getJSONObject(k)
            when (x.getString("t")) {
                "s" -> { val v = x.getString("v"); ops.add { e -> e.putString(k, v) } }
                "i" -> { val v = x.getInt("v"); ops.add { e -> e.putInt(k, v) } }
                "l" -> { val v = x.getLong("v"); ops.add { e -> e.putLong(k, v) } }
                "b" -> { val v = x.getBoolean("v"); ops.add { e -> e.putBoolean(k, v) } }
                "f" -> { val v = x.getDouble("v").toFloat(); ops.add { e -> e.putFloat(k, v) } }
                "set" -> { val v = x.getJSONArray("v").strings().toSet(); ops.add { e -> e.putStringSet(k, v) } }
                else -> throw IllegalArgumentException("알 수 없는 항목: $k")
            }
        }
        val e = p.edit().clear()
        ops.forEach { it(e) }
        e.commit()
        return records().size
    }

    companion object {
        const val BACKUP_APP = "com.sungwoo.wdep"
    }
}

/** JSON 배열을 글자 목록으로 바꾼다 (없으면 빈 목록) */
fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { getString(it) }
