package com.sungwoo.wdep

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseRouteResult
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.StepsRecord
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

/** 걸음 수와 워치 운동 (운동 경로와 칼로리는 있으면) */
val MOVE_PERMS = setOf(
    HealthPermission.getReadPermission(StepsRecord::class),
    HealthPermission.getReadPermission(ExerciseSessionRecord::class),
    HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
    "android.permission.health.READ_EXERCISE_ROUTES",
)

/** 기록지 화면에서 한 번에 묻는 워치 권한 */
val WATCH_PERMS = HEART_PERMS + MOVE_PERMS

/** 이것들이 없으면 기록지에 '허용' 버튼을 보여 준다 */
val WATCH_CORE = setOf(
    HealthPermission.getReadPermission(HeartRateRecord::class),
    HealthPermission.getReadPermission(StepsRecord::class),
    HealthPermission.getReadPermission(ExerciseSessionRecord::class),
)

/** 삼성 헬스 운동 종류 → 한글 이름 */
fun exerciseName(type: Int): String = when (type) {
    ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "걷기"
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "달리기"
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "러닝머신"
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "자전거"
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "실내 자전거"
    ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "등산"
    ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "수영"
    ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "야외 수영"
    ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "웨이트 트레이닝"
    ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "웨이트 트레이닝"
    ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS -> "맨몸 운동"
    ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "요가"
    ExerciseSessionRecord.EXERCISE_TYPE_PILATES -> "필라테스"
    ExerciseSessionRecord.EXERCISE_TYPE_STRETCHING -> "스트레칭"
    ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING -> "계단 오르기"
    ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING_MACHINE -> "스텝밀"
    ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> "일립티컬"
    ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> "로잉 머신"
    ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "고강도 인터벌 운동"
    ExerciseSessionRecord.EXERCISE_TYPE_DANCING -> "춤"
    ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON -> "배드민턴"
    ExerciseSessionRecord.EXERCISE_TYPE_TENNIS -> "테니스"
    ExerciseSessionRecord.EXERCISE_TYPE_TABLE_TENNIS -> "탁구"
    ExerciseSessionRecord.EXERCISE_TYPE_SOCCER -> "축구"
    ExerciseSessionRecord.EXERCISE_TYPE_BASKETBALL -> "농구"
    ExerciseSessionRecord.EXERCISE_TYPE_BASEBALL -> "야구"
    ExerciseSessionRecord.EXERCISE_TYPE_GOLF -> "골프"
    ExerciseSessionRecord.EXERCISE_TYPE_MARTIAL_ARTS -> "무술"
    ExerciseSessionRecord.EXERCISE_TYPE_BOXING -> "복싱"
    ExerciseSessionRecord.EXERCISE_TYPE_SKIING -> "스키"
    ExerciseSessionRecord.EXERCISE_TYPE_SNOWBOARDING -> "스노보드"
    ExerciseSessionRecord.EXERCISE_TYPE_SKATING -> "스케이트"
    else -> "운동"
}

object HeartRepo {
    fun moveReady(granted: Set<String>?) =
        granted?.contains(HealthPermission.getReadPermission(StepsRecord::class)) == true ||
            granted?.contains(HealthPermission.getReadPermission(ExerciseSessionRecord::class)) == true

    fun ready(granted: Set<String>?) =
        granted?.contains(HealthPermission.getReadPermission(HeartRateRecord::class)) == true

    /** 심박이나 걸음·운동 중 하나라도 읽을 수 있으면 */
    fun anyReady(granted: Set<String>?) = ready(granted) || moveReady(granted)

    /** 기록지 날들의 심박을 읽어 하루씩 묶는다. 읽은 것은 휴대폰 안에 남겨 둔다 */
    suspend fun load(ctx: Context, dates: List<LocalDate>): List<HeartDay> {
        if (dates.isEmpty()) return emptyList()
        val client = HealthConnectClient.getOrCreate(ctx)
        val zone = ZoneId.systemDefault()
        val first = dates.min().atTime(UsageCalc.SHEET_START_HOUR, 0)
        val from = first.atZone(zone).toInstant()
        val to = Instant.now()

        // 심박 권한 없이 걸음·운동만 허용했을 수도 있다
        val samples = mutableListOf<Pair<LocalDateTime, Int>>()
        runCatching {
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
        }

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
        runCatching { loadMove(ctx, client, dates, from, to, zone, samples) }
        return dates.mapNotNull { d -> HeartCalc.summarize(d, samples, hrv, base)?.also { store.saveHeart(it) } }
    }

    /** 걸음 수와 워치 운동을 읽어 하루씩 남겨 둔다. 운동 경로가 있으면 위치 기록에도 넣는다 */
    private suspend fun loadMove(
        ctx: Context, client: HealthConnectClient, dates: List<LocalDate>,
        from: Instant, to: Instant, zone: ZoneId, hr: List<Pair<LocalDateTime, Int>>,
    ) {
        val steps = runCatching {
            val out = mutableListOf<Pair<LocalDateTime, Int>>()
            var t: String? = null
            do {
                val resp = client.readRecords(ReadRecordsRequest(StepsRecord::class, TimeRangeFilter.between(from, to), pageSize = 1000, pageToken = t))
                resp.records.forEach { out += LocalDateTime.ofInstant(it.startTime, zone) to it.count.toInt() }
                t = resp.pageToken
            } while (t != null)
            out
        }.getOrDefault(emptyList())

        val kcal = runCatching {
            val out = mutableListOf<Triple<LocalDateTime, LocalDateTime, Double>>()
            var t: String? = null
            do {
                val resp = client.readRecords(ReadRecordsRequest(ActiveCaloriesBurnedRecord::class, TimeRangeFilter.between(from, to), pageSize = 1000, pageToken = t))
                resp.records.forEach {
                    out += Triple(LocalDateTime.ofInstant(it.startTime, zone), LocalDateTime.ofInstant(it.endTime, zone), it.energy.inKilocalories)
                }
                t = resp.pageToken
            } while (t != null)
            out
        }.getOrDefault(emptyList())

        val routePoints = mutableListOf<PlacePoint>()
        val exercises = runCatching {
            val out = mutableListOf<Exercise>()
            var t: String? = null
            do {
                val resp = client.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, TimeRangeFilter.between(from, to), pageSize = 200, pageToken = t))
                for (r in resp.records) {
                    val s = LocalDateTime.ofInstant(r.startTime, zone)
                    val e = LocalDateTime.ofInstant(r.endTime, zone)
                    val inside = hr.filter { !it.first.isBefore(s) && it.first.isBefore(e) }.map { it.second }
                    val cal = kcal.filter { !it.first.isBefore(s) && !it.second.isAfter(e) }.sumOf { it.third }
                    var place = ""
                    val route = r.exerciseRouteResult
                    if (route is ExerciseRouteResult.Data) {
                        val pts = route.exerciseRoute.route
                        val first = pts.firstOrNull()
                        if (first != null) {
                            place = Places.area(ctx, first.latitude, first.longitude) ?: ""
                            // 경로의 처음·가운데·끝을 위치 기록에 넣는다 (폰을 두고 나가도 어디 있었는지 알 수 있게)
                            listOfNotNull(first, pts.getOrNull(pts.size / 2), pts.lastOrNull()).distinct().forEach {
                                routePoints += PlacePoint(LocalDateTime.ofInstant(it.time, zone), it.latitude, it.longitude)
                            }
                        }
                    }
                    out += Exercise(
                        s, e,
                        r.title?.takeIf { it.isNotBlank() } ?: exerciseName(r.exerciseType),
                        cal.toInt(),
                        if (inside.isEmpty()) 0 else inside.average().toInt(),
                        place,
                    )
                }
                t = resp.pageToken
            } while (t != null)
            out
        }.getOrDefault(emptyList())

        val store = Store(ctx)
        if (routePoints.isNotEmpty()) {
            val have = store.placePoints().map { it.time }.toSet()
            store.addPlacePoints(routePoints.filter { it.time !in have })
        }
        if (steps.isEmpty() && exercises.isEmpty()) return
        dates.forEach { d ->
            store.saveMove(MoveDay(d.toString(), MoveCalc.steps(d, steps), MoveCalc.exercisesOf(d, exercises)))
        }
    }
}
