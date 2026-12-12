package com.sungwoo.wdep

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
        now.hour >= 23 || now.hour < 5 -> Say("habit.do.sleep", "충전기에 꽂아 두고 누워. 내일 아침에 봐도 안 늦어.")
        now.hour in 9..22 && studyMinToday < 240 -> Say("habit.do.study", "공부 앱 켜고 25분만 하자. 보는 건 그다음에.")
        stepsToday < 3000 -> Say("habit.do.walk", "밖에 5분만 걷고 와. 오늘 거의 앉아만 있었잖아.")
        else -> Say("habit.do.water", "물 한 잔 마시고 기지개 한 번 켜.")
    }

    /** 같은 일이 또 되풀이될 때: 화내지 않고, 할 일을 정해 주고, 흥정하지 않는다 */
    fun firm(now: LocalDateTime, studyMinToday: Int, stepsToday: Int): Say = when {
        now.hour >= 23 || now.hour < 5 -> Say("habit.firm.night", "오빠, 폰 이리 줘. 아침에 돌려줄게. 지금 누워.")
        now.hour in 9..22 && studyMinToday < 240 -> Say("habit.firm.study", "오빠, 폰 이리 줘. 30분 뒤에 돌려줄게. 그동안 공부 25분 해.")
        stepsToday < 3000 -> Say("habit.firm.walk", "오빠, 폰 이리 줘. 30분 뒤에 돌려줄게. 그동안 밖에 좀 걷고 와.")
        else -> Say("habit.firm.other", "오빠, 폰 이리 줘. 30분 뒤에 돌려줄게. 그동안 할 거 하나 끝내.")
    }

    /**
     * 정령이 폰 화면 위에 나타나서 하는 말. 차분한 여동생 말투로 짧게.
     * 오빠가 적은 말을 되받아치고, 그날 기록을 근거로 들고, 대신 할 일을 하나 정해 준다.
     */
    fun message(now: LocalDateTime, app: String, minutesNow: Int, p: HeavyPattern?, note: Note?,
                studyMinToday: Int = 0, stepsToday: Int = 0, sit: SituationCtx? = null, nudgedToday: Int = 0): List<Say> {
        // 오늘 이미 한 번 말했는데 또 오래 보면, 길게 말하지 않고 단호하게 한 줄로 끝낸다
        if (nudgedToday > 0) return listOf(firm(now, studyMinToday, stepsToday))
        val out = mutableListOf(Say("habit.open", "$app ${minutesNow}분째야. 이제 내려놓자.",
            mapOf("app" to app, "min" to "$minutesNow")))
        if (note != null) {
            val m = Duration.between(note.time, now).toMinutes()
            val q = firstSentence(note.text)
            val where = Situation.of(note, sit)
            val vars = buildMap { put("q", q); put("ago", ago(m)); put("app", app); if (where.isNotEmpty()) put("place", where.trim()) }
            out += Say("habit.note" + if (where.isNotEmpty()) ".place" else "",
                "${ago(m)} 전에 $where${quoteRago(q)} 적었지. 그러고 계속 이거 보고 있었어.", vars)
            val ev = if (studyMinToday >= 10) "오늘 공부도 ${minText(studyMinToday)} 했잖아." else null
            out += Cbt.challenge(note.text, ev)
                ?: Say("habit.note.plain", "그 기분, ${eulReul(app)} 본다고 안 풀려. 너도 알잖아.", mapOf("app" to app))
        }
        if (p != null) {
            out += Say("habit.pattern", "요즘 이 시간마다 ${eulReul(p.app)} 붙잡고 있어. ${p.outOf}일 중에 ${p.days}일. 오늘은 여기서 끊자.",
                mapOf("outOf" to "${p.outOf}", "days" to "${p.days}", "app" to p.app))
        }
        out += instead(now, studyMinToday, stepsToday)
        if (studyMinToday >= 10 && note == null) out += Say("habit.keep",
            "오늘 공부 ${minText(studyMinToday)} 했잖아. 그 흐름 여기서 끊지 말자.", mapOf("study" to minText(studyMinToday)))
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
        // 드니스 문지기: 꺼져 있거나, 저녁 기록을 끝냈거나, 2시간 안에 불렀거나, 하루 횟수를 다 썼으면 안 부른다
        if (!s.mayAlert(now)) return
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
            val again = s.nudges(Usage.sheetToday()).count { o ->
                runCatching { !LocalDateTime.parse(o.getString("at")).isBefore(block.from) }.getOrDefault(false) }
            val lines = Voice.apply(PlannerCalc.nudge(now, block, label, used, PlannerCalc.studiedIn(block, all, now), done, again), s.voiceFixes())
            s.lastNudgeAt = nowMs
            s.markAlert(now)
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
        val note = s.notes().lastOrNull { !MealCalc.isMeal(it) && !it.time.isAfter(now) && Duration.between(it.time, now).toMinutes() <= 120 }
        s.lastNudgeAt = nowMs
        val study = s.studySessions().sumOf { seg ->
            val a = maxOf(seg.start, today.atTime(UsageCalc.SHEET_START_HOUR, 0))
            val b = minOf(seg.end, now)
            if (b.isAfter(a)) Duration.between(a, b).toMinutes().toInt() else 0
        } + (s.usage(today)?.study?.sum() ?: 0)
        val steps = s.move(today)?.steps?.sum() ?: 0
        val nudgedToday = s.nudges(today).size
        val lines = Voice.apply(HabitCalc.message(now, label, min, match, note, study, steps, s.situation(today), nudgedToday), s.voiceFixes())
        s.markAlert(now)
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
            AppTheme(sky = false) {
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
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Color(0xCC050A1C))) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            // 말풍선
            Column(
                Modifier.fillMaxWidth().background(Color(0xF0101C3C), RoundedCornerShape(24.dp))
                    .border(1.dp, Line, RoundedCornerShape(24.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                shownLines.take(shown).forEachIndexed { i, sy ->
                    val l = sy.text
                    Text(l, fontSize = if (i == 0) 20.sp else 16.sp, lineHeight = if (i == 0) 28.sp else 24.sp,
                        fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal,
                        color = if (i == 0) TextHi else TextMid)
                }
                if (shown < lines.size) Text("…", fontSize = 20.sp, color = TextMid)
                else TextButton(onClick = { fixing = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text("그거 아니거든", fontSize = 13.sp, color = TextMid)
                }
            }
            // 말풍선 꼬리와 정령
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxWidth().height(240.dp).graphicsLayer { translationY = lift * 600f },
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) { SpiritMini(Modifier.fillMaxSize()) }
            Button(onClick = onStop, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)) {
                Text(if (plan) "알았어, 지금 공부할게" else "알았어, 그만할게", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            // 단호하게 말한 때는 흥정할 버튼을 안 보인다
            if (lines.none { ".firm" in it.key }) TextButton(onClick = onNoticed, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text(if (plan) "5분만 더 하고 할게" else "알았어, 조금만 더", fontSize = 15.sp, color = TextMid)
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
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("딱 걸림", style = Type.head)
                Text("폰 오래 쓰면 정령이 나옴 · 접근성 권한 필요", style = Type.small)
            }
            androidx.compose.material3.Switch(checked = on, onCheckedChange = { on = it; store.habitNudge = it })
        }
        val (n, c) = store.workThrough(Usage.sheetToday())
        if (n + c > 0) Text("오늘 알아차린 횟수 ${n}번, 그 자리에서 멈춘 횟수 ${c}번", style = Type.small)
    }
}
