package com.sungwoo.wdep

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

val SLEEP_PERMS = setOf(HealthPermission.getReadPermission(SleepSessionRecord::class))
const val SAMSUNG_HEALTH = "com.sec.android.app.shealth"
const val IMPORTED = "file:samsung-health"

/** 수면 한 조각 */
data class Seg(val start: LocalDateTime, val end: LocalDateTime) {
    val minutes: Long get() = Duration.between(start, end).toMinutes()
}

/** 헬스 커넥트에서 읽은 원본 기록 한 건 (어느 앱이 넣었는지 포함) */
data class RawSleep(val start: LocalDateTime, val end: LocalDateTime, val origin: String)

data class NightSleep(
    val key: LocalDate,          // 잠자리에 든 날 (그날 밤)
    val main: List<Seg>,         // 본 수면. 중간에 깨서 나뉜 조각도 모두 포함
    val naps: List<Seg>,         // 본 수면과 3시간 넘게 떨어진 수면(낮잠 등)
    val source: String,          // "헬스", "직접", ""
    val origins: List<String>,   // 기록을 넣은 앱 패키지
    val pressAt: LocalDateTime?, // '지금 잘게요' 누른 시각
    val laterCount: Int,         // '조금 더 할게요' 고른 횟수
) {
    val start: LocalDateTime? get() = main.minOfOrNull { it.start }
    val end: LocalDateTime? get() = main.maxOfOrNull { it.end }
    /** 잠든 시각부터 깬 시각까지. 수면 중 깬 시간은 빼지 않는다 */
    val minutes: Long? get() = if (start != null && end != null) Duration.between(start, end).toMinutes() else null
}

data class SleepData(val nights: List<NightSleep>, val raw: List<RawSleep>, val error: String?)

enum class HcState { UNAVAILABLE, NEEDS_UPDATE, NO_PERMISSION, READY }

/** 목표 취침 시각을 그 밤 기준 날짜·시각으로 (0~11시는 다음 날) */
fun targetBed(key: LocalDate, bed: LocalTime): LocalDateTime =
    if (bed.hour < 12) key.plusDays(1).atTime(bed) else key.atTime(bed)

fun targetWake(key: LocalDate, wake: LocalTime): LocalDateTime =
    if (wake.hour < 18) key.plusDays(1).atTime(wake) else key.atTime(wake)

object SleepRepo {
    /** 같은 밤에서 이 시간보다 길게 떨어지면 낮잠 등 따로 잔 것으로 본다 */
    private const val SAME_NIGHT_GAP_MIN = 180L

    fun state(ctx: Context, granted: Set<String>?): HcState =
        when (HealthConnectClient.getSdkStatus(ctx)) {
            HealthConnectClient.SDK_UNAVAILABLE -> HcState.UNAVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HcState.NEEDS_UPDATE
            else -> if (granted != null && granted.containsAll(SLEEP_PERMS)) HcState.READY else HcState.NO_PERMISSION
        }

    suspend fun granted(ctx: Context): Set<String>? = try {
        if (HealthConnectClient.getSdkStatus(ctx) != HealthConnectClient.SDK_AVAILABLE) null
        else HealthConnectClient.getOrCreate(ctx).permissionController.getGrantedPermissions()
    } catch (_: Exception) { null }

    /** 최근 days일 밤의 수면. 헬스 커넥트 기록이 우선이고, 없는 밤은 직접 넣은 기록을 쓴다. */
    suspend fun load(ctx: Context, days: Int, useHealth: Boolean): SleepData {
        val store = Store(ctx)
        val zone = ZoneId.systemDefault()
        val lastKey = store.nightKey()
        val firstKey = lastKey.minusDays((days - 1).toLong())

        var error: String? = null
        var raw: List<RawSleep> = emptyList()
        val from = firstKey.atTime(12, 0).atZone(zone).toInstant()
        if (useHealth) {
            try {
                raw = readRaw(ctx, from, Instant.now(), zone)
            } catch (e: Exception) {
                error = "${e.javaClass.simpleName}: ${e.message ?: ""}"
            }
        }
        // 삼성 헬스 파일에서 불러온 기록도 같이 쓴다 (겹치면 하나로 합쳐짐)
        raw = raw + store.importedSleep().filter { it.second.isAfter(from) }.map {
            RawSleep(LocalDateTime.ofInstant(it.first, zone), LocalDateTime.ofInstant(it.second, zone), IMPORTED)
        }

        val nights = (0 until days).map { i ->
            val key = firstKey.plusDays(i.toLong())
            // 그 밤 = 그날 오후 6시 ~ 다음 날 오후 6시 사이에 시작한 수면
            val winStart = key.atTime(18, 0)
            val winEnd = winStart.plusDays(1)
            val inWin = raw.filter { !it.start.isBefore(winStart) && it.start.isBefore(winEnd) && it.end.isAfter(it.start) }
            val (main, naps) = splitBlocks(union(inWin.map { Seg(it.start, it.end) }))
            val manual = store.manualSleep(key)
            val useManual = main.isEmpty() && manual != null
            NightSleep(
                key = key,
                main = if (useManual) listOf(Seg(manual!!.first, manual.second)) else main,
                naps = if (useManual) emptyList() else naps,
                source = when { main.isNotEmpty() -> "헬스"; useManual -> "직접"; else -> "" },
                origins = inWin.map { it.origin }.distinct(),
                pressAt = store.pressAt(key),
                laterCount = store.bedChecks(key).count { it.decision == "조금 더 할게요" },
            )
        }
        return SleepData(nights, raw.sortedByDescending { it.start }, error)
    }

    /** 페이지가 나뉘어도 끝까지 읽는다 */
    private suspend fun readRaw(ctx: Context, from: Instant, to: Instant, zone: ZoneId): List<RawSleep> {
        val client = HealthConnectClient.getOrCreate(ctx)
        val out = mutableListOf<RawSleep>()
        var token: String? = null
        do {
            val resp = client.readRecords(
                ReadRecordsRequest(
                    SleepSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(from, to),
                    pageSize = 500,
                    pageToken = token,
                )
            )
            resp.records.forEach { r ->
                out += RawSleep(
                    LocalDateTime.ofInstant(r.startTime, zone),
                    LocalDateTime.ofInstant(r.endTime, zone),
                    r.metadata.dataOrigin.packageName,
                )
            }
            token = resp.pageToken
        } while (token != null)
        return out
    }

    /** 겹치는 기록(같은 잠을 두 앱이 넣은 경우 등)을 하나로 합친다 */
    fun union(segs: List<Seg>): List<Seg> {
        val out = mutableListOf<Seg>()
        for (s in segs.sortedBy { it.start }) {
            val last = out.lastOrNull()
            if (last != null && !s.start.isAfter(last.end)) {
                if (s.end.isAfter(last.end)) out[out.size - 1] = Seg(last.start, s.end)
            } else out += s
        }
        return out
    }

    /** 가까운 조각끼리 묶고, 가장 긴 묶음을 본 수면으로 고른다 */
    fun splitBlocks(segs: List<Seg>): Pair<List<Seg>, List<Seg>> {
        if (segs.isEmpty()) return emptyList<Seg>() to emptyList()
        val blocks = mutableListOf(mutableListOf(segs.first()))
        for (s in segs.drop(1)) {
            val cur = blocks.last()
            if (Duration.between(cur.last().end, s.start).toMinutes() <= SAME_NIGHT_GAP_MIN) cur += s
            else blocks += mutableListOf(s)
        }
        val main = blocks.maxBy { b -> b.sumOf { it.minutes } }
        return main.toList() to blocks.filter { it !== main }.flatten()
    }
}
