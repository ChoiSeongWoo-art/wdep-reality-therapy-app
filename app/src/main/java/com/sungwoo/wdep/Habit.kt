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
import androidx.compose.ui.graphics.graphicsLayer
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
    fun batchimOf(word: String): Boolean? = batchim(word)

    private fun batchim(word: String): Boolean? {
        val c = word.trim().lastOrNull() ?: return null
        if (c in '가'..'힣') return (c - '가') % 28 != 0
        if (c.isDigit()) return c in "0136789"
        return null
    }
    fun eunNeun(w: String) = w + when (batchim(w)) { true -> "은"; false -> "는"; null -> "은(는)" }
    fun eulReul(w: String) = w + when (batchim(w)) { true -> "을"; false -> "를"; null -> "을(를)" }
    fun iraGo(w: String) = w + when (batchim(w)) { true -> "이라고"; else -> "라고" }
    /** '맨날 이 모양'이래 / '어차피 늦었다'래 */
    fun irae(w: String) = w + when (batchim(w)) { true -> "이래"; else -> "래" }
    /** 따옴표로 묶어 되짚는 말: '맨날 이 모양'이래 */
    fun quoteRae(q: String) = "'$q'" + irae(q).removePrefix(q)
    fun quoteRago(q: String) = "'$q'" + iraGo(q).removePrefix(q)

    /** 적은 글의 첫 문장 (길면 자름) */
    fun firstSentence(text: String): String {
        val t = text.trim().replace('\n', ' ')
        val end = t.indexOfAny(charArrayOf('.', '?', '!', '。')).let { if (it < 0) t.length else it }
        val s = t.substring(0, end).trim()
        return if (s.length > 40) s.take(38).trimEnd() + "…" else s
    }

    fun ago(min: Long): String = when {
        min < 60 -> "${maxOf(1, min)}분"
        min % 60 == 0L -> "${min / 60}시간"
        else -> "${min / 60}시간 ${min % 60}분"
    }

    fun aYa(w: String) = w + when (batchim(w)) { true -> "아"; else -> "야" }

    fun minText(m: Int) = if (m >= 60) (if (m % 60 == 0) "${m / 60}시간" else "${m / 60}시간 ${m % 60}분") else "${m}분"

    /** 지금 대신 할 일 하나 (시간대와 오늘 한 일을 보고 정령이 정해 준다) */
    fun instead(now: LocalDateTime, studyMinToday: Int, stepsToday: Int): Say = when {
        now.hour >= 23 || now.hour < 5 -> Say("habit.do.sleep", "폰 충전기에 꽂아 놓고 그냥 누워. 내일 아침에 봐도 안 늦거든?")
        now.hour in 9..22 && studyMinToday < 240 -> Say("habit.do.study", "공부 앱 켜고 25분만 해. 다 하고 나서 보면 아무도 뭐라 안 해.")
        stepsToday < 3000 -> Say("habit.do.walk", "밖에 나가서 5분만 걷고 와. 하루 종일 앉아만 있었잖아.")
        else -> Say("habit.do.water", "물 한 잔 마시고 기지개나 한 번 켜. 그거면 돼.")
    }

    /**
     * 정령이 폰 화면 위에 나타나서 하는 말. 툭툭 던지는 여동생 말투로, 주도권은 정령이 쥔다.
     * 오빠가 적은 말을 되받아치고, 그날 기록을 근거로 들이밀고, 대신 할 일을 하나 정해 준다.
     */
    fun message(now: LocalDateTime, app: String, minutesNow: Int, p: HeavyPattern?, note: Note?,
                studyMinToday: Int = 0, stepsToday: Int = 0): List<Say> {
        val out = mutableListOf(Say("habit.open", "오빠, 또 $app ${minutesNow}분째거든? 이제 그만.",
            mapOf("app" to app, "min" to "$minutesNow")))
        if (note != null) {
            val m = Duration.between(note.time, now).toMinutes()
            val q = firstSentence(note.text)
            val where = if (note.place.isNotBlank()) "${note.place}에서 " else ""
            val vars = buildMap { put("q", q); put("ago", ago(m)); put("app", app); if (note.place.isNotBlank()) put("place", note.place) }
            out += Say("habit.note" + if (note.place.isNotBlank()) ".place" else "",
                "${ago(m)} 전에 $where${quoteRago(q)} 적어 놓고 지금 이거 보고 있는 거잖아.", vars)
            val ev = if (studyMinToday >= 10) "오늘 공부도 ${minText(studyMinToday)} 했거든?" else null
            out += SpiritCalc.reframe(note.text, ev)
                ?: Say("habit.note.plain", "그 기분 ${eulReul(app)} 본다고 안 풀리는 거 오빠도 알잖아.", mapOf("app" to app))
        }
        if (p != null) {
            out += Say("habit.pattern", "지난 ${p.outOf}일 중에 ${p.days}일이나 이 시간에 ${eulReul(p.app)} 붙잡고 있었더라? 오늘은 여기서 끊어.",
                mapOf("outOf" to "${p.outOf}", "days" to "${p.days}", "app" to p.app))
        }
        out += instead(now, studyMinToday, stepsToday)
        if (studyMinToday >= 10 && note == null) out += Say("habit.keep",
            "오늘 공부 ${minText(studyMinToday)} 해 놓고 이걸로 날릴 거야? 아깝잖아.", mapOf("study" to minText(studyMinToday)))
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
        val now = LocalDateTime.now()
        val label = Usage.labelOf(ctx, pkg)
        // 스터디 플래너에 적은 공부 시간이면, 다른 앱을 10분만 써도 정령이 나타난다
        val plans = s.planBlocks(now.toLocalDate()) + s.planBlocks(now.toLocalDate().minusDays(1))
        val block = PlannerCalc.current(plans, now)
        if (block != null) {
            if (nowMs - s.lastNudgeAt < PlannerCalc.COOLDOWN_MIN * 60_000) return
            val since = Duration.between(block.from, now).toMinutes().toInt().coerceIn(1, 60)
            val used = Usage.recentMinutes(ctx, pkg, since)
            if (used < PlannerCalc.NUDGE_MIN) return
            val all = s.studyAll(now)
            val done = plans.count { it.date == block.date && PlannerCalc.result(it, all, now).state == PlanResult.State.DONE }
            val lines = Voice.apply(PlannerCalc.nudge(now, block, label, used, PlannerCalc.studiedIn(block, all, now), done), s.voiceFixes())
            s.lastNudgeAt = nowMs
            s.addNudge(now, label, used, true)
            ctx.startActivity(
                Intent(ctx, HabitNudgeActivity::class.java)
                    .putExtra("says", Say.listToJson(lines))
                    .putExtra("plan", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
            return
        }
        if (nowMs - s.lastNudgeAt < HabitCalc.COOLDOWN_MIN * 60_000) return
        val min = Usage.recentMinutes(ctx, pkg, 60)
        val today = Usage.sheetToday()
        val days = (1L..14L).mapNotNull { s.usage(today.minusDays(it)) }
        val match = HabitCalc.match(HabitCalc.patterns(days), UsageCalc.slotOf(now), label)
        if (!HabitCalc.shouldNudge(min, match)) return
        val note = s.notes().lastOrNull { !it.time.isAfter(now) && Duration.between(it.time, now).toMinutes() <= 120 }
        s.lastNudgeAt = nowMs
        val study = s.studySessions().sumOf { seg ->
            val a = maxOf(seg.start, today.atTime(UsageCalc.SHEET_START_HOUR, 0))
            val b = minOf(seg.end, now)
            if (b.isAfter(a)) Duration.between(a, b).toMinutes().toInt() else 0
        } + (s.usage(today)?.study?.sum() ?: 0)
        val steps = s.move(today)?.steps?.sum() ?: 0
        val lines = Voice.apply(HabitCalc.message(now, label, min, match, note, study, steps), s.voiceFixes())
        s.addNudge(now, label, min, match != null)
        ctx.startActivity(
            Intent(ctx, HabitNudgeActivity::class.java)
                .putExtra("says", Say.listToJson(lines))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }
}

/** 폰을 오래 쓰는 상황에서 잠깐 띄우는 화면 */
class HabitNudgeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lines = Say.listFrom(intent.getStringExtra("says"))
        val plan = intent.getBooleanExtra("plan", false)
        val store = Store(this)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { store.addWorkThrough(noticed = true); finish() }
        })
        setContent {
            AppTheme {
                HabitNudgeScreen(lines,
                    onFix = { say, mine -> store.addVoiceFix(say, mine) },
                    onNoticed = { store.addWorkThrough(noticed = true); finish() },
                    plan = plan,
                    onStop = {
                        store.addWorkThrough(noticed = true, changed = true)
                        // 플래너 시간이면 공부 시작을 대신 눌러 준다
                        if (plan && store.studyOpen("manual") == null) store.setStudyOpen("manual", LocalDateTime.now())
                        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    })
            }
        }
    }
}

/**
 * 정령이 지금 쓰던 앱 위로 올라와서 말하는 화면. 뒤의 앱은 흐리게 보인다.
 * 정령은 아래에서 떠오르고(3D 파일이 있으면 3D로 움직임), 말풍선에 한 줄씩 말이 나온다.
 */
@Composable
internal fun HabitNudgeScreen(
    lines: List<Say>, onNoticed: () -> Unit, onStop: () -> Unit, animate: Boolean = true, plan: Boolean = false,
    onFix: (Say, String) -> Unit = { _, _ -> },
) {
    var fixing by remember { mutableStateOf(false) }
    var shownLines by remember { mutableStateOf(lines) }
    var shown by remember { mutableStateOf(if (animate) 0 else lines.size) }
    var rise by remember { mutableStateOf(!animate) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        rise = true
        while (shown < lines.size) { kotlinx.coroutines.delay(if (shown == 0) 500 else 900); shown++ }
    }
    val lift by androidx.compose.animation.core.animateFloatAsState(
        if (rise) 0f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 120f), label = "lift")
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Color(0x99101827))) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            // 말풍선
            Column(
                Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(26.dp)).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                shownLines.take(shown).forEachIndexed { i, sy ->
                    val l = sy.text
                    Text(l, fontSize = if (i == 0) 20.sp else 16.sp, lineHeight = if (i == 0) 28.sp else 24.sp,
                        fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal,
                        color = if (i == 0) Color(0xFF191F28) else Color(0xFF4E5968))
                }
                if (shown < lines.size) Text("…", fontSize = 20.sp, color = Color(0xFF8B95A1))
                else TextButton(onClick = { fixing = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text("이건 아니야", fontSize = 13.sp, color = Color(0xFF8B95A1))
                }
            }
            // 말풍선 꼬리와 정령
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxWidth().height(240.dp).graphicsLayer { translationY = lift * 600f },
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) { SpiritMini(Modifier.fillMaxSize()) }
            Button(onClick = onStop, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3E8BE8))) {
                Text(if (plan) "알았어, 지금 공부할게" else "알았어, 그만할게", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onNoticed, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text(if (plan) "5분만 더 하고 할게" else "알았어, 조금만 더", fontSize = 15.sp, color = Color(0xFFE5E8EB))
            }
        }
    }
    if (fixing) VoiceFixDialog(shownLines,
        onSave = { say, mine ->
            onFix(say, mine)
            shownLines = shownLines.map { if (it == say) it.copy(text = mine.trim()) else it }
            fixing = false
        },
        onDismiss = { fixing = false })
}

/** 설정: 폰을 오래 쓰는 습관 상황 알림 */
@Composable
internal fun HabitSection(tick: Int) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val store = remember(tick) { Store(ctx) }
    var on by remember(tick) { mutableStateOf(store.habitNudge) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("폰을 오래 쓸 때 정령이 나타나기", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                "지난 2주 동안 같은 시간대에 같은 앱을 오래 쓴 날이 3일 넘으면, 그 상황에서 20분이 지날 때 정령이 쓰던 앱 위로 나타나서 한마디 하고 대신 할 일을 정해 줘요. " +
                    "어떤 상황이든 한 시간에 60분 가까이 쓰면 나타나요. 앱을 켜 두지 않아도 돼요. 접근성 권한이 켜져 있어야 해요.",
                Modifier.weight(1f), fontSize = 14.sp, color = Color(0xFF55627A), lineHeight = 21.sp,
            )
            androidx.compose.material3.Switch(checked = on, onCheckedChange = { on = it; store.habitNudge = it })
        }
        val (n, c) = store.workThrough(Usage.sheetToday())
        if (n + c > 0) Text("오늘 알아차린 횟수 ${n}번, 그 자리에서 멈춘 횟수 ${c}번", fontSize = 14.sp, color = Color(0xFF4C7BF4))
    }
}
