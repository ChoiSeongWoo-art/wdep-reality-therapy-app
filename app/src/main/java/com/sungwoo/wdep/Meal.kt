package com.sungwoo.wdep

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 밥 챙기기. 끼니때가 되면 정령이 먹은 걸 사진 찍어서 보내라고 시킨다.
 * 사진은 그 시각의 '기록하기' 글("점심 먹음")에 붙어 저장되고, 아침 하루 얘기에도 들어간다.
 */
enum class MealKind(val label: String, val from: LocalTime, val to: LocalTime, val ask: LocalTime) {
    BREAKFAST("아침", LocalTime.of(6, 30), LocalTime.of(10, 30), LocalTime.of(8, 30)),
    LUNCH("점심", LocalTime.of(11, 30), LocalTime.of(14, 30), LocalTime.of(12, 40)),
    DINNER("저녁", LocalTime.of(17, 30), LocalTime.of(21, 0), LocalTime.of(18, 40)),
}

object MealCalc {
    /** 한 번 말하고 안 보내면 40분 뒤에 한 번 더 */
    const val AGAIN_MIN = 40L
    private val MEAL_NOTE = Regex("^(아침|점심|저녁|간식) 먹음")

    fun isMeal(n: Note) = MEAL_NOTE.containsMatchIn(n.text)

    fun kindAt(t: LocalTime): MealKind? = MealKind.entries.firstOrNull { !t.isBefore(it.from) && t.isBefore(it.to) }

    /** 그 끼니 시간 안에 먹은 기록이 있는지 */
    fun logged(notes: List<Note>, day: java.time.LocalDate, k: MealKind): Boolean =
        notes.any { isMeal(it) && it.time.toLocalDate() == day && !it.time.toLocalTime().isBefore(k.from) && it.time.toLocalTime().isBefore(k.to) }

    /** 지금 사진을 보내야 하는 끼니 (물어볼 시각이 지났고 아직 안 보냄) */
    fun due(notes: List<Note>, now: LocalDateTime): MealKind? {
        val k = kindAt(now.toLocalTime()) ?: return null
        if (now.toLocalTime().isBefore(k.ask)) return null
        return if (logged(notes, now.toLocalDate(), k)) null else k
    }

    /** 다음에 물어볼 시각 (첫 번째, 40분 뒤 한 번 더) */
    fun nextAsk(now: LocalDateTime): LocalDateTime {
        val times = (0L..1L).flatMap { d ->
            MealKind.entries.flatMap { k ->
                val a = now.toLocalDate().plusDays(d).atTime(k.ask)
                listOf(a, a.plusMinutes(AGAIN_MIN))
            }
        }.sorted()
        return times.first { it.isAfter(now) }
    }

    fun line(k: MealKind, again: Boolean): Say =
        if (!again) Say("meal.ask.${k.name.lowercase()}", "${k.label} 먹었냐? 먹었으면 찍어서 보내 줘. 안 먹었으면 지금 먹고.", mapOf("meal" to k.label))
        else Say("meal.again.${k.name.lowercase()}", "아직도 안 보냈네? 먹었으면 ${k.label} 사진 하나만. 안 먹었으면 지금 먹고 찍자.", mapOf("meal" to k.label))

    fun thanks(k: MealKind): Say = Say("meal.got", "봤다. ${k.label} 먹은 거 인정. 다음 끼니도 보내 줘.", mapOf("meal" to k.label))

    /** 하루 중 먹었다고 보낸 끼니 수 */
    fun count(notes: List<Note>): Int = notes.count(::isMeal)
}

object Meals {
    private const val CHANNEL = "meal_v1"
    private const val NOTI_ID = 1201
    const val EXTRA = "meal"

    fun scheduleNext(ctx: Context) {
        val s = Store(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = alarm(ctx)
        am.cancel(pi)
        if (!s.mealAsk) return
        val at = MealCalc.nextAsk(LocalDateTime.now())
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi) }
        catch (_: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi) }
    }

    private fun alarm(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 11, Intent(ctx, MealReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun notify(ctx: Context, k: MealKind, again: Boolean) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "밥 사진", NotificationManager.IMPORTANCE_HIGH))
        }
        val open = Intent(ctx, MainActivity::class.java).putExtra(EXTRA, k.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(ctx, 12, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_moon)
            .setContentTitle(Store(ctx).spiritName)
            .setContentText(MealCalc.line(k, again).text)
            .setStyle(Notification.BigTextStyle().bigText(MealCalc.line(k, again).text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTI_ID, n)
    }

    fun clear(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).cancel(NOTI_ID)

    /** 찍은 사진을 앱 안에 줄여 저장하고, 그 시각 기록하기 글로 남긴다 */
    fun save(ctx: Context, uri: Uri, k: MealKind, now: LocalDateTime = LocalDateTime.now()): Boolean {
        val name = Photos.save(ctx, uri) ?: return false
        Store(ctx).saveNote(Note(System.currentTimeMillis(), now.withSecond(0).withNano(0), "${k.label} 먹음", photo = name))
        clear(ctx)
        return true
    }
}

class MealReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val s = Store(ctx)
        val now = LocalDateTime.now()
        MealCalc.due(s.notes(UsageCalc.sheetDate(now)), now)?.let { k ->
            Meals.notify(ctx, k, again = now.toLocalTime().isAfter(k.ask.plusMinutes(MealCalc.AGAIN_MIN - 5)))
        }
        Meals.scheduleNext(ctx)
    }
}

/** 카메라를 열어 밥 사진을 찍는다. 찍으면 onSaved */
@Composable
fun rememberMealCamera(onSaved: (MealKind) -> Unit): (MealKind) -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pending = remember { arrayOfNulls<Any>(2) }  // [0] 찍을 파일 주소, [1] 끼니
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pending[0] as? Uri
        val k = pending[1] as? MealKind
        if (ok && uri != null && k != null) scope.launch {
            val saved = withContext(Dispatchers.IO) { Meals.save(ctx, uri, k) }
            File(ctx.cacheDir, "meal/shot.jpg").delete()
            if (saved) onSaved(k)
        }
    }
    return { k ->
        val f = File(ctx.cacheDir, "meal").apply { mkdirs() }.let { File(it, "shot.jpg") }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        pending[0] = uri; pending[1] = k
        runCatching { cam.launch(uri) }
    }
}

/** 설정: 끼니때 밥 사진 */
@Composable
internal fun MealSection(tick: Int) {
    val ctx = LocalContext.current
    val store = remember(tick) { Store(ctx) }
    var on by remember(tick) { androidx.compose.runtime.mutableStateOf(store.mealAsk) }
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.weight(1f)) {
            androidx.compose.material3.Text("밥 인증", style = Type.head)
            androidx.compose.material3.Text("8:30 · 12:40 · 18:40", style = Type.small)
        }
        androidx.compose.material3.Switch(checked = on, onCheckedChange = { on = it; store.mealAsk = it; Meals.scheduleNext(ctx) })
    }
}
