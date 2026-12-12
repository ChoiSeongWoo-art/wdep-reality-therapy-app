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

    // ---------- 스터디 플래너 ----------
    fun planBlocks(): List<PlanBlock> {
        val a = runCatching { JSONArray(p.getString("planBlocks", "[]")!!) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { runCatching { PlanBlock.from(a.getJSONObject(it)) }.getOrNull() }
    }

    fun planBlocks(date: LocalDate): List<PlanBlock> = planBlocks().filter { it.date == date }.sortedBy { it.from }

    /** 같은 id가 있으면 고치고, 없으면 더한다. 60일 지난 계획은 지운다 */
    fun savePlanBlock(b: PlanBlock) {
        val keep = LocalDate.now().minusDays(60)
        val a = JSONArray()
        (planBlocks().filter { it.id != b.id && it.date.isAfter(keep) } + b).sortedBy { it.from }.forEach { a.put(it.toJson()) }
        p.edit().putString("planBlocks", a.toString()).apply()
    }

    fun deletePlanBlock(id: Long) {
        val a = JSONArray()
        planBlocks().filter { it.id != id }.forEach { a.put(it.toJson()) }
        p.edit().putString("planBlocks", a.toString()).apply()
    }

    // ---------- 오늘 할 일 자동으로 짜기: 과목, 요일 시간, 캘린더 ----------
    fun subjects(): List<Subject> = Subject.listFrom(p.getString("subjects", "[]"))
    fun saveSubjects(l: List<Subject>) = p.edit().putString("subjects", Subject.listToJson(l)).apply()
    fun saveSubject(x: Subject) = saveSubjects(subjects().filter { it.id != x.id } + x)
    fun deleteSubject(id: Long) = saveSubjects(subjects().filter { it.id != id })

    fun weekSlots(): List<WeekSlot> = WeekSlot.listFrom(p.getString("weekSlots", "[]"))
    fun saveWeekSlots(l: List<WeekSlot>) = p.edit().putString("weekSlots", WeekSlot.listToJson(l.sortedWith(compareBy({ it.day }, { it.start })))).apply()

    /** 캘린더 일정을 피해서 짤지 */
    var calendarOn: Boolean
        get() = p.getBoolean("calendarOn", false)
        set(v) = p.edit().putBoolean("calendarOn", v).apply()

    /** 마지막으로 자동으로 짠 날 */
    var autoPlanned: String
        get() = p.getString("autoPlanned", "") ?: ""
        set(v) = p.edit().putString("autoPlanned", v).apply()

    /** 끝난 칸의 양을 과목 진도에 더한다 */
    fun settlePlans(now: LocalDateTime) {
        val (changed, subs) = AutoPlan.settle(planBlocks().filter { it.date.isAfter(now.toLocalDate().minusDays(3)) }, studyAll(now), now, subjects())
        if (changed.isEmpty()) return
        changed.forEach(::savePlanBlock)
        saveSubjects(subs)
    }

    /** 오늘 할 일을 짠다. 이미 지난 칸과 직접 넣은 칸은 그대로 두고, 아직 안 한 자동 칸만 새로 짠다 */
    fun makeToday(now: LocalDateTime, events: List<CalEvent>): AutoPlan.Result {
        val date = now.toLocalDate()
        settlePlans(now)
        val keep = planBlocks(date).filter { !it.auto || !now.isBefore(it.from) }
        planBlocks(date).filter { it.auto && now.isBefore(it.from) }.forEach { deletePlanBlock(it.id) }
        val busy = events + keep.map { CalEvent(it.label, it.from, it.to) }
        val r = AutoPlan.make(date, subjects(), weekSlots(), busy, now, System.currentTimeMillis())
        r.blocks.forEach(::savePlanBlock)
        autoPlanned = date.toString()
        return r
    }

    // ---------- 지난 얘기: 정령이 한 말 ----------
    fun spiritLog(): List<SpokenLine> = SpokenLine.listFrom(p.getString("spiritLog", "[]"))
    fun logSpoken(l: SpokenLine) {
        val cur = spiritLog()
        val next = StageCalc.log(cur, l)
        if (next !== cur) p.edit().putString("spiritLog", SpokenLine.listToJson(next)).apply()
    }

    // ---------- 밥 사진: 끼니때 정령이 사진 보내라고 한다 ----------
    var mealAsk: Boolean
        get() = p.getBoolean("mealAsk", true)
        set(v) = p.edit().putBoolean("mealAsk", v).apply()

    // ---------- 인지행동치료: 행동 실험과 각본 다시 쓰기 ----------
    fun experiments(): List<Experiment> = Experiment.listFrom(p.getString("experiments", "[]"))

    fun saveExperiment(e: Experiment) {
        val l = (experiments().filter { it.id != e.id } + e).sortedBy { it.id }.takeLast(120)
        p.edit().putString("experiments", Experiment.listToJson(l)).apply()
    }

    fun deleteExperiment(id: Long) {
        p.edit().putString("experiments", Experiment.listToJson(experiments().filter { it.id != id })).apply()
    }

    /** 일주일 숙제 (하나만, 끝나면 다음 걸로 바뀜) */
    var homework: Homework?
        get() = Homework.from(p.getString("homework", null))
        set(v) = p.edit().putString("homework", v?.toJson()?.toString()).apply()

    /** 지금 잡는 습관 하나 (습관 하나 잡기) */
    var focus: Focus?
        get() = Focus.from(p.getString("focus", null))
        set(v) = p.edit().putString("focus", v?.toJson()?.toString()).apply()

    var script: Script
        get() = Script.from(p.getString("script", "{}"))
        set(v) = p.edit().putString("script", v.toJson().toString()).apply()

    // ---------- 정령 말투: 오빠가 '이건 아니야'를 누르고 고쳐 쓴 말 ----------
    fun voiceFixes(): List<VoiceFix> {
        val a = runCatching { JSONArray(p.getString("voiceFixes", "[]")!!) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { runCatching { VoiceFix.from(a.getJSONObject(it)) }.getOrNull() }
    }

    fun addVoiceFix(say: Say, mine: String) {
        val f = VoiceFix(say.key, say.text, mine.trim(), Voice.template(mine, say.vars), LocalDateTime.now().withNano(0).toString())
        val a = JSONArray()
        (voiceFixes() + f).takeLast(200).forEach { a.put(it.toJson()) }
        p.edit().putString("voiceFixes", a.toString()).apply()
    }

    fun deleteVoiceFix(at: String) {
        val a = JSONArray()
        voiceFixes().filter { it.at != at }.forEach { a.put(it.toJson()) }
        p.edit().putString("voiceFixes", a.toString()).apply()
    }

    // ---------- 드니스: 알림 문지기, 저녁 마무리, 처벌·강화, 주간 수업, 숨은 분석 ----------
    /** 드니스가 먼저 부르는 알림 전체 켜기·끄기 (끄면 바로 멈춤) */
    var alertsOn: Boolean
        get() = p.getBoolean("alertsOn", true)
        set(v) = p.edit().putBoolean("alertsOn", v).apply()

    /** 하루에 부를 수 있는 최대 횟수 (1~5) */
    var alertMax: Int
        get() = p.getInt("alertMax", Denis.DEFAULT_MAX)
        set(v) = p.edit().putInt("alertMax", v.coerceIn(1, 5)).apply()

    fun alertSent(): List<LocalDateTime> =
        runCatching { JSONArray(p.getString("alertSent", "[]")!!) }.getOrDefault(JSONArray()).strings()
            .mapNotNull { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    fun mayAlert(now: LocalDateTime = LocalDateTime.now()): Boolean {
        val today = UsageCalc.sheetDate(now)
        return Denis.mayAlert(alertsOn, alertMax, alertSent(), now, eveningDone, today)
    }

    fun markAlert(now: LocalDateTime = LocalDateTime.now()) {
        val keep = now.minusDays(3)
        val a = JSONArray()
        (alertSent() + now.withNano(0)).filter { it.isAfter(keep) }.forEach { a.put(it.toString()) }
        p.edit().putString("alertSent", a.toString()).apply()
    }

    /** 저녁 기록을 끝낸 기록지 날 (그날은 더 안 부름) */
    var eveningDone: LocalDate?
        get() = date("eveningDone")
        set(v) = setDate("eveningDone", v)

    /** 처벌 알림을 한 날 (하루 한 번만) */
    var punishDate: LocalDate?
        get() = date("punishDate")
        set(v) = setDate("punishDate", v)

    /** 자기 비난 말에 반대 기록을 고른 날 */
    var factDate: LocalDate?
        get() = date("factDate")
        set(v) = setDate("factDate", v)

    /** 2주 기분 낮음 안내를 보인 날 (일주일에 한 번만) */
    var lowShown: LocalDate?
        get() = date("lowShown")
        set(v) = setDate("lowShown", v)

    /** 3일 연속 지켜서 받은 덤을 쓴 날 */
    var bonusUsed: LocalDate?
        get() = date("bonusUsed")
        set(v) = setDate("bonusUsed", v)

    var lessons: List<Denis.Lesson>
        get() = Denis.Lesson.listFrom(p.getString("lessons", "[]"))
        set(v) = p.edit().putString("lessons", Denis.Lesson.listToJson(v)).apply()

    var insights: List<Denis.Shown>
        get() = Denis.Shown.listFrom(p.getString("insights", "[]"))
        set(v) = p.edit().putString("insights", Denis.Shown.listToJson(v)).apply()

    private fun date(k: String): LocalDate? = p.getString(k, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    private fun setDate(k: String, v: LocalDate?) =
        if (v == null) p.edit().remove(k).apply() else p.edit().putString(k, v.toString()).apply()

    /** 최근 며칠의 기분 숫자 (기록지 날 → 칸 → 1~10) */
    fun moodScores(today: LocalDate, days: Int = 42): Map<LocalDate, Map<Int, Int>> =
        (0 until days).map { today.minusDays(it.toLong()) }.associateWith { d ->
            moodDay(d).filterValues { it.score in 1..10 }.mapValues { it.value.score }
        }.filterValues { it.isNotEmpty() }

    /** 기분 숫자를 누르거나 글을 쓴 날 */
    fun recordDays(today: LocalDate): Int {
        val moods = moodScores(today, 60).keys
        val notes = notes().map { UsageCalc.sheetDate(it.time) }.toSet()
        return Denis.recordDays(moods, notes)
    }

    /** 숨은 분석에 쓰는 기록 */
    fun denisData(today: LocalDate): Denis.Data {
        val days = (0 until 42).map { today.minusDays(it.toLong()) }
        val sleep = sleepCache
        val sleepMin = days.associateWith { d ->
            // 그날 아침(전날 저녁 6시 ~ 그날 오후 2시)에 끝난 잠
            val from = d.minusDays(1).atTime(18, 0); val to = d.atTime(14, 0)
            sleep.filter { it.end.isAfter(from) && !it.end.isAfter(to) }.sumOf { java.time.Duration.between(it.start, it.end).toMinutes().toInt() }
        }.filterValues { it > 0 }
        val phone = days.mapNotNull { d -> usage(d)?.let { d to it.totalMin } }.toMap()
        val f = focus
        return Denis.Data(moodScores(today), sleepMin, phone, f?.kept ?: emptySet(), f?.broke ?: emptySet())
    }

    /** '맨날'이라는 말과 다른 최근 기록: 공부, 지킨 날, 기분 높은 칸, 많이 걸은 날 */
    fun goodRecords(now: LocalDateTime = LocalDateTime.now()): List<Denis.Good> {
        val today = UsageCalc.sheetDate(now)
        val out = mutableListOf<Denis.Good>()
        for (i in 1..7) {
            val d = today.minusDays(i.toLong())
            val study = studyAll(now).filter { UsageCalc.sheetDate(it.start) == d }
                .sumOf { java.time.Duration.between(it.start, it.end).toMinutes().toInt() } + (dailyStudy(d) ?: 0)
            if (study >= 20) out += Denis.Good(d, "공부 ${HabitCalc.minText(study)}")
            if (focus?.kept?.contains(d) == true) out += Denis.Good(d, "계획 지킴")
            val steps = move(d)?.steps?.sum() ?: 0
            if (steps >= 6000) out += Denis.Good(d, "${steps / 1000}천 걸음")
            moodDay(d).entries.filter { it.value.score >= 7 }.maxByOrNull { it.value.score }?.let { e ->
                val act = e.value.act.take(10)
                out += Denis.Good(d, if (act.isNotBlank()) "$act 기분 ${e.value.score}점" else "기분 ${e.value.score}점")
            }
        }
        return out.distinctBy { it.date to it.text }
    }

    // ---------- 키우는 정령 ----------
    var spiritName: String
        get() = (p.getString("spiritName", Denis.NAME) ?: Denis.NAME).let { if (it == "물방울") Denis.NAME else it }
        set(v) = p.edit().putString("spiritName", v.trim().ifEmpty { Denis.NAME }).apply()

    /** 마지막으로 정령 화면을 봤을 때의 힘 (늘었으면 정령이 반긴다) */
    var spiritSeen: Int
        get() = p.getInt("spiritSeen", -1)
        set(v) = p.edit().putInt("spiritSeen", v).apply()

    /** 날마다 정령이 받은 힘. 원래 기록은 60일이 지나면 지워지므로 따로 남겨 두고, 줄어들지 않게 한다 */
    fun spiritLedger(): Map<String, Int> {
        val o = runCatching { JSONObject(p.getString("spiritLedger", "{}")!!) }.getOrDefault(JSONObject())
        return o.keys().asSequence().associateWith { o.optInt(it) }
    }

    fun mergeSpiritLedger(points: Map<String, Int>) {
        val o = runCatching { JSONObject(p.getString("spiritLedger", "{}")!!) }.getOrDefault(JSONObject())
        points.forEach { (k, v) -> if (v > o.optInt(k, 0)) o.put(k, v) }
        p.edit().putString("spiritLedger", o.toString()).apply()
    }

    // ---------- 폰을 오래 쓰는 상황 알림과 훈습 ----------
    /** 습관 상황에서 문구 띄우기 */
    var habitNudge: Boolean
        get() = p.getBoolean("habitNudge", true)
        set(v) = p.edit().putBoolean("habitNudge", v).apply()

    /** 문구에서 부를 이름 */
    var callName: String
        get() = p.getString("callName", "성우") ?: "성우"
        set(v) = p.edit().putString("callName", v.trim()).apply()

    var lastNudgeAt: Long
        get() = p.getLong("lastNudgeAt", 0L)
        set(v) = p.edit().putLong("lastNudgeAt", v).apply()

    /** 문구를 띄운 기록 (분석에 씀). 60일만 남김 */
    fun addNudge(at: LocalDateTime, app: String, min: Int, habit: Boolean) {
        val a = runCatching { JSONArray(p.getString("nudges", "[]")!!) }.getOrDefault(JSONArray())
        val keep = LocalDateTime.now().minusDays(60)
        val out = JSONArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (runCatching { LocalDateTime.parse(o.getString("at")).isAfter(keep) }.getOrDefault(false)) out.put(o)
        }
        out.put(JSONObject().put("at", at.withNano(0).toString()).put("app", app).put("min", min).put("habit", habit))
        p.edit().putString("nudges", out.toString()).apply()
    }

    fun nudges(date: LocalDate): List<JSONObject> {
        val a = runCatching { JSONArray(p.getString("nudges", "[]")!!) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            .filter { o -> runCatching { UsageCalc.sheetDate(LocalDateTime.parse(o.getString("at"))) == date }.getOrDefault(false) }
    }

    /** 훈습: 그 상황을 알아차린 횟수와 다르게 해 본(멈춘) 횟수, 날마다 */
    fun addWorkThrough(noticed: Boolean, changed: Boolean = false, date: LocalDate = Usage.sheetToday()) {
        val all = runCatching { JSONObject(p.getString("workThrough", "{}")!!) }.getOrDefault(JSONObject())
        val o = all.optJSONObject(date.toString()) ?: JSONObject()
        if (noticed) o.put("noticed", o.optInt("noticed") + 1)
        if (changed) o.put("changed", o.optInt("changed") + 1)
        all.put(date.toString(), o)
        p.edit().putString("workThrough", all.toString()).apply()
    }

    /** (알아차림, 멈춤) */
    fun workThrough(date: LocalDate): Pair<Int, Int> {
        val o = runCatching { JSONObject(p.getString("workThrough", "{}")!!) }.getOrDefault(JSONObject()).optJSONObject(date.toString())
        return (o?.optInt("noticed") ?: 0) to (o?.optInt("changed") ?: 0)
    }

    /** '지금 잘게요'를 누른 마지막 밤 (워치에 알려 줌) */
    val sleptKey: String get() = p.getString("sleptKey", "") ?: ""

    /** 워치 앱이 깔려 있는지 (워치 앱이 한 번이라도 인사를 보냈는지) */
    var watchSeen: Boolean
        get() = p.getBoolean("watchSeen", false)
        set(v) = p.edit().putBoolean("watchSeen", v).apply()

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

    // ---------- 활동 기록 (폰 사용 시간, 휴대폰 안에만 저장) ----------
    private fun usageAll(): JSONObject = runCatching { JSONObject(p.getString("usage", "{}")!!) }.getOrDefault(JSONObject())

    fun usage(date: LocalDate): DaySummary? =
        usageAll().optJSONObject(date.toString())?.let { runCatching { DaySummary.from(it) }.getOrNull() }

    fun saveUsage(s: DaySummary) {
        val all = usageAll()
        all.put(s.date, s.toJson())
        // 60일보다 오래된 기록은 지운다
        val cut = LocalDate.now().minusDays(60).toString()
        all.keys().asSequence().toList().filter { it < cut }.forEach { all.remove(it) }
        p.edit().putString("usage", all.toString()).apply()
    }

    /** 설정에서 고른 공부 앱. 한 번도 고르지 않았으면 null (그때는 열품타를 이름으로 찾음) */
    var studyApps: Set<String>?
        get() = if (p.contains("studyApps")) p.getStringSet("studyApps", emptySet()) else null
        set(v) = if (v == null) p.edit().remove("studyApps").apply() else p.edit().putStringSet("studyApps", v).apply()

    // ---------- 공부 시간 (기록지에서 직접 넣은 시작·끝 시각). 휴대폰 안에만 저장 ----------
    fun studySessions(): List<Seg> {
        val a = runCatching { JSONArray(p.getString("studySessions", "[]")!!) }.getOrDefault(JSONArray())
        return List(a.length()) { i ->
            val o = a.getJSONObject(i)
            Seg(LocalDateTime.parse(o.getString("start")), LocalDateTime.parse(o.getString("end")))
        }
    }

    fun addStudySession(start: LocalDateTime, end: LocalDateTime) {
        if (!end.isAfter(start)) return
        val keep = LocalDateTime.now().minusDays(60)
        val a = JSONArray()
        (studySessions() + Seg(start.withNano(0), end.withNano(0))).filter { it.end.isAfter(keep) }
            .sortedBy { it.start }
            .forEach { a.put(JSONObject().put("start", it.start.toString()).put("end", it.end.toString())) }
        p.edit().putString("studySessions", a.toString()).apply()
    }

    fun removeStudySession(s: Seg) {
        val a = JSONArray()
        studySessions().filter { it != s }
            .forEach { a.put(JSONObject().put("start", it.start.toString()).put("end", it.end.toString())) }
        p.edit().putString("studySessions", a.toString()).apply()
    }

    /** 지금 진행 중인 공부의 시작 시각 ('공부 시작' 버튼). key = "manual" */
    fun studyOpen(key: String): LocalDateTime? =
        p.getString("studyOpen_$key", null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    fun setStudyOpen(key: String, t: LocalDateTime?) {
        if (t == null) p.edit().remove("studyOpen_$key").apply()
        else p.edit().putString("studyOpen_$key", t.withNano(0).toString()).apply()
    }

    /** 끝난 공부 + 지금 진행 중인 공부(지금까지) */
    fun studyAll(now: LocalDateTime = LocalDateTime.now()): List<Seg> =
        studySessions() + listOf("manual").mapNotNull { k -> studyOpen(k)?.takeIf { now.isAfter(it) }?.let { Seg(it, now) } }

    /** 그날 하루 공부 시간을 분으로 직접 적은 값 (시각을 모를 때). 없으면 null */
    fun dailyStudy(date: LocalDate): Int? {
        val o = runCatching { JSONObject(p.getString("dailyStudy", "{}")!!) }.getOrDefault(JSONObject())
        return if (o.has(date.toString())) o.optInt(date.toString()) else null
    }

    fun setDailyStudy(date: LocalDate, min: Int?) {
        val o = runCatching { JSONObject(p.getString("dailyStudy", "{}")!!) }.getOrDefault(JSONObject())
        if (min == null) o.remove(date.toString()) else o.put(date.toString(), min)
        p.edit().putString("dailyStudy", o.toString()).apply()
    }

    // ---------- 활동-기분기록지 (칸마다 직접 적은 활동과 기분) ----------
    private fun moodAll(): JSONObject = runCatching { JSONObject(p.getString("moodLog", "{}")!!) }.getOrDefault(JSONObject())

    fun moodDay(date: LocalDate): Map<Int, SlotEntry> {
        val o = moodAll().optJSONObject(date.toString()) ?: return emptyMap()
        return o.keys().asSequence().mapNotNull { k ->
            val e = o.optJSONObject(k) ?: return@mapNotNull null
            k.toIntOrNull()?.let { it to SlotEntry(e.optString("act"), e.optString("mood"), e.optInt("level", -1), e.optString("place"), e.optInt("score", -1)) }
        }.toMap()
    }

    /** 칸 하나를 저장한다. 활동과 기분이 모두 비면 그 칸을 지운다 (활동은 다시 자동으로 채워짐) */
    fun saveSlot(date: LocalDate, slot: Int, e: SlotEntry) {
        val all = moodAll()
        val day = all.optJSONObject(date.toString()) ?: JSONObject()
        if (e.isEmpty()) day.remove(slot.toString())
        else day.put(
            slot.toString(),
            JSONObject().put("act", e.act.trim()).put("mood", e.mood.trim()).put("level", e.level).put("place", e.place.trim()).put("score", e.score)
        )
        if (day.length() == 0) all.remove(date.toString()) else all.put(date.toString(), day)
        p.edit().putString("moodLog", all.toString()).apply()
    }

    // ---------- '기록하기' 메모 (그 순간의 상황과 감정). 사진과 위치 이름도 휴대폰 안에만 저장 ----------
    fun notes(): List<Note> {
        val a = runCatching { JSONArray(p.getString("notes", "[]")!!) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { runCatching { Note.from(a.getJSONObject(it)) }.getOrNull() }
    }

    /** 그 기록지 날(오전 6시 ~ 다음 날 오전 6시)의 메모, 시각 순서 */
    fun notes(date: LocalDate): List<Note> =
        notes().filter { UsageCalc.sheetDate(it.time) == date }.sortedBy { it.time }

    /** 같은 id가 있으면 고치고, 없으면 더한다 */
    fun saveNote(n: Note) {
        val a = JSONArray()
        (notes().filter { it.id != n.id } + n).sortedBy { it.time }.forEach { a.put(it.toJson()) }
        p.edit().putString("notes", a.toString()).apply()
    }

    fun deleteNote(id: Long) {
        val a = JSONArray()
        notes().filter { it.id != id }.forEach { a.put(it.toJson()) }
        p.edit().putString("notes", a.toString()).apply()
    }

    // ---------- 워치 심박 (칸마다 평균·최고, HRV). 휴대폰 안에 남겨 두고 드라이브 파일에도 씀 ----------
    private fun heartAll(): JSONObject = runCatching { JSONObject(p.getString("heart", "{}")!!) }.getOrDefault(JSONObject())

    fun heart(date: LocalDate): HeartDay? =
        heartAll().optJSONObject(date.toString())?.let { runCatching { HeartDay.from(it) }.getOrNull() }

    fun saveHeart(h: HeartDay) {
        val all = heartAll()
        all.put(h.date, h.toJson())
        val cut = LocalDate.now().minusDays(60).toString()
        all.keys().asSequence().toList().filter { it < cut }.forEach { all.remove(it) }
        p.edit().putString("heart", all.toString()).apply()
    }

    // ---------- 걸음 수·워치 운동 (칸마다). 휴대폰 안에 남겨 둠 ----------
    private fun moveAll(): JSONObject = runCatching { JSONObject(p.getString("move", "{}")!!) }.getOrDefault(JSONObject())

    fun move(date: LocalDate): MoveDay? =
        moveAll().optJSONObject(date.toString())?.let { runCatching { MoveDay.from(it) }.getOrNull() }

    fun saveMove(m: MoveDay) {
        val all = moveAll()
        all.put(m.date, m.toJson())
        val cut = LocalDate.now().minusDays(60).toString()
        all.keys().asSequence().toList().filter { it < cut }.forEach { all.remove(it) }
        p.edit().putString("move", all.toString()).apply()
    }

    // ---------- 위치 기록 (정확한 좌표는 휴대폰 안에만. 기록지·드라이브에는 장소 이름만) ----------
    var placeEnabled: Boolean
        get() = p.getBoolean("placeEnabled", false)
        set(v) = p.edit().putBoolean("placeEnabled", v).apply()

    fun placePoints(): List<PlacePoint> {
        val a = runCatching { JSONArray(p.getString("placePoints", "[]")!!) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { i ->
            runCatching {
                val o = a.getJSONObject(i)
                PlacePoint(LocalDateTime.parse(o.getString("t")), o.getDouble("lat"), o.getDouble("lon"), o.optString("area"))
            }.getOrNull()
        }
    }

    fun savePlacePoints(points: List<PlacePoint>) {
        val keep = LocalDateTime.now().minusDays(60)
        val a = JSONArray()
        points.filter { it.time.isAfter(keep) }.sortedBy { it.time }.distinctBy { it.time to (it.lat to it.lon) }.forEach {
            a.put(JSONObject().put("t", it.time.withNano(0).toString()).put("lat", it.lat).put("lon", it.lon).put("area", it.area))
        }
        p.edit().putString("placePoints", a.toString()).apply()
    }

    @Synchronized
    fun addPlacePoints(more: List<PlacePoint>) = savePlacePoints(placePoints() + more)

    fun namedPlaces(): List<NamedPlace> {
        val a = runCatching { JSONArray(p.getString("namedPlaces", "[]")!!) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { i ->
            runCatching { val o = a.getJSONObject(i); NamedPlace(o.getString("name"), o.getDouble("lat"), o.getDouble("lon")) }.getOrNull()
        }
    }

    fun saveNamedPlaces(list: List<NamedPlace>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("name", it.name).put("lat", it.lat).put("lon", it.lon)) }
        p.edit().putString("namedPlaces", a.toString()).apply()
    }

    /** 좌표 → 동네 이름 (약 200m 칸으로 묶어 한 번 찾은 이름은 다시 찾지 않음) */
    fun areaCache(key: String): String? = p.getString("area_$key", null)
    fun setAreaCache(key: String, name: String) = p.edit().putString("area_$key", name).apply()

    // ---------- 분석 배경 자료: 내 심리검사, 내 생애사 (민감한 정보. 휴대폰 안에 두고, 드라이브를 켠 경우에만 올림) ----------
    fun docs(): List<BgDoc> {
        val a = runCatching { JSONArray(p.getString("bgDocs", "[]")!!) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { runCatching { BgDoc.from(a.getJSONObject(it)) }.getOrNull() }
    }

    @Synchronized
    fun saveDoc(d: BgDoc) {
        val a = JSONArray()
        (docs().filter { it.id != d.id } + d).sortedBy { it.id }.forEach { a.put(it.toJson()) }
        p.edit().putString("bgDocs", a.toString()).apply()
    }

    /** 지우면 드라이브에 올린 파일도 다음 올리기 때 지운다 */
    @Synchronized
    fun deleteDoc(id: Long) {
        val gone = docs().firstOrNull { it.id == id } ?: return
        driveTrash = driveTrash + gone.driveIds
        val a = JSONArray()
        docs().filter { it.id != id }.forEach { a.put(it.toJson()) }
        p.edit().putString("bgDocs", a.toString()).apply()
    }

    /** 드라이브에서 지울 파일 id */
    var driveTrash: List<String>
        get() = runCatching { JSONArray(p.getString("driveTrash", "[]")!!) }.getOrNull().strings()
        set(v) = p.edit().putString("driveTrash", JSONArray(v.distinct()).toString()).apply()

    fun driveFolder(key: String): String? = p.getString("driveFolder_$key", null)
    fun setDriveFolder(key: String, id: String?) =
        if (id == null) p.edit().remove("driveFolder_$key").apply() else p.edit().putString("driveFolder_$key", id).apply()

    // ---------- 구글 드라이브로 매일 기록 보내기 ----------
    var driveEnabled: Boolean
        get() = p.getBoolean("driveEnabled", false)
        set(v) = p.edit().putBoolean("driveEnabled", v).apply()
    var driveStatus: String
        get() = p.getString("driveStatus", "") ?: ""
        set(v) = p.edit().putString("driveStatus", v).apply()
    /** 마지막으로 올린 기록지 날짜 */
    var driveLastDate: LocalDate?
        get() = p.getString("driveLastDate", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        set(v) = if (v == null) p.edit().remove("driveLastDate").apply() else p.edit().putString("driveLastDate", v.toString()).apply()
    var driveFolderId: String?
        get() = p.getString("driveFolderId", null)
        set(v) = if (v == null) p.edit().remove("driveFolderId").apply() else p.edit().putString("driveFolderId", v).apply()

    /** 화면에서 읽은 수면 기록을 남겨 둔다 (밤에 몰래 올릴 때 헬스 커넥트를 못 읽으면 이것을 씀) */
    var sleepCache: List<Seg>
        get() {
            val a = runCatching { JSONArray(p.getString("sleepCache", "[]")!!) }.getOrDefault(JSONArray())
            return (0 until a.length()).mapNotNull { i ->
                runCatching {
                    val o = a.getJSONObject(i)
                    Seg(LocalDateTime.parse(o.getString("start")), LocalDateTime.parse(o.getString("end")))
                }.getOrNull()
            }
        }
        set(v) {
            val a = JSONArray()
            v.forEach { a.put(JSONObject().put("start", it.start.withNano(0).toString()).put("end", it.end.withNano(0).toString())) }
            p.edit().putString("sleepCache", a.toString()).apply()
        }

    /** 주간 검토 답 (weekKey = 그 주 월요일 날짜) */
    fun review(weekKey: LocalDate): List<String> {
        val a = runCatching { JSONObject(p.getString("weekReview", "{}")!!) }.getOrDefault(JSONObject())
            .optJSONArray(weekKey.toString())
        return List(REVIEW_QUESTIONS.size) { a?.optString(it, "") ?: "" }
    }

    fun saveReview(weekKey: LocalDate, answers: List<String>) {
        val o = runCatching { JSONObject(p.getString("weekReview", "{}")!!) }.getOrDefault(JSONObject())
        o.put(weekKey.toString(), JSONArray(answers))
        p.edit().putString("weekReview", o.toString()).apply()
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

/** 기록지 한 칸. act가 비어 있으면 폰 사용 기록으로 자동으로 채운다. level -1 = 강도 안 적음 */
data class SlotEntry(
    val act: String,
    val mood: String,
    val level: Int,
    val place: String = "",   // 직접 고친 장소 ("" = 자동)
    val score: Int = -1,      // 그 시간 기분 점수 1~10 (높을수록 좋음). -1 = 안 누름
) {
    fun isEmpty() = act.isBlank() && mood.isBlank() && place.isBlank() && score !in 1..10
}

/**
 * '기록하기'로 남긴 그 순간의 글. 저장하면 그 시각의 시간 칸에 들어간다.
 * 감정·생각·관계로 나누는 건 AI가 하므로 사용자는 글만 자유롭게 쓴다.
 * place = 동네 이름 (좌표는 저장하지 않음), photo = 앱 안에 복사해 둔 사진 파일 이름 ("" = 없음)
 */
data class Note(
    val id: Long,
    val time: LocalDateTime,
    val text: String,
    val place: String = "",
    val photo: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("time", time.withNano(0).toString()).put("text", text)
        .put("place", place).put("photo", photo)

    companion object {
        fun from(o: JSONObject) = Note(
            o.getLong("id"), LocalDateTime.parse(o.getString("time")), o.optString("text"),
            o.optString("place"), o.optString("photo"),
        )
    }
}

/** 워크북 '지난주 활동기록지 검토' 질문 */
val REVIEW_QUESTIONS = listOf(
    "일상 활동을 기록해 보니 어땠나요?",
    "기록하면서 어려운 점은 무엇이었나요? 어떻게 하면 더 쉽게 적을 수 있을까요?",
    "이번 주에 기분을 나아지게 한 활동은 무엇이었나요?",
)

/** 기분 칸에서 고를 수 있는 감정 단어 (직접 적어도 됨) */
val FEELINGS = listOf("편안한", "즐거운", "뿌듯한", "설레는", "지루한", "피곤한", "불안한", "막막한", "우울한", "짜증나는", "외로운", "후회되는")

