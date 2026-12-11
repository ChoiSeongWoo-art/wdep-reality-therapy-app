package com.sungwoo.wdep

import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 워치로 한 운동 한 번 (삼성 헬스 → 헬스 커넥트). kcal·avgHr 0 = 기록 없음, place = 경로 시작 동네 */
data class Exercise(
    val start: LocalDateTime,
    val end: LocalDateTime,
    val name: String,
    val kcal: Int = 0,
    val avgHr: Int = 0,
    val place: String = "",
) {
    val minutes: Long get() = Duration.between(start, end).toMinutes()

    fun toJson(): JSONObject = JSONObject()
        .put("start", start.withNano(0).toString()).put("end", end.withNano(0).toString())
        .put("name", name).put("kcal", kcal).put("avgHr", avgHr).put("place", place)

    companion object {
        fun from(o: JSONObject) = Exercise(
            LocalDateTime.parse(o.getString("start")), LocalDateTime.parse(o.getString("end")),
            o.optString("name"), o.optInt("kcal"), o.optInt("avgHr"), o.optString("place"),
        )
    }
}

/** 기록지 하루의 걸음 수(칸마다)와 운동 */
data class MoveDay(val date: String, val steps: List<Int>, val exercises: List<Exercise>) {
    fun toJson(): JSONObject = JSONObject()
        .put("date", date).put("steps", JSONArray(steps))
        .put("ex", JSONArray().also { a -> exercises.forEach { a.put(it.toJson()) } })

    companion object {
        fun from(o: JSONObject): MoveDay {
            val s = o.optJSONArray("steps")
            val e = o.optJSONArray("ex")
            return MoveDay(
                o.getString("date"),
                List(24) { s?.optInt(it, 0) ?: 0 },
                if (e == null) emptyList() else (0 until e.length()).map { Exercise.from(e.getJSONObject(it)) },
            )
        }
    }
}

/** 휴대폰이 기록한 위치 한 점. area = 동네 이름 (나중에 채움) */
data class PlacePoint(val time: LocalDateTime, val lat: Double, val lon: Double, val area: String = "")

/** 사용자가 이름을 붙인 장소 (예: 집, 도서관) */
data class NamedPlace(val name: String, val lat: Double, val lon: Double)

object MoveCalc {
    /** 이름 붙인 장소로 볼 거리 (미터) */
    const val NEAR_M = 150.0

    fun steps(date: LocalDate, records: List<Pair<LocalDateTime, Int>>): List<Int> {
        val from = date.atTime(UsageCalc.SHEET_START_HOUR, 0)
        val to = from.plusDays(1)
        val out = IntArray(24)
        records.filter { !it.first.isBefore(from) && it.first.isBefore(to) }
            .forEach { out[UsageCalc.slotOf(it.first)] += it.second }
        return out.toList()
    }

    fun exercisesOf(date: LocalDate, all: List<Exercise>): List<Exercise> {
        val from = date.atTime(UsageCalc.SHEET_START_HOUR, 0)
        val to = from.plusDays(1)
        return all.filter { it.end.isAfter(from) && it.start.isBefore(to) }.sortedBy { it.start }
    }

    /**
     * 활동 칸에 넣을 운동 글. 시작한 칸에는 "웨이트 트레이닝 50분 (평균 심박 112, 320kcal, 보라매동)",
     * 이어지는 칸에는 "웨이트 트레이닝 계속"
     */
    fun exerciseText(day: MoveDay?, date: LocalDate, slot: Int): String? {
        if (day == null) return null
        val from = date.atTime(UsageCalc.SHEET_START_HOUR, 0).plusHours(slot.toLong())
        val to = from.plusHours(1)
        val parts = day.exercises.filter { it.end.isAfter(from) && it.start.isBefore(to) }.map { e ->
            if (!e.start.isBefore(from)) {
                val extra = listOfNotNull(
                    e.avgHr.takeIf { it > 0 }?.let { "평균 심박 $it" },
                    e.kcal.takeIf { it > 0 }?.let { "${it}kcal" },
                    e.place.ifBlank { null },
                )
                "${e.name} ${durText(e.minutes)}" + if (extra.isEmpty()) "" else " (${extra.joinToString(", ")})"
            } else "${e.name} 계속"
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    /** 이름 붙인 곳 가까이면 그 이름, 아니면 동네 이름 */
    fun label(p: PlacePoint, named: List<NamedPlace>): String {
        val near = named.map { it to distance(p.lat, p.lon, it.lat, it.lon) }
            .filter { it.second <= NEAR_M }.minByOrNull { it.second }?.first
        return near?.name ?: p.area.ifBlank { "이름 모르는 곳" }
    }

    /**
     * 그 칸에 머문 곳들. 칸이 시작할 때 있던 곳(그 전 12시간 안의 마지막 기록)과 칸 안에서 옮긴 곳을 차례로.
     * 같은 곳이 이어지면 한 번만 쓴다.
     */
    fun slotPlaces(points: List<PlacePoint>, named: List<NamedPlace>, date: LocalDate, slot: Int): List<String> {
        val from = date.atTime(UsageCalc.SHEET_START_HOUR, 0).plusHours(slot.toLong())
        val to = from.plusHours(1)
        val sorted = points.sortedBy { it.time }
        val before = sorted.lastOrNull { it.time.isBefore(from) && it.time.isAfter(from.minusHours(12)) }
        val inside = sorted.filter { !it.time.isBefore(from) && it.time.isBefore(to) }
        val labels = (listOfNotNull(before) + inside).map { label(it, named) }
        return labels.fold(mutableListOf()) { acc, l -> if (acc.lastOrNull() != l) acc += l; acc }
    }

    fun placeText(points: List<PlacePoint>, named: List<NamedPlace>, date: LocalDate, slot: Int): String? =
        slotPlaces(points, named, date, slot).takeIf { it.isNotEmpty() }?.joinToString(" → ")

    /** 폰이 가만히 있는데 워치 걸음이 이만큼 넘게 쌓이면 폰 없이 나간 것으로 본다 (1시간 칸) */
    const val AWAY_STEPS = 500
    const val AWAY = "폰 없이 외출 (장소 모름)"

    /**
     * 그 칸의 장소. 워치 운동 경로가 있으면 그 장소, 폰은 안 쓰고 안 움직였는데 워치 걸음이 많으면 '폰 없이 외출',
     * 그 밖에는 폰 위치 기록. phoneMin = 그 칸 폰 사용 분 (사용 기록이 없으면 null)
     */
    fun placeFor(
        points: List<PlacePoint>, named: List<NamedPlace>, date: LocalDate, slot: Int,
        move: MoveDay?, phoneMin: Int?,
    ): String? {
        val from = date.atTime(UsageCalc.SHEET_START_HOUR, 0).plusHours(slot.toLong())
        val to = from.plusHours(1)
        move?.exercises?.firstOrNull { it.end.isAfter(from) && it.start.isBefore(to) && it.place.isNotBlank() }
            ?.let { return it.place }
        val moved = points.any { !it.time.isBefore(from) && it.time.isBefore(to) }
        val steps = move?.steps?.getOrElse(slot) { 0 } ?: 0
        if (steps >= AWAY_STEPS && phoneMin == 0 && !moved) return AWAY
        return placeText(points, named, date, slot)
    }
}
