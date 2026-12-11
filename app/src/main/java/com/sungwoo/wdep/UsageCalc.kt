package com.sungwoo.wdep

import org.json.JSONArray
import org.json.JSONObject

/** 폰 사용 기록 이벤트 하나 (시각은 밀리초) */
data class UEv(val at: Long, val type: Int, val pkg: String)

/** 한 앱을 화면에 띄워 둔 구간 (시각은 밀리초) */
data class USeg(val pkg: String, val start: Long, val end: Long)

/** 앱 이름과 사용한 분 */
data class AppMin(val label: String, val min: Int)

/** 하루 활동 기록 한 장 */
data class DaySummary(
    val date: String,              // 2026-12-11 (그날 오전 6시 ~ 다음 날 오전 6시)
    val totalMin: Int,             // 그동안 휴대폰 화면을 쓴 시간 (분)
    val hours: List<Int>,          // 24칸 (0 = 오전 6-7시 … 23 = 다음 날 오전 5-6시), 칸마다 쓴 분
    val hourTop: List<String>,     // 시간대마다 가장 오래 쓴 앱 ("" = 안 씀)
    val hourTopMin: List<Int>,     // 그 앱을 쓴 분
    val study: List<Int>,          // 칸마다 공부 앱(열품타 등)을 화면에 켜 둔 분
    val studyLabel: String,        // 공부 앱 이름 (예: 열품타)
    val top: List<AppMin>,         // 그날 많이 쓴 앱 (최대 10개)
    val bedBefore: Int,            // 그날 밤 목표 취침 시각 전 1시간 동안 쓴 분
    val bedAfter: Int,             // 목표 취침 시각부터 기상 시각까지 쓴 분
    val bedTop: List<AppMin>,      // 위 두 시간대에 많이 쓴 앱 (최대 3개)
) {
    fun toJson(): JSONObject = JSONObject()
        .put("date", date).put("total", totalMin)
        .put("hours", JSONArray(hours)).put("hourTop", JSONArray(hourTop)).put("hourTopMin", JSONArray(hourTopMin))
        .put("study", JSONArray(study)).put("studyLabel", studyLabel)
        .put("top", appsJson(top)).put("bedBefore", bedBefore).put("bedAfter", bedAfter)
        .put("bedTop", appsJson(bedTop))

    companion object {
        private fun appsJson(l: List<AppMin>) = JSONArray().also { a ->
            l.forEach { a.put(JSONObject().put("label", it.label).put("min", it.min)) }
        }
        private fun apps(a: JSONArray?): List<AppMin> = if (a == null) emptyList() else
            List(a.length()) { a.getJSONObject(it).let { o -> AppMin(o.optString("label"), o.optInt("min")) } }

        fun from(o: JSONObject): DaySummary {
            val h = o.optJSONArray("hours")
            val ht = o.optJSONArray("hourTop")
            val hm = o.optJSONArray("hourTopMin")
            val st = o.optJSONArray("study")
            return DaySummary(
                o.optString("date"), o.optInt("total"),
                List(24) { h?.optInt(it) ?: 0 },
                List(24) { ht?.optString(it, "") ?: "" },
                List(24) { hm?.optInt(it) ?: 0 },
                List(24) { st?.optInt(it) ?: 0 }, o.optString("studyLabel"),
                apps(o.optJSONArray("top")), o.optInt("bedBefore"), o.optInt("bedAfter"),
                apps(o.optJSONArray("bedTop")),
            )
        }
    }
}

/** 사용 기록 계산. 안드로이드 기능을 쓰지 않아서 컴퓨터에서 바로 시험할 수 있다. */
object UsageCalc {
    // UsageEvents.Event 의 종류 번호
    const val RESUMED = 1
    const val PAUSED = 2
    const val SCREEN_OFF = 16
    const val KEYGUARD_SHOWN = 17
    const val STOPPED = 23
    const val SHUTDOWN = 26

    private const val HOUR = 3_600_000L
    private const val MIN = 60_000L

    /** 이벤트를 '어떤 앱을 언제부터 언제까지 화면에 띄웠는지' 구간으로 바꾼다 */
    fun segments(events: List<UEv>, end: Long): List<USeg> {
        val out = mutableListOf<USeg>()
        var cur: String? = null
        var since = 0L
        fun close(t: Long) {
            val p = cur
            if (p != null && t > since) out += USeg(p, since, t)
            cur = null
        }
        for (e in events.sortedBy { it.at }) {
            if (e.at > end) break
            when (e.type) {
                RESUMED -> if (cur != e.pkg) { close(e.at); cur = e.pkg; since = e.at }
                PAUSED, STOPPED -> if (cur == e.pkg) close(e.at)
                SCREEN_OFF, KEYGUARD_SHOWN, SHUTDOWN -> close(e.at)
            }
        }
        close(end)
        return out
    }

    /** 구간을 [from, to) 안쪽만 남기고 자른다 */
    fun clip(segs: List<USeg>, from: Long, to: Long): List<USeg> = segs.mapNotNull { s ->
        val a = maxOf(s.start, from)
        val b = minOf(s.end, to)
        if (b > a) USeg(s.pkg, a, b) else null
    }

    /** 앱별 사용 시간 (밀리초) */
    fun totals(segs: List<USeg>): Map<String, Long> =
        segs.groupBy { it.pkg }.mapValues { (_, l) -> l.sumOf { it.end - it.start } }

    /** 시작 시각부터 1시간 칸 24개마다 앱별 사용 시간 (밀리초). 칸을 넘는 구간은 나눠서 센다 */
    fun byHour(segs: List<USeg>, dayStart: Long): List<Map<String, Long>> {
        val hours = List(24) { mutableMapOf<String, Long>() }
        for (s in segs) {
            var t = s.start
            while (t < s.end) {
                val h = ((t - dayStart) / HOUR).toInt()
                val hourEnd = dayStart + (h + 1) * HOUR
                val upTo = minOf(s.end, hourEnd)
                if (h in 0..23) hours[h].merge(s.pkg, upTo - t) { a, b -> a + b }
                t = upTo
            }
        }
        return hours
    }

    private fun topApps(m: Map<String, Long>, n: Int, label: (String) -> String): List<AppMin> =
        m.entries.sortedByDescending { it.value }
            .map { AppMin(label(it.key), (it.value / MIN).toInt()) }
            .filter { it.min > 0 }
            .take(n)

    /**
     * 하루 기록 한 장을 만든다.
     * day: 그날 오전 6시~다음 날 오전 6시로 자른 구간, before/after: 취침 전 1시간과 취침 시간 동안의 구간
     */
    fun summarize(
        date: String, day: List<USeg>, dayStart: Long,
        before: List<USeg>, after: List<USeg>,
        isStudy: (String) -> Boolean = { false }, label: (String) -> String,
    ): DaySummary {
        val hours = byHour(day, dayStart)
        val other = byHour(day.filter { !isStudy(it.pkg) }, dayStart)
        val studyHours = byHour(day.filter { isStudy(it.pkg) }, dayStart)
        val studyPkg = totals(day.filter { isStudy(it.pkg) }).maxByOrNull { it.value }?.key
        val bed = totals(before + after)
        return DaySummary(
            date = date,
            totalMin = (totals(day).values.sum() / MIN).toInt(),
            hours = hours.map { (it.values.sum() / MIN).toInt().coerceAtMost(60) },
            hourTop = other.map { m -> m.maxByOrNull { it.value }?.takeIf { it.value >= MIN }?.key?.let(label) ?: "" },
            hourTopMin = other.map { m -> ((m.values.maxOrNull() ?: 0L) / MIN).toInt() },
            study = studyHours.map { (it.values.sum() / MIN).toInt().coerceAtMost(60) },
            studyLabel = studyPkg?.let(label) ?: "",
            top = topApps(totals(day), 10, label),
            bedBefore = (totals(before).values.sum() / MIN).toInt(),
            bedAfter = (totals(after).values.sum() / MIN).toInt(),
            bedTop = topApps(bed, 3, label),
        )
    }

    /** 활동-기분기록지의 첫 칸 시각 (오전 6시) */
    const val SHEET_START_HOUR = 6

    /** 그 시각이 속한 기록지 날짜 (오전 6시 전이면 전날) */
    fun sheetDate(t: java.time.LocalDateTime): java.time.LocalDate =
        if (t.hour < SHEET_START_HOUR) t.toLocalDate().minusDays(1) else t.toLocalDate()

    /** 그 시각이 들어가는 시간 칸 번호 (0 = 오전 6-7시) */
    fun slotOf(t: java.time.LocalDateTime): Int = (t.hour - SHEET_START_HOUR + 24) % 24

    /** 칸 번호(0~23)를 기록지 시간 표시로: 0 → "오전 6-7", 6 → "오후 12-1", 18 → "오전 12-1" */
    fun slotLabel(slot: Int): String {
        val h = (SHEET_START_HOUR + slot) % 24
        fun twelve(x: Int) = if (x % 12 == 0) 12 else x % 12
        return "${if (h < 12) "오전" else "오후"} ${twelve(h)}-${twelve(h + 1)}"
    }

    /**
     * 폰 사용 기록으로 활동 칸을 자동으로 채울 글.
     * 공부 앱(열품타 등)을 켜 둔 시간은 "공부(열품타) 40분"으로 먼저 적고, 그 밖에 5분 넘게 쓴 앱을 붙인다.
     */
    fun autoText(day: DaySummary?, slot: Int, studyMin: Int = 0, studyName: String = "열품타"): String? {
        val parts = mutableListOf<String>()
        val st = maxOf(day?.study?.getOrElse(slot) { 0 } ?: 0, studyMin)
        if (st >= 1) parts += "공부(${day?.studyLabel?.ifEmpty { null } ?: studyName}) ${st}분"
        if (day != null) {
            val top = day.hourTop[slot]
            val tm = day.hourTopMin[slot]
            if (top.isNotEmpty() && tm >= 5) parts += "$top ${tm}분"
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    /** 공부 기록(알림으로 잡은 시간, 직접 넣은 시간)이 그 칸과 겹치는 분. 겹치는 기록은 한 번만 센다 */
    fun overlapMin(sessions: List<Seg>, date: java.time.LocalDate, slot: Int): Int {
        val from = date.atTime(SHEET_START_HOUR, 0).plusHours(slot.toLong())
        val to = from.plusHours(1)
        var total = 0L
        var covered = from
        for (s in sessions.sortedBy { it.start }) {
            val a = maxOf(s.start, covered)
            val b = minOf(s.end, to)
            if (b.isAfter(a)) { total += java.time.Duration.between(a, b).toMinutes(); covered = b }
        }
        return total.toInt()
    }

    /** 자동 글에 공부 기록이 들어 있는지 (칸 색을 다르게 칠할 때 씀) */
    fun hasStudy(text: String?): Boolean = text?.contains("공부(") == true

    /** "오후 11:20" 꼴 시각 */
    fun clock(t: java.time.LocalDateTime): String {
        val h = t.hour
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "${if (h < 12) "오전" else "오후"} $h12:%02d".format(t.minute)
    }

    /**
     * 워치 수면 기록으로 채울 글. 잠든 칸은 "오후 11:20에 잠 자기", 깬 칸은 "오전 7:10에 일어나기",
     * 그 사이 칸은 "잠 자기". 그 칸에 잠이 없으면 null
     */
    fun sleepText(sleeps: List<Seg>, date: java.time.LocalDate, slot: Int): String? {
        val from = date.atTime(SHEET_START_HOUR, 0).plusHours(slot.toLong())
        val to = from.plusHours(1)
        val parts = sleeps.sortedBy { it.start }.mapNotNull { s ->
            if (!s.end.isAfter(from) || !s.start.isBefore(to)) return@mapNotNull null
            val startsHere = !s.start.isBefore(from)
            val endsHere = !s.end.isAfter(to)
            when {
                startsHere && endsHere -> "${clock(s.start)}~${clock(s.end)} 잠 자기"
                startsHere -> "${clock(s.start)}에 잠 자기"
                endsHere -> "${clock(s.end)}에 일어나기"
                else -> "잠 자기"
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    /** 활동 칸에 자동으로 채울 글: 워치 수면 기록과 폰 사용 기록을 합친다 */
    fun autoFor(
        day: DaySummary?, sleeps: List<Seg>, date: java.time.LocalDate, slot: Int,
        studies: List<Seg> = emptyList(),
        move: MoveDay? = null,
    ): String? {
        val sleep = sleepText(sleeps, date, slot)
        val phone = autoText(day, slot, overlapMin(studies, date, slot))
        val base = when {
            sleep == null -> phone
            sleep == "잠 자기" || phone == null -> sleep
            sleep.endsWith("일어나기") -> "$sleep, $phone"
            else -> "$phone, $sleep"
        }
        // 워치로 한 운동은 맨 앞에
        val ex = MoveCalc.exerciseText(move, date, slot)
        return listOfNotNull(ex, base).joinToString(", ").ifBlank { null }
    }
}

