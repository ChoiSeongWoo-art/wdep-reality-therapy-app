package com.sungwoo.wdep

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.app.Notification
import java.time.LocalDateTime
import java.time.ZoneId

object Bedtime {
    private const val CHANNEL = "bedtime_v1"
    const val NOTI_ID = 1001

    /** 다음 알림 시각을 계산해 알람을 다시 건다. 설정이 바뀌거나 알림이 울린 뒤마다 부른다. */
    fun scheduleNext(ctx: Context) {
        val s = Store(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(ctx)
        am.cancel(pi)
        // 워치 앱에도 취침 시각과 오늘 밤 잠들었는지를 알려 준다
        WatchSync.pushSettings(ctx)
        if (!s.enforce) return

        val now = LocalDateTime.now()
        val next: LocalDateTime = if (s.inWindow(now.toLocalTime()) && !s.sleptTonight()) {
            now.plusMinutes(s.nextRepeatMinutes().toLong()).withSecond(0).withNano(0)
        } else {
            var t = now.toLocalDate().atTime(s.bedtime)
            if (!t.isAfter(now)) t = t.plusDays(1)
            t
        }
        val millis = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val show = PendingIntent.getActivity(
            ctx, 2, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(millis, show), pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
    }

    private fun alarmIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 1, Intent(ctx, BedtimeReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        val ch = NotificationChannel(CHANNEL, "취침 알림", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "취침 시각부터 '지금 잘게요'를 누를 때까지 반복해서 울립니다"
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            )
            enableVibration(true)
            setBypassDnd(true)
        }
        nm.createNotificationChannel(ch)
    }

    /** 전체 화면 점검을 띄운다 */
    fun showCheck(ctx: Context) {
        ensureChannel(ctx)
        val open = Intent(ctx, BedtimeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(
            ctx, 3, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val s = Store(ctx)
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_moon)
            .setContentTitle("취침 시간이에요 (${s.bedtime})")
            .setContentText("눌러서 점검하기. '지금 잘게요'를 누를 때까지 ${s.nextRepeatMinutes()}분마다 다시 울려요.")
            .setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .setOngoing(true)
            // 워치 앱이 있으면 워치는 워치 앱이 따로 울리므로, 이 알림은 폰에만 둔다
            .setLocalOnly(s.watchSeen)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(NOTI_ID, n)
        // 앱 막기(접근성)가 켜져 있으면 화면을 쓰는 중에도 바로 띄울 수 있다
        try { ctx.startActivity(open) } catch (_: Exception) {}
    }

    fun clearNotification(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancel(NOTI_ID)
    }
}

class BedtimeReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val s = Store(ctx)
        if (s.enforce && s.inWindow() && !s.sleptTonight()) Bedtime.showCheck(ctx)
        else Bedtime.clearNotification(ctx)
        Bedtime.scheduleNext(ctx)
        // 폰은 자세한 사용 기록을 며칠만 남기므로, 알림이 울릴 때마다 활동 기록을 휴대폰 안에 옮겨 둔다
        Usage.snapshotLater(ctx)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Bedtime.scheduleNext(ctx)
        Meals.scheduleNext(ctx)
        FocusAlarm.scheduleNext(ctx)
        Usage.snapshotLater(ctx)
        // 휴대폰을 켜거나 앱을 업데이트하면 위치 기록 요청이 풀려서 다시 건다
        PlaceTracker.ensure(ctx)
    }
}
