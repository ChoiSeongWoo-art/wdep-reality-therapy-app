package com.sungwoo.wdep

import java.time.LocalDateTime

/**
 * 정령이 글을 되받아칠 때 '월영동에서' 같은 동네 이름 대신 그때 뭘 하던 중이었는지로 말한다.
 * 운동 중, 오늘 할 일 시간, 이름 붙인 장소(집, 학교 등)와 앞뒤 이동으로 짐작하고, 모르겠으면 장소는 뺀다.
 */
data class SituationCtx(
    val points: List<PlacePoint> = emptyList(),
    val named: List<NamedPlace> = emptyList(),
    val plans: List<PlanBlock> = emptyList(),
    val exercises: List<Exercise> = emptyList(),
)

object Situation {
    private enum class Kind { HOME, SCHOOL, LIBRARY, CAFE, GYM, WORK }

    private fun kindOf(label: String): Kind? = when {
        Regex("집|자취|기숙사|본가").containsMatchIn(label) -> Kind.HOME
        Regex("학교|대학|캠퍼스|강의|학과|과방").containsMatchIn(label) -> Kind.SCHOOL
        "도서관" in label || "열람실" in label -> Kind.LIBRARY
        "카페" in label || "스터디" in label -> Kind.CAFE
        Regex("헬스|체육관|운동장|수영장|짐").containsMatchIn(label) -> Kind.GYM
        Regex("알바|회사|직장|일터").containsMatchIn(label) -> Kind.WORK
        else -> null
    }

    private fun at(t: LocalDateTime, c: SituationCtx, before: Long, after: Long): Kind? {
        val near = c.points.filter { !it.time.isBefore(t.minusMinutes(before)) && !it.time.isAfter(t.plusMinutes(after)) }
        return near.minByOrNull { kotlin.math.abs(java.time.Duration.between(it.time, t).toMinutes()) }
            ?.let { kindOf(MoveCalc.label(it, c.named)) }
    }

    /** 이전에 있던 곳 (3시간 안), 다음에 간 곳 (2시간 안) */
    private fun prev(t: LocalDateTime, c: SituationCtx) = c.points.filter { it.time.isBefore(t.minusMinutes(15)) && it.time.isAfter(t.minusHours(3)) }
        .sortedByDescending { it.time }.firstNotNullOfOrNull { kindOf(MoveCalc.label(it, c.named)) }
    private fun next(t: LocalDateTime, c: SituationCtx) = c.points.filter { it.time.isAfter(t.plusMinutes(5)) && it.time.isBefore(t.plusHours(2)) }
        .sortedBy { it.time }.firstNotNullOfOrNull { kindOf(MoveCalc.label(it, c.named)) }

    /** "하교하다가 ", "통계 공부 하다가 ", "집에서 " 처럼 뒤에 띄어쓰기까지 붙여서. 모르겠으면 "" */
    fun of(n: Note, c: SituationCtx?): String {
        val t = n.time
        if (c != null) {
            if (c.exercises.any { !t.isBefore(it.start) && !t.isAfter(it.end) }) return "운동하다가 "
            c.plans.firstOrNull { !t.isBefore(it.from) && t.isBefore(it.to) }?.let {
                return if (it.subject.isBlank()) "공부하다가 " else "${PlannerCalc.studyWord(it.subject)} 하다가 "
            }
        }
        val here = kindOf(n.place) ?: c?.let { at(t, it, 15, 15) }
        when (here) {
            Kind.HOME -> return "집에서 "
            Kind.SCHOOL -> return "학교에서 "
            Kind.LIBRARY -> return "도서관에서 "
            Kind.CAFE -> return "카페에서 "
            Kind.GYM -> return "운동 가서 "
            Kind.WORK -> return "알바 가서 "
            null -> {}
        }
        if (c == null) return ""
        // 어디 있었는지 몰라도 앞뒤로 어디 있었는지 알면 이동 중으로 본다
        val p = prev(t, c); val x = next(t, c)
        return when {
            p == Kind.SCHOOL && x == Kind.HOME -> "하교하다가 "
            p == Kind.SCHOOL -> "수업 끝나고 나와서 "
            x == Kind.HOME -> "집에 오는 길에 "
            p == Kind.HOME && x == Kind.SCHOOL -> "학교 가는 길에 "
            x == Kind.SCHOOL -> "학교 가는 길에 "
            p == Kind.HOME -> "밖에 나와서 "
            else -> ""
        }
    }

    /**
     * 그 시각에 뭘 하다가 그랬는지. 노트가 없는 시각(습관이 시작되는 칸)에 쓴다.
     * 다른 데 있다가 집에 막 왔으면 "집에 와서 ", 아니면 of()와 같은 말.
     */
    fun around(t: LocalDateTime, c: SituationCtx?): String {
        if (c == null) return ""
        if (at(t, c, 30, 10) == Kind.HOME) {
            val before = c.points.filter { it.time.isBefore(t.minusMinutes(10)) && it.time.isAfter(t.minusMinutes(100)) }
                .sortedByDescending { it.time }.firstNotNullOfOrNull { kindOf(MoveCalc.label(it, c.named)) }
            if (before != null && before != Kind.HOME) return "집에 와서 "
        }
        return of(Note(0, t, ""), c)
    }

    /** 버릇이 한 장소에서만 나올 때 쓰는 말. 동네 이름은 안 쓴다. */
    fun placeWhen(place: String): String? = when (kindOf(place)) {
        Kind.HOME -> "집에만 있으면"
        Kind.SCHOOL -> "학교에만 가면"
        Kind.LIBRARY -> "도서관에만 가면"
        Kind.CAFE -> "카페에만 가면"
        Kind.GYM -> "운동하러 가면"
        Kind.WORK -> "알바만 가면"
        null -> null
    }
}

/** 그날 앞뒤의 위치 기록, 이름 붙인 장소, 오늘 할 일, 운동 */
fun Store.situation(date: java.time.LocalDate): SituationCtx {
    val from = date.minusDays(1).atStartOfDay()
    val to = date.plusDays(2).atStartOfDay()
    return SituationCtx(
        placePoints().filter { it.time.isAfter(from) && it.time.isBefore(to) },
        namedPlaces(),
        planBlocks(date) + planBlocks(date.minusDays(1)),
        (move(date)?.exercises ?: emptyList()) + (move(date.minusDays(1))?.exercises ?: emptyList()),
    )
}
