package com.sungwoo.wdep

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * 하루 기록지를 글 한 편으로 만든다. 구글 드라이브에 올리는 파일과 'Claude에게 보내기'가 같은 글을 쓴다.
 * 감정·생각·관계로 나누는 구조화와 분석은 AI가 하므로, 여기서는 시간 순서대로 있는 그대로만 적는다.
 * 사진과 위치 좌표는 넣지 않는다 (위치는 동네 이름만).
 */
object Record {
    fun fileName(date: LocalDate) = "WDEP-활동기록-$date.txt"

    private fun dayName(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)

    private fun indent(text: String) = text.trim().lines().joinToString("\n    ")

    fun dayText(
        date: LocalDate,
        entries: Map<Int, SlotEntry>,
        usage: DaySummary?,
        sleeps: List<Seg>,
        studies: List<Seg>,
        dailyStudy: Int?,
        notes: List<Note>,
        heart: HeartDay? = null,
        move: MoveDay? = null,
        points: List<PlacePoint> = emptyList(),
        named: List<NamedPlace> = emptyList(),
    ): String = buildString {
        appendLine("WDEP 활동-기분기록지 $date (${dayName(date)})")
        appendLine("기록지 하루: 오전 6시부터 다음 날 오전 6시까지")
        if (usage != null) {
            append("폰 사용: 모두 ${durText(usage.totalMin.toLong())}")
            append(". 목표 취침 시각 뒤 ${durText(usage.bedAfter.toLong())}")
            usage.bedTop.firstOrNull()?.let { append(" (취침 시각 앞뒤로 가장 많이 쓴 앱: ${it.label})") }
            appendLine()
        } else {
            appendLine("폰 사용: 기록 없음")
        }
        val studyTotal = (0 until 24).sumOf { maxOf(usage?.study?.getOrElse(it) { 0 } ?: 0, UsageCalc.overlapMin(studies, date, it)) }
        when {
            dailyStudy != null -> appendLine("공부: 하루 ${durText(dailyStudy.toLong())} (직접 적은 하루 공부 시간)")
            studyTotal > 0 -> appendLine("공부: 모두 ${durText(studyTotal.toLong())}")
            else -> appendLine("공부: 기록 없음")
        }
        if (heart != null) {
            appendLine(
                "심박: 갤럭시 워치 기록 (칸마다 평균/최고 bpm). 삼성 헬스 스트레스 점수는 헬스 커넥트로 넘어오지 않아서, " +
                    "'스트레스 대신'에는 HRV가 있으면 HRV를, 없으면 평소 안정 심박" +
                    (if (heart.baseline > 0) "(${heart.baseline})" else "") +
                    "보다 ${HeartCalc.HIGH_BY} 넘게 높았던 시간을 적었어요. 운동해도 높아져요."
            )
        } else {
            appendLine("심박: 기록 없음")
        }
        if (move != null) {
            appendLine("걸음: 모두 ${move.steps.sum()}걸음 (워치)")
            if (move.exercises.isNotEmpty()) appendLine("워치 운동: " + move.exercises.joinToString(", ") { "${it.name} ${durText(it.minutes)}" })
        }
        appendLine("장소: 정확한 위치 대신 이름 붙인 곳이나 동네 이름만 적었어요.")
        appendLine()
        appendLine("[시간 순서]")

        val bySlot = notes.groupBy { UsageCalc.slotOf(it.time) }
        var wrote = 0
        for (slot in 0 until 24) {
            val e = entries[slot]
            val own = e?.act?.takeIf { it.isNotBlank() }
            val auto = UsageCalc.autoFor(usage, sleeps, date, slot, studies, move)
            val mood = e?.mood?.takeIf { it.isNotBlank() }?.let { if (e.level in 0..10) "$it(${e.level})" else it }
            val phone = usage?.hours?.getOrElse(slot) { 0 } ?: 0
            val study = maxOf(usage?.study?.getOrElse(slot) { 0 } ?: 0, UsageCalc.overlapMin(studies, date, slot))
            val slept = UsageCalc.sleepText(sleeps, date, slot) != null
            val slotNotes = bySlot[slot].orEmpty().sortedBy { it.time }
            val hr = HeartCalc.heartText(heart, slot)
            val stress = HeartCalc.stressText(heart, slot)
            val stepN = move?.steps?.getOrElse(slot) { 0 } ?: 0
            val ownPlace = e?.place?.takeIf { it.isNotBlank() }
            val place = ownPlace ?: MoveCalc.placeFor(points, named, date, slot, move, usage?.hours?.getOrElse(slot) { 0 })
            if (own == null && auto == null && mood == null && slotNotes.isEmpty() && hr == null && stepN == 0 && place == null) continue

            wrote++
            appendLine()
            appendLine("${UsageCalc.slotLabel(slot)}시")
            when {
                own != null -> appendLine("- 활동: $own (직접 적음)")
                auto != null -> appendLine("- 활동: $auto (자동)")
            }
            if (place != null) appendLine("- 장소: $place" + if (ownPlace != null) " (직접 적음)" else "")
            if (mood != null) appendLine("- 기분(강도): $mood")
            val autos = buildList {
                if (phone > 0) add("폰 사용 ${phone}분")
                if (slept) add("수면")
                if (study > 0) add("공부 ${study}분")
            }
            if (autos.isNotEmpty()) appendLine("- 자동 기록: ${autos.joinToString(", ")}")
            if (stepN > 0) appendLine("- 걸음: $stepN")
            if (hr != null) appendLine("- 심박(평균/최고): $hr")
            if (stress != null) appendLine("- 스트레스 대신: $stress")
            slotNotes.forEach { n ->
                val where = if (n.place.isNotBlank()) ", ${n.place}" else ""
                appendLine("- 내가 쓴 글 (${UsageCalc.clock(n.time)}$where):")
                appendLine("    ${indent(n.text)}")
            }
        }
        if (wrote == 0) {
            appendLine()
            appendLine("(이날은 적은 것이 없어요)")
        }
    }.trimEnd() + "\n"

    /** Claude 앱으로 보낼 때 글 앞에 붙이는 부탁 */
    fun askText(day: String): String = buildString {
        appendLine("아래는 내 하루 활동-기분기록지야. '내가 쓴 글'은 내가 그때 자유롭게 쓴 거고, '자동'은 폰 사용·워치 수면·공부 기록으로 채운 거야.")
        appendLine("1. 내가 쓴 글을 시간 순서대로 상황, 감정(강도 짐작), 그때 든 생각, 누구와 무슨 일로 나눠서 정리해 줘.")
        appendLine("2. 방어기제, 인지(자동적 사고, 핵심 신념), 애착과 관계 면에서 보이는 것을 가설로 말해 줘. 가설마다 근거가 된 시각을 같이 말해 줘.")
        appendLine("3. 진단이나 성격처럼 말하지 말고, 기록에 없는 건 추측이라고 밝혀 줘.")
        appendLine("4. 내가 스스로 확인해 볼 질문을 2~3개 해 줘.")
        appendLine()
        append(day)
    }
}
