package com.sungwoo.wdep

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Duration
import java.time.LocalDateTime

/** 최근 며칠 동안 같은 시간대에 같은 앱을 오래 쓴 일 */
data class HeavyPattern(val slot: Int, val app: String, val days: Int, val avgMin: Int, val outOf: Int)

/** 폰을 오래 쓰는 상황 찾기와 문구 만들기. 안드로이드 기능을 쓰지 않아서 컴퓨터에서 시험할 수 있다. */
object HabitCalc {
    /** 한 시간 칸에서 이만큼 넘게 쓰면 '오래 쓴 칸' */
    const val HEAVY_MIN = 35
    /** 같은 시간대·같은 앱이 이만큼 되풀이되면 습관으로 본다 */
    const val MIN_DAYS = 3
    /** 습관과 맞는 상황에서 지금 앱을 이만큼 쓰면 알림 */
    const val NUDGE_MATCH_MIN = 20
    /** 습관과 맞지 않아도 한 시간 안에 이만큼 쓰면 알림 */
    const val NUDGE_ANY_MIN = 60
    /** 한 번 띄운 뒤 다시 띄우기까지 */
    const val COOLDOWN_MIN = 40L

    fun patterns(days: List<DaySummary>): List<HeavyPattern> {
        val hit = mutableMapOf<Pair<Int, String>, MutableList<Int>>()
        days.forEach { d ->
            for (slot in 0 until 24) {
                val app = d.hourTop.getOrNull(slot).orEmpty()
                val min = d.hours.getOrNull(slot) ?: 0
                if (app.isNotEmpty() && min >= HEAVY_MIN) hit.getOrPut(slot to app) { mutableListOf() } += min
            }
        }
        return hit.filter { it.value.size >= MIN_DAYS }
            .map { (k, v) -> HeavyPattern(k.first, k.second, v.size, v.average().toInt(), days.size) }
            .sortedByDescending { it.days }
    }

    /** 지금 칸(앞뒤 한 칸까지)에서 같은 앱 습관이 있으면 그것 */
    fun match(ps: List<HeavyPattern>, slot: Int, app: String): HeavyPattern? =
        ps.filter { it.app == app && (it.slot - slot + 24) % 24 in setOf(0, 1, 23) }
            .minByOrNull { if (it.slot == slot) 0 else 1 }

    fun shouldNudge(minutesNow: Int, match: HeavyPattern?): Boolean =
        (match != null && minutesNow >= NUDGE_MATCH_MIN) || minutesNow >= NUDGE_ANY_MIN

    // ---------- 받침에 맞는 조사 ----------
    private fun batchim(word: String): Boolean? {
        val c = word.trim().lastOrNull() ?: return null
        if (c in '가'..'힣') return (c - '가') % 28 != 0
        if (c.isDigit()) return c in "0136789"
        return null
    }
    fun eunNeun(w: String) = w + when (batchim(w)) { true -> "은"; false -> "는"; null -> "은(는)" }
    fun eulReul(w: String) = w + when (batchim(w)) { true -> "을"; false -> "를"; null -> "을(를)" }
    fun iraGo(w: String) = w + when (batchim(w)) { true -> "이라고"; else -> "라고" }

    /** 적은 글의 첫 문장 (길면 자름) */
    fun firstSentence(text: String): String {
        val t = text.trim().replace('\n', ' ')
        val end = t.indexOfAny(charArrayOf('.', '?', '!', '。')).let { if (it < 0) t.length else it }
        val s = t.substring(0, end).trim()
        return if (s.length > 40) s.take(38).trimEnd() + "…" else s
    }

    private fun ago(min: Long): String = when {
        min < 60 -> "${maxOf(1, min)}분"
        min % 60 == 0L -> "${min / 60}시간"
        else -> "${min / 60}시간 ${min % 60}분"
    }

    fun aYa(w: String) = w + when (batchim(w)) { true -> "아"; else -> "야" }

    private fun minText(m: Int) = if (m >= 60) (if (m % 60 == 0) "${m / 60}시간" else "${m / 60}시간 ${m % 60}분") else "${m}분"

    /**
     * 정령이 성우에게 직접, 반말로 건네는 말. 묻지 않고, 본 것과 그날 있었던 일만 말한다.
     * good: 오늘 잘한 일 (예: 공부 시간). 있으면 마지막에 말한다.
     */
    fun message(name: String, now: LocalDateTime, app: String, minutesNow: Int, p: HeavyPattern?, note: Note?, studyMinToday: Int = 0): List<String> {
        val call = if (name.isBlank()) "" else "${aYa(name)}, "
        val out = mutableListOf("${call}지금 ${UsageCalc.clock(now)}이야. ${app} 켠 지 ${minutesNow}분 됐어.")
        if (note != null) {
            val m = Duration.between(note.time, now).toMinutes()
            val q = firstSentence(note.text)
            val where = if (note.place.isNotBlank()) "${note.place}에서 " else ""
            out += "${ago(m)} 전에 ${where}'$q'${iraGo(q).removePrefix(q)} 적었잖아. 그 마음이 아직 남아 있는 것 같아."
        }
        if (p != null) {
            out += "지난 ${p.outOf}일 동안 이 시간쯤 ${eulReul(p.app)} 오래 본 날이 ${p.days}일이었어. 오늘도 그 흐름으로 가고 있어."
        }
        if (studyMinToday >= 10) out += "오늘 공부한 ${minText(studyMinToday)}은 네가 해낸 거야. 그 하루를 여기서 지켜도 돼."
        return out
    }
}

/** 접근성 서비스가 몇 분마다 부른다: 지금 앞에 있는 앱이 습관 상황이면 문구를 띄운다 */
object HabitWatch {
    fun check(ctx: Context, pkg: String) {
        val s = Store(ctx)
        if (!s.habitNudge || !Usage.hasAccess(ctx)) return
        if (s.enforce && s.inWindow()) return            // 취침 시간에는 취침 점검이 따로 있음
        if (pkg in Usage.studyApps(ctx, s)) return        // 공부 앱은 세지 않음
        val nowMs = System.currentTimeMillis()
        if (nowMs - s.lastNudgeAt < HabitCalc.COOLDOWN_MIN * 60_000) return
        val min = Usage.recentMinutes(ctx, pkg, 60)
        val label = Usage.labelOf(ctx, pkg)
        val today = Usage.sheetToday()
        val days = (1L..14L).mapNotNull { s.usage(today.minusDays(it)) }
        val now = LocalDateTime.now()
        val match = HabitCalc.match(HabitCalc.patterns(days), UsageCalc.slotOf(now), label)
        if (!HabitCalc.shouldNudge(min, match)) return
        val note = s.notes().lastOrNull { !it.time.isAfter(now) && Duration.between(it.time, now).toMinutes() <= 120 }
        s.lastNudgeAt = nowMs
        val study = s.studySessions().sumOf { seg ->
            val a = maxOf(seg.start, today.atTime(UsageCalc.SHEET_START_HOUR, 0))
            val b = minOf(seg.end, now)
            if (b.isAfter(a)) Duration.between(a, b).toMinutes().toInt() else 0
        } + (s.usage(today)?.study?.sum() ?: 0)
        val lines = HabitCalc.message(s.callName, now, label, min, match, note, study)
        s.addNudge(now, label, min, match != null)
        ctx.startActivity(
            Intent(ctx, HabitNudgeActivity::class.java)
                .putExtra("lines", lines.toTypedArray())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }
}

/** 폰을 오래 쓰는 상황에서 잠깐 띄우는 화면 */
class HabitNudgeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lines = intent.getStringArrayExtra("lines")?.toList() ?: emptyList()
        val store = Store(this)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { store.addWorkThrough(noticed = true); finish() }
        })
        setContent {
            AppTheme {
                HabitNudgeScreen(lines,
                    onNoticed = { store.addWorkThrough(noticed = true); finish() },
                    onStop = {
                        store.addWorkThrough(noticed = true, changed = true)
                        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    })
            }
        }
    }
}

@Composable
internal fun HabitNudgeScreen(lines: List<String>, onNoticed: () -> Unit, onStop: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color(0xFFF6F8FC)).padding(horizontal = 28.dp, vertical = 40.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(28.dp)).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            lines.forEachIndexed { i, l ->
                Text(l, fontSize = if (i == 0) 22.sp else 17.sp, lineHeight = if (i == 0) 32.sp else 26.sp,
                    fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal,
                    color = if (i == 0) Color(0xFF1F2A3C) else Color(0xFF55627A))
            }
        }
        Spacer(Modifier.height(28.dp))
        Button(onClick = onStop, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4C7BF4))) {
            Text("여기서 멈출게", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        TextButton(onClick = onNoticed, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("알아차렸어, 조금만 더 쓸게", fontSize = 15.sp, color = Color(0xFF6B778C))
        }
    }
}

/** 설정: 폰을 오래 쓰는 습관 상황 알림 */
@Composable
internal fun HabitSection(tick: Int) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val store = remember(tick) { Store(ctx) }
    var on by remember(tick) { mutableStateOf(store.habitNudge) }
    var name by remember(tick) { mutableStateOf(store.callName) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("폰을 오래 쓸 때 알려 주기", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                "지난 2주 동안 같은 시간대에 같은 앱을 오래 쓴 날이 3일 넘으면, 그 상황에서 20분이 지날 때 화면에 짧은 글을 띄워요. " +
                    "어떤 상황이든 한 시간에 60분 가까이 쓰면 띄워요. 접근성 권한이 켜져 있어야 해요.",
                Modifier.weight(1f), fontSize = 14.sp, color = Color(0xFF55627A), lineHeight = 21.sp,
            )
            androidx.compose.material3.Switch(checked = on, onCheckedChange = { on = it; store.habitNudge = it })
        }
        androidx.compose.material3.OutlinedTextField(
            value = name, onValueChange = { name = it; store.callName = it },
            label = { Text("글에서 부를 이름") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        val (n, c) = store.workThrough(Usage.sheetToday())
        if (n + c > 0) Text("오늘 알아차린 횟수 ${n}번, 그 자리에서 멈춘 횟수 ${c}번", fontSize = 14.sp, color = Color(0xFF4C7BF4))
    }
}
