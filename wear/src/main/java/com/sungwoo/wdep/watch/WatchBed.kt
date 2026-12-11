package com.sungwoo.wdep.watch

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.VibrationEffect
import android.os.VibratorManager
import java.time.LocalDateTime
import java.time.ZoneId

/** 워치 취침 알림: 폰 앱에서 받은 취침 시각에 진동하고 점검 화면을 띄운다 */
object WatchBed {
    private const val CHANNEL = "watch_bedtime_v1"
    private const val NOTI_ID = 2001
    const val SLEEP = "지금 잘게요"
    const val LATER = "조금 더 할게요"

    fun schedule(ctx: Context) {
        val s = WatchStore(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = alarm(ctx)
        am.cancel(pi)
        if (!s.gotSettings) return  // 폰 앱에서 취침 시각을 받기 전에는 울리지 않음
        val now = LocalDateTime.now()
        val next = BedPlan.next(now, s.settings, s.sleptTonight(now), s.later(now)) ?: return
        val millis = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val show = PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(millis, show), pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
    }

    private fun alarm(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 1, Intent(ctx, BedAlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** 진동하고 점검 화면을 띄운다 */
    fun ring(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "취침 알림", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "취침 시각부터 '지금 잘게요'를 누를 때까지 반복해서 진동해요"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
            })
        }
        val open = Intent(ctx, BedCheckActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(ctx, 3, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val s = WatchStore(ctx).settings
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_moon)
            .setContentTitle("취침 시간이에요 (${s.bed})")
            .setContentText("눌러서 점검하기")
            .setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .setOngoing(true)
            .setLocalOnly(true)
            .build()
        nm.notify(NOTI_ID, n)
        runCatching {
            ctx.getSystemService(VibratorManager::class.java).defaultVibrator
                .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 300, 600, 300, 600), -1))
        }
        runCatching { ctx.startActivity(open) }
    }

    fun clear(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).cancel(NOTI_ID)

    /** 워치에서 답했을 때. 답은 폰으로 보낸다 */
    fun answer(ctx: Context, doing: String, eval: String, decision: String) {
        val s = WatchStore(ctx)
        val now = LocalDateTime.now()
        ToPhone.bedCheck(ctx, now, doing, eval, decision)
        if (decision == SLEEP) s.sleptKey = BedPlan.nightKey(now).toString() else s.addLater(now)
        clear(ctx)
        schedule(ctx)
    }
}

class BedAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val s = WatchStore(ctx)
        val now = LocalDateTime.now()
        val set = s.settings
        if (set.enforce && BedPlan.inWindow(now.toLocalTime(), set) && !s.sleptTonight(now)) WatchBed.ring(ctx)
        else WatchBed.clear(ctx)
        WatchBed.schedule(ctx)
    }
}

class WatchBootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = WatchBed.schedule(ctx)
}
