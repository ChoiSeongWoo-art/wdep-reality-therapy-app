package com.sungwoo.wdep

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** 워치 심박 (갤럭시 워치 → 삼성 헬스 → 헬스 커넥트) */
val HEART_PERMS = setOf(
    HealthPermission.getReadPermission(HeartRateRecord::class),
    HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
    HealthPermission.getReadPermission(RestingHeartRateRecord::class),
)

object HeartRepo {
    fun ready(granted: Set<String>?) =
        granted?.contains(HealthPermission.getReadPermission(HeartRateRecord::class)) == true

    /** 기록지 날들의 심박을 읽어 하루씩 묶는다. 읽은 것은 휴대폰 안에 남겨 둔다 */
    suspend fun load(ctx: Context, dates: List<LocalDate>): List<HeartDay> {
        if (dates.isEmpty()) return emptyList()
        val client = HealthConnectClient.getOrCreate(ctx)
        val zone = ZoneId.systemDefault()
        val first = dates.min().atTime(UsageCalc.SHEET_START_HOUR, 0)
        val from = first.atZone(zone).toInstant()
        val to = Instant.now()

        val samples = mutableListOf<Pair<LocalDateTime, Int>>()
        var token: String? = null
        do {
            val resp = client.readRecords(
                ReadRecordsRequest(HeartRateRecord::class, TimeRangeFilter.between(from, to), pageSize = 1000, pageToken = token)
            )
            resp.records.forEach { r ->
                r.samples.forEach { s -> samples += LocalDateTime.ofInstant(s.time, zone) to s.beatsPerMinute.toInt() }
            }
            token = resp.pageToken
        } while (token != null)

        // HRV와 안정 시 심박은 없을 수도 있고, 권한을 안 줬을 수도 있다
        val hrv = runCatching {
            val out = mutableListOf<Pair<LocalDateTime, Double>>()
            var t: String? = null
            do {
                val resp = client.readRecords(
                    ReadRecordsRequest(HeartRateVariabilityRmssdRecord::class, TimeRangeFilter.between(from, to), pageSize = 1000, pageToken = t)
                )
                resp.records.forEach { out += LocalDateTime.ofInstant(it.time, zone) to it.heartRateVariabilityMillis }
                t = resp.pageToken
            } while (t != null)
            out
        }.getOrDefault(emptyList())
        val resting = runCatching {
            client.readRecords(
                ReadRecordsRequest(
                    RestingHeartRateRecord::class,
                    TimeRangeFilter.between(first.minusDays(14).atZone(zone).toInstant(), to), pageSize = 1000,
                )
            ).records.map { it.beatsPerMinute.toInt() }
        }.getOrDefault(emptyList())

        val base = HeartCalc.baseline(resting, samples.map { it.second })
        val store = Store(ctx)
        return dates.mapNotNull { d -> HeartCalc.summarize(d, samples, hrv, base)?.also { store.saveHeart(it) } }
    }
}
