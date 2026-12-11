package com.sungwoo.wdep

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.roundToInt

/**
 * 기록지 하루(오전 6시 ~ 다음 날 오전 6시)의 워치 심박. 칸마다 평균·최고 심박(bpm)과 심박 변이도(HRV, ms).
 * 0 = 기록 없음. baseline = 평소 안정 심박 (헬스 커넥트의 안정 시 심박, 없으면 최근 심박의 아래쪽 10%)
 */
data class HeartDay(
    val date: String,
    val avg: List<Int>,
    val max: List<Int>,
    val hrv: List<Int>,
    val baseline: Int,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("date", date).put("avg", JSONArray(avg)).put("max", JSONArray(max))
        .put("hrv", JSONArray(hrv)).put("baseline", baseline)

    companion object {
        private fun ints(a: JSONArray?) = List(24) { a?.optInt(it, 0) ?: 0 }
        fun from(o: JSONObject) = HeartDay(
            o.getString("date"), ints(o.optJSONArray("avg")), ints(o.optJSONArray("max")),
            ints(o.optJSONArray("hrv")), o.optInt("baseline", 0),
        )
    }
}

object HeartCalc {
    /** 평소 안정 심박보다 이만큼 넘게 높으면 '높았던 시간'으로 본다 */
    const val HIGH_BY = 20

    fun baseline(resting: List<Int>, all: List<Int>): Int = when {
        resting.isNotEmpty() -> resting.sorted()[resting.size / 2]
        all.size >= 30 -> all.sorted()[all.size / 10]
        else -> 0
    }

    fun summarize(
        date: LocalDate,
        samples: List<Pair<LocalDateTime, Int>>,
        hrv: List<Pair<LocalDateTime, Double>>,
        baseline: Int,
    ): HeartDay? {
        val from = date.atTime(UsageCalc.SHEET_START_HOUR, 0)
        val to = from.plusDays(1)
        fun inDay(t: LocalDateTime) = !t.isBefore(from) && t.isBefore(to)
        val hr = samples.filter { inDay(it.first) && it.second > 0 }.groupBy { UsageCalc.slotOf(it.first) }
        val hv = hrv.filter { inDay(it.first) && it.second > 0 }.groupBy { UsageCalc.slotOf(it.first) }
        if (hr.isEmpty() && hv.isEmpty()) return null
        return HeartDay(
            date.toString(),
            List(24) { s -> hr[s]?.map { it.second }?.average()?.roundToInt() ?: 0 },
            List(24) { s -> hr[s]?.maxOf { it.second } ?: 0 },
            List(24) { s -> hv[s]?.map { it.second }?.average()?.roundToInt() ?: 0 },
            baseline,
        )
    }

    /** "72/98" (평균/최고) */
    fun heartText(h: HeartDay?, slot: Int): String? =
        if (h == null || h.avg[slot] == 0) null else "${h.avg[slot]}/${h.max[slot]}"

    /**
     * 스트레스를 대신하는 값. 삼성 헬스 스트레스 점수는 헬스 커넥트로 넘어오지 않아서
     * HRV가 있으면 HRV를, 없으면 평소 안정 심박보다 많이 높았는지를 쓴다.
     */
    fun stressText(h: HeartDay?, slot: Int): String? {
        if (h == null) return null
        if (h.hrv[slot] > 0) return "HRV ${h.hrv[slot]}ms"
        val diff = h.avg[slot] - h.baseline
        return if (h.baseline > 0 && h.avg[slot] > 0 && diff >= HIGH_BY) "안정 심박보다 +$diff" else null
    }
}
