package com.sungwoo.wdep

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.LocationManager
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.coroutines.resume

/** 동네 이름 찾기. 좌표 → "서울특별시 관악구 신림동"처럼 동네까지만 */
object Places {
    fun granted(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun fineGranted(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun backgroundGranted(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** 지금 위치 (좌표). 못 찾으면 null */
    @SuppressLint("MissingPermission")
    fun current(ctx: Context, done: (Double, Double) -> Unit, fail: () -> Unit) {
        val lm = ctx.getSystemService(LocationManager::class.java)
        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> { fail(); return }
        }
        try {
            lm.getCurrentLocation(provider, null, ctx.mainExecutor) { loc ->
                val l = loc ?: runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
                if (l == null) fail() else done(l.latitude, l.longitude)
            }
        } catch (_: Exception) {
            fail()
        }
    }

    /** 기록하기 화면: 지금 있는 곳의 동네 이름 */
    fun lookup(ctx: Context, done: (String?) -> Unit) {
        current(ctx, { lat, lon -> name(ctx, lat, lon) { n -> done(n) } }, { done(null) })
    }

    private fun key(lat: Double, lon: Double) = "${Math.round(lat * 500)}_${Math.round(lon * 500)}"

    private fun name(ctx: Context, lat: Double, lon: Double, done: (String?) -> Unit) {
        val store = Store(ctx)
        store.areaCache(key(lat, lon))?.let { done(it); return }
        if (!Geocoder.isPresent()) { done(null); return }
        try {
            Geocoder(ctx, Locale.KOREA).getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                override fun onGeocode(list: MutableList<Address>) {
                    val n = list.firstOrNull()?.let { short(it) }
                    if (n != null) store.setAreaCache(key(lat, lon), n)
                    ctx.mainExecutor.execute { done(n) }
                }

                override fun onError(message: String?) {
                    ctx.mainExecutor.execute { done(null) }
                }
            })
        } catch (_: Exception) {
            done(null)
        }
    }

    /** 기다려서 동네 이름을 받는다 (최대 8초) */
    suspend fun area(ctx: Context, lat: Double, lon: Double): String? = withTimeoutOrNull(8000) {
        suspendCancellableCoroutine { cont -> name(ctx, lat, lon) { if (cont.isActive) cont.resume(it) } }
    }

    private fun short(a: Address): String? =
        listOfNotNull(a.locality ?: a.adminArea, a.subLocality, a.thoroughfare)
            .filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { null }

    /** 동네 이름이 아직 없는 위치 기록에 이름을 채운다 */
    suspend fun fillAreas(ctx: Context, max: Int = 40) {
        val store = Store(ctx)
        val pts = store.placePoints()
        val todo = pts.filter { it.area.isBlank() }.takeLast(max)
        if (todo.isEmpty()) return
        val named = todo.associateWith { area(ctx, it.lat, it.lon) ?: "" }
        store.savePlacePoints(store.placePoints().map { p -> named[p]?.takeIf { it.isNotBlank() }?.let { p.copy(area = it) } ?: p })
    }
}

/**
 * 위치 기록. 배터리를 아끼려고 15분쯤마다, 150m 넘게 옮겼을 때만 받는다 (구글 위치 서비스).
 * 정확한 좌표는 휴대폰 안에만 두고, 기록지와 드라이브 파일에는 장소 이름만 쓴다.
 */
object PlaceTracker {
    private fun intent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 71, Intent(ctx, LocationReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    @SuppressLint("MissingPermission")
    fun start(ctx: Context): Boolean {
        if (!Places.granted(ctx)) return false
        val req = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 15 * 60_000L)
            .setMinUpdateIntervalMillis(5 * 60_000L)
            .setMinUpdateDistanceMeters(150f)
            .build()
        return runCatching {
            LocationServices.getFusedLocationProviderClient(ctx).requestLocationUpdates(req, intent(ctx))
            true
        }.getOrDefault(false)
    }

    fun stop(ctx: Context) {
        runCatching { LocationServices.getFusedLocationProviderClient(ctx).removeLocationUpdates(intent(ctx)) }
    }

    /** 앱을 열 때와 휴대폰을 켤 때 다시 건다 */
    fun ensure(ctx: Context) {
        if (Store(ctx).placeEnabled) start(ctx)
    }
}

class LocationReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val res = LocationResult.extractResult(intent) ?: return
        val zone = ZoneId.systemDefault()
        val pts = res.locations.map {
            PlacePoint(LocalDateTime.ofInstant(Instant.ofEpochMilli(it.time), zone), it.latitude, it.longitude)
        }
        if (pts.isNotEmpty()) Store(ctx).addPlacePoints(pts)
    }
}
