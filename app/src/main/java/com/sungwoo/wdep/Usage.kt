package com.sungwoo.wdep

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.Settings
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 폰의 '사용 정보 접근' 기록을 읽어서 하루 활동 기록을 만든다.
 * 어떤 앱을 언제 얼마나 화면에 띄웠는지만 읽고, 앱 안의 내용은 읽지 않는다.
 * 만든 기록은 이 휴대폰 안(Store)에만 저장한다.
 */
object Usage {
    /** 안드로이드가 자세한 사용 기록을 며칠 동안만 남겨 두므로, 이만큼을 날마다 옮겨 담는다 */
    private const val KEEP_DAYS_FROM_PHONE = 7L

    fun hasAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    fun openSettings(ctx: Context) {
        val withPkg = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(withPkg)
        } catch (_: Exception) {
            ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun events(ctx: Context, from: Long, to: Long): List<UEv> {
        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        val it = usm.queryEvents(from, to) ?: return emptyList()
        val e = UsageEvents.Event()
        val out = mutableListOf<UEv>()
        while (it.hasNextEvent()) {
            it.getNextEvent(e)
            out += UEv(e.timeStamp, e.eventType, e.packageName ?: "")
        }
        return out
    }

    /** 홈 화면(런처)과 상태 표시줄은 '앱을 쓴 시간'에서 뺀다 */
    private fun ignored(ctx: Context): Set<String> {
        val home = ctx.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.ResolveInfoFlags.of(0)
        ).map { it.activityInfo.packageName }
        return home.toSet() + "com.android.systemui" + "android"
    }

    private val labels = mutableMapOf<String, String>()

    /** 이름으로 찾는 공부 앱 (설정에서 직접 고르기 전까지 씀) */
    private val STUDY_NAMES = listOf("열품타", "열정 품은 타이머", "열정품은타이머")

    /** 설치된 앱 가운데 이름에 '열품타'가 들어간 앱 */
    fun detectStudyApps(ctx: Context): Set<String> {
        val pm = ctx.packageManager
        return pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.ResolveInfoFlags.of(0)
        ).filter { ri -> val l = ri.loadLabel(pm).toString().replace(" ", ""); STUDY_NAMES.any { l.contains(it.replace(" ", "")) } }
            .map { it.activityInfo.packageName }.toSet()
    }

    /** 공부 시간으로 셀 앱. 설정에서 고른 게 있으면 그것, 없으면 이름으로 찾은 열품타 */
    fun studyApps(ctx: Context, store: Store): Set<String> =
        store.studyApps ?: detectStudyApps(ctx)

    fun labelOf(ctx: Context, pkg: String): String = label(ctx, pkg)

    /** 지난 [minutes]분 동안 그 앱을 화면에 띄워 둔 분 */
    fun recentMinutes(ctx: Context, pkg: String, minutes: Int): Int {
        val now = System.currentTimeMillis()
        val from = now - minutes * 60_000L
        val segs = UsageCalc.segments(events(ctx, from - 3 * 3_600_000L, now), now).filter { it.pkg == pkg }
        return (UsageCalc.clip(segs, from, now).sumOf { it.end - it.start } / 60_000L).toInt()
    }

    private fun label(ctx: Context, pkg: String): String = labels.getOrPut(pkg) {
        try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { pkg.substringAfterLast('.') }
    }

    private fun LocalDateTime.ms(z: ZoneId) = atZone(z).toInstant().toEpochMilli()

    /** 그날의 기록지 하루(오전 6시~다음 날 오전 6시) 기록 한 장과, 그날 밤 취침 시각 전후 사용을 계산한다 */
    fun summarize(ctx: Context, date: LocalDate, store: Store): DaySummary {
        val z = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val dayStart = date.atTime(UsageCalc.SHEET_START_HOUR, 0).ms(z)
        val dayEnd = date.plusDays(1).atTime(UsageCalc.SHEET_START_HOUR, 0).ms(z)
        val bed = targetBed(date, store.bedtime)
        var wake = targetWake(date, store.waketime)
        if (!wake.isAfter(bed)) wake = wake.plusDays(1)
        val bedMs = bed.ms(z)
        val wakeMs = wake.ms(z)
        val hour = Duration.ofHours(1).toMillis()

        val from = dayStart - 3 * hour
        val to = minOf(now, maxOf(dayEnd, wakeMs) + hour)
        if (to <= from) return UsageCalc.summarize(date.toString(), emptyList(), dayStart, emptyList(), emptyList()) { it }
        val skip = ignored(ctx)
        val study = studyApps(ctx, store)
        val segs = UsageCalc.segments(events(ctx, from, to), to).filter { it.pkg !in skip && it.pkg.isNotEmpty() }
        return UsageCalc.summarize(
            date.toString(),
            UsageCalc.clip(segs, dayStart, minOf(dayEnd, now)), dayStart,
            UsageCalc.clip(segs, bedMs - hour, minOf(bedMs, now)),
            UsageCalc.clip(segs, bedMs, minOf(wakeMs, now)),
            isStudy = { it in study },
        ) { label(ctx, it) }
    }

    /**
     * 최근 7일 기록을 휴대폰 안에 저장한다. 앱을 열 때와 취침 알림이 울릴 때 자동으로 부른다.
     * 오늘 기록은 늘 새로 쓰고, 지난 날은 폰에 남은 기록이 줄어들었으면 저장해 둔 것을 지킨다.
     */
    fun snapshot(ctx: Context) {
        if (!hasAccess(ctx)) return
        val store = Store(ctx)
        val today = sheetToday()
        for (i in KEEP_DAYS_FROM_PHONE downTo 0) {
            val d = today.minusDays(i)
            val s = runCatching { summarize(ctx, d, store) }.getOrNull() ?: continue
            val old = store.usage(d)
            if (old == null && i > 0 && s.totalMin == 0) continue  // 폰에 기록이 없는 날은 비워 둔다
            val keepOld = old != null && i > 0 &&
                (s.totalMin < old.totalMin || (s.totalMin == old.totalMin && s.bedBefore + s.bedAfter < old.bedBefore + old.bedAfter))
            if (!keepOld) store.saveUsage(s)
        }
    }

    /** 지금이 속한 기록지 날짜 (오전 6시 전이면 전날) */
    fun sheetToday(now: LocalDateTime = LocalDateTime.now()): LocalDate =
        if (now.hour < UsageCalc.SHEET_START_HOUR) now.toLocalDate().minusDays(1) else now.toLocalDate()

    /** 알림이나 부팅처럼 화면 없이 불릴 때 쓴다 (기다리지 않음) */
    fun snapshotLater(ctx: Context) {
        val app = ctx.applicationContext
        Thread { runCatching { snapshot(app) } }.start()
    }
}
