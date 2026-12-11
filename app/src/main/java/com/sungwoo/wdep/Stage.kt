package com.sungwoo.wdep

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs

/** 앱의 화면들. 처음은 정령 무대, 나머지는 밀거나 눌러서 간다 */
enum class Screen(val title: String) {
    STAGE(""), RECORD("기록"), HISTORY("지난 얘기"), PLAN("오늘 할 일"), ABOUT("나에 대해"), SLEEP("잠"), SETTINGS("설정")
}

/** 글을 적는 중인 일 */
private enum class Mode { NONE, TALK, HOMEWORK, SCRIPT_OWN, DECIDE }

/**
 * 정령 무대: 정령이 화면 가운데 서 있고, 아래 말풍선에 한 번에 한마디씩 한다.
 * 버튼은 셋뿐이다. 지금 말에 대한 대답, 오늘 할 일, 말 걸기.
 * 위로 밀면 기록, 아래로 밀면 지난 얘기, 왼쪽으로 밀면 나에 대해.
 */
@Composable
fun StageScreen(
    tick: Int, now: () -> LocalDateTime = { LocalDateTime.now() },
    mealAsk: MealKind? = null, onMealAsked: () -> Unit = {}, onOpen: (Screen) -> Unit = {},
) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var snap by remember { mutableStateOf<SpiritData.Snapshot?>(null) }
    var dataVer by remember { mutableIntStateOf(0) }
    var queueVer by remember { mutableIntStateOf(0) }
    var cheer by remember { mutableIntStateOf(0) }
    var made by remember { mutableStateOf<Say?>(null) }
    var fixVer by remember { mutableIntStateOf(0) }
    var fixing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(store.spiritName) }
    var showGains by remember { mutableStateOf(false) }

    // 순서 밖에서 지금 대답으로 끼워 넣는 말
    var reply by remember { mutableStateOf<Beat?>(null) }
    val shoot = rememberMealCamera { k -> dataVer++; reply = Beat(BeatKind.LINE, MealCalc.thanks(k)) }
    LaunchedEffect(mealAsk) { if (mealAsk != null) { onMealAsked(); shoot(mealAsk) } }
    LaunchedEffect(tick, dataVer) {
        val t = now()
        snap = withContext(Dispatchers.IO) {
            store.settlePlans(t)
            if (store.autoPlanned != t.toLocalDate().toString() && store.subjects().isNotEmpty()) {
                val ev = Cal.today(ctx, store, t.toLocalDate())
                made = AutoPlan.madeLine(store.makeToday(t, ev), ev)
            }
            SpiritData.snapshot(store, t)
        }
        if ((snap?.gained ?: 0) > 0) cheer++
    }
    val s = snap ?: run { Box(Modifier.fillMaxSize()); return }
    val stage = SpiritCalc.stageIndex(s.total)
    val fixes = remember(fixVer) { store.voiceFixes() }

    // 한마디씩 나올 순서. 처음부터를 누를 때만 새로 짠다
    val beats = remember(queueVer, s.today.date) {
        val t0 = now()
        val todayThoughts = Cbt.thoughts(s.today.written)
        val feel = s.today.written.lastOrNull()?.let { Cbt.feeling(it.text) }?.let { (f, strong) -> Cbt.feelingLine(f, strong, s.lateLastNight) }
        val extra = s.cbt?.let { Cbt.extraLine(it, store.script, todayThoughts, store.experiments(), feel, s.life, s.today.date) }
        val bed = store.bedtime.let { b ->
            val h = if (b.hour % 12 == 0) 12 else b.hour % 12
            when (b.minute) { 0 -> "${h}시"; 30 -> "${h}시 반"; else -> "${h}시 ${b.minute}분" }
        }
        val firmAll = (s.cbt?.thoughts?.count { it.distortion == Distortion.OVERGENERAL } ?: 0) >= 3
        val day = SpiritCalc.lines(t0, s.today, s.yesterday, s.peopleDaysRecent, null, extra, store.situation(s.today.date),
            s.lateRun, bed, firmAll)
            .filterNot { it.key.startsWith("script.old") }
        val mealDue = MealCalc.due(s.today.notes, t0)
        val blocks = store.planBlocks(t0.toLocalDate())
        val recent = todayThoughts.maxByOrNull { it.time } ?: Cbt.thoughts(s.yesterday.written).maxByOrNull { it.time }
        StageCalc.beats(StageInput(
            now = t0, today = s.today.date, dayLines = day,
            meal = if (store.mealAsk) mealDue else null,
            mealAgain = mealDue != null && t0.toLocalTime().isAfter(mealDue.ask.plusMinutes(MealCalc.AGAIN_MIN)),
            studyOpen = store.studyOpen("manual"),
            planNow = PlannerCalc.current(blocks, t0),
            plansToday = blocks.size,
            nextPlan = blocks.firstOrNull { it.from.isAfter(t0) },
            made = made,
            hasSubjects = store.subjects().isNotEmpty(),
            experiments = store.experiments(),
            expPlan = s.cbt?.let { Cbt.proposal(it, recent) },
            homework = store.homework,
            read = s.cbt,
            script = store.script,
            missed = store.planBlocks(t0.toLocalDate().minusDays(1)).let { y ->
                val all = store.studyAll(t0)
                y.firstOrNull { PlannerCalc.result(it, all, t0).state == PlanResult.State.MISSED }
            },
            firstToday = blocks.firstOrNull { it.from.isAfter(t0) },
        ))
    }
    var idx by remember(beats) { mutableIntStateOf(0) }
    var mode by remember { mutableStateOf(Mode.NONE) }
    var input by remember { mutableStateOf("") }
    var pendingGoal by remember { mutableStateOf("") }   // 같이 고치는 중인 목표 글
    var coached by remember { mutableStateOf(false) }    // 한 번이라도 같이 고쳤는지
    var habit by remember { mutableStateOf<Distortion?>(null) }

    val beat = reply ?: beats[idx.coerceIn(0, beats.lastIndex)]
    val said = Voice.apply(listOf(beat.say), fixes).first()
    LaunchedEffect(said.text) {
        if (beat.kind != BeatKind.END) withContext(Dispatchers.IO) { store.logSpoken(SpokenLine(LocalDateTime.now(), said.key, said.text)) }
    }

    fun me(text: String) = store.logSpoken(SpokenLine(LocalDateTime.now(), "me", text))
    fun next() { reply = null; if (idx < beats.lastIndex) idx++ }
    fun say(x: Say, acts: List<String> = emptyList(), kind: BeatKind = BeatKind.LINE) { reply = Beat(kind, x, acts) }
    val today = s.today.date

    /** 같이 고치는 목표: 빠진 게 있으면 고친 문장을 내밀고, 다 됐으면 저장 */
    fun coachGoal(text: String) {
        pendingGoal = text
        val step = when (mode) {
            Mode.DECIDE -> GoalCheck.decision(text)
            Mode.HOMEWORK -> GoalCheck.coach(text, GoalCheck.Kind.HABIT, AutoPlan.hint(store.subjects()))
            else -> null
        }
        if (step != null) { coached = true; reply = Beat(BeatKind.COACH, step.say, listOf("그렇게 할게", "내가 고칠게")); return }
        // 같이 고쳐서 통과하면 먼저 '그래, 이 정도면 된다.'
        fun passed(x: Say) = if (coached) x.copy(key = x.key + ".ok", text = GoalCheck.OK.text + " " + x.text.removePrefix("좋아, ")) else x
        when (mode) {
            Mode.HOMEWORK -> {
                store.homework = Homework(System.currentTimeMillis(), today, habit?.habit ?: "그 버릇", text)
                say(passed(StageCalc.homeworkSet(text)))
            }
            Mode.DECIDE -> {
                store.script = store.script.copy(decision = text, decidedAt = LocalDateTime.now().withNano(0).toString())
                say(passed(StageCalc.decided(text)))
            }
            else -> {}
        }
        mode = Mode.NONE; input = ""; coached = false; dataVer++
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty()) return
        me(text)
        when (mode) {
            Mode.TALK -> {
                store.saveNote(Note(System.currentTimeMillis(), LocalDateTime.now().withSecond(0).withNano(0), text))
                say(StageCalc.talkBack(text, s.lateLastNight)); mode = Mode.NONE; input = ""; dataVer++
            }
            Mode.SCRIPT_OWN -> {
                store.script = store.script.copy(own = text)
                reply = Beat(BeatKind.SCRIPT_DECIDE, StageCalc.decideAsk(text), listOf("새 약속 쓰기")); mode = Mode.NONE; input = ""
            }
            Mode.HOMEWORK, Mode.DECIDE -> coachGoal(text)
            Mode.NONE -> {}
        }
    }

    fun act(label: String) {
        if (label != "알았어") me(label)
        val b = beat
        when (b.kind) {
            BeatKind.MEAL -> when (label) {
                "사진 찍기" -> b.meal?.let(shoot)
                // 다시 말했는데 아직이면 넘어가지 않는다. 먹고 와서 처음부터
                "먹고 올게" -> reply = Beat(BeatKind.END, Say("meal.go", "갔다 와. 사진 기다릴게."), listOf("처음부터"))
                else -> next()
            }
            BeatKind.STUDY_OPEN -> {
                val open = store.studyOpen("manual")
                val end = LocalDateTime.now()
                if (open != null && end.isAfter(open)) store.addStudySession(open, end)
                store.setStudyOpen("manual", null); store.settlePlans(end)
                val m = if (open == null) 0 else Duration.between(open, end).toMinutes().toInt()
                say(Say("stage.study.done", "수고했어. ${HabitCalc.minText(m)} 했네. 다 힘으로 들어가.", mapOf("min" to "$m"))); dataVer++
            }
            BeatKind.PLAN_NOW -> {
                store.setStudyOpen("manual", LocalDateTime.now())
                say(Say("stage.plan.started", "좋아, 시작했어. 끝나면 와서 말해 줘.")); dataVer++
            }
            BeatKind.PLAN_NONE -> onOpen(Screen.PLAN)
            BeatKind.EXP_ASK -> b.exp?.let { e ->
                if (label == "했어") reply = Beat(BeatKind.EXP_HOW, StageCalc.expHow(e), listOf("생각보다 괜찮았어", "생각대로였어"), exp = e)
                else { val r = e.copy(done = false); store.saveExperiment(r); say(Cbt.resultLine(r)); dataVer++ }
            }
            BeatKind.EXP_HOW -> b.exp?.let { e ->
                val r = e.copy(done = true, better = label == "생각보다 괜찮았어"); store.saveExperiment(r); say(Cbt.resultLine(r)); dataVer++
            }
            BeatKind.EXP_OFFER -> b.plan?.let { p ->
                store.saveExperiment(Experiment(System.currentTimeMillis(), today, p.group, p.task, p.predict))
                say(Say("stage.exp.set", "좋아. '${p.task}'. 내일 어땠는지 물어볼게.", mapOf("task" to p.task))); dataVer++
            }
            BeatKind.HW_ASK -> store.homework?.let { h ->
                val n = if (label == "했어") h.copy(done = h.done + today) else h.copy(missed = h.missed + today)
                store.homework = n; say(HomeworkCalc.answered(n, today)); dataVer++
            }
            BeatKind.HW_END -> { store.homework?.let { store.homework = it.copy(closed = true) }; next(); dataVer++ }
            BeatKind.HW_OFFER -> { habit = b.habit; mode = Mode.HOMEWORK; input = ""; say(StageCalc.homeworkAsk()) }
            BeatKind.SCRIPT_GUESS -> {
                if (label == "맞는 것 같아") {
                    store.script = store.script.copy(agreed = true)
                    reply = Beat(BeatKind.SCRIPT_DECIDE, StageCalc.decideAsk(s.cbt?.theme?.script ?: "그 각본"), listOf("새 약속 쓰기"))
                } else { store.script = store.script.copy(agreed = false); mode = Mode.SCRIPT_OWN; input = ""; say(StageCalc.ownAsk()) }
            }
            BeatKind.SCRIPT_DECIDE -> { mode = Mode.DECIDE; input = ""; say(Say("stage.script.write", "한 줄로 써 봐. '내 인생은 …' 하고.")) }
            BeatKind.COACH -> {
                if (label == "그렇게 할게") {
                    val step = if (mode == Mode.DECIDE) GoalCheck.decision(pendingGoal)
                        else GoalCheck.coach(pendingGoal, GoalCheck.Kind.HABIT, AutoPlan.hint(store.subjects()))
                    val fixed = step?.fix ?: pendingGoal
                    input = fixed
                    coachGoal(fixed)
                } else { input = pendingGoal; reply = Beat(BeatKind.LINE, Say("stage.coach.edit", "그럼 직접 고쳐 봐. 내가 다시 볼게.")) }
            }
            BeatKind.END -> { reply = null; made = null; queueVer++ }
            else -> next()
        }
    }

    var drag by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { drag = Offset.Zero },
                onDragEnd = {
                    val (dx, dy) = drag
                    when {
                        abs(dy) > abs(dx) && dy < -120 -> onOpen(Screen.RECORD)
                        abs(dy) > abs(dx) && dy > 120 -> onOpen(Screen.HISTORY)
                        abs(dx) > abs(dy) && dx < -120 -> onOpen(Screen.ABOUT)
                    }
                },
            ) { c, a -> c.consume(); drag += a }
        }
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            StageTop(stage, s.total, name, onName = { renaming = true }, onPower = { showGains = !showGains },
                onSleep = { onOpen(Screen.SLEEP) }, onSettings = { onOpen(Screen.SETTINGS) })
            Text("⌄ 지난 얘기", style = Type.small, color = TextLo, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { onOpen(Screen.HISTORY) }.padding(vertical = 2.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                SpiritOnStage(stage, cheer, Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { cheer++ })
                Text("‹ 나에 대해", style = Type.small, color = TextLo,
                    modifier = Modifier.align(Alignment.CenterEnd).clickable { onOpen(Screen.ABOUT) }.padding(vertical = 8.dp))
                if (showGains) GainsCard(s, Modifier.align(Alignment.TopCenter))
            }
            Bubble(said.text, onTap = { if (mode == Mode.NONE && beat.kind != BeatKind.END && !(beat.kind == BeatKind.MEAL && "먹고 올게" in beat.acts)) next() }, onFix = { fixing = true })
            Spacer(Modifier.height(12.dp))
            if (mode != Mode.NONE && beat.kind != BeatKind.COACH) {
                InputRow(input, onChange = { input = it }, onSend = ::send, onCancel = { mode = Mode.NONE; input = ""; reply = null },
                    hint = when (mode) {
                        Mode.TALK -> "아무거나. 지금 든 생각, 있었던 일"
                        Mode.HOMEWORK -> "예: 그 생각 나오면 증거 하나 적기"
                        Mode.SCRIPT_OWN -> "내 인생은 …"
                        else -> "내 인생은 …"
                    })
            } else {
                val acts = beat.acts.ifEmpty { listOf("알았어") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    acts.forEachIndexed { i, a ->
                        Button(
                            onClick = { act(a) }, modifier = Modifier.weight(1f).height(54.dp), shape = RoundedCornerShape(18.dp),
                            colors = if (i == 0) ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)
                                else ButtonDefaults.buttonColors(containerColor = PanelHi, contentColor = TextHi),
                            elevation = null,
                        ) { Text(a, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onOpen(Screen.PLAN) }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("오늘 할 일", color = TextHi)
                }
                OutlinedButton(onClick = { mode = Mode.TALK; input = ""; say(StageCalc.talkOpen()) }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("말 걸기", color = TextHi)
                }
            }
            Text("⌃ 기록", style = Type.small, color = TextLo, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { onOpen(Screen.RECORD) }.padding(vertical = 8.dp))
        }
    }

    if (fixing) VoiceFixDialog(listOf(said),
        onSave = { x, mine -> store.addVoiceFix(x, mine); fixing = false; fixVer++ },
        onDismiss = { fixing = false })
    if (renaming) {
        var t by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("정령 이름") },
            text = { OutlinedTextField(t, { t = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { store.spiritName = t; name = store.spiritName; renaming = false }) { Text("저장") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("취소") } },
        )
    }
}

@Composable
private fun StageTop(stage: Int, total: Int, name: String, onName: () -> Unit, onPower: () -> Unit, onSleep: () -> Unit, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Lv.${stage + 1}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = OnAccent,
            modifier = Modifier.background(Accent, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp))
        Spacer(Modifier.width(8.dp))
        Text(name, style = Type.body, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = onName))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).clickable(onClick = onPower)) {
            LinearProgressIndicator(
                progress = { SpiritCalc.progress(total) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)),
                color = Accent, trackColor = PanelHi, drawStopIndicator = {}, gapSize = 0.dp,
            )
            Text("힘 $total" + (SpiritCalc.toNext(total)?.let { " · 다음까지 $it" } ?: " · 다 자람"), fontSize = 11.sp, color = TextLo)
        }
        IconButton(onClick = onSleep) { Icon(Icons.Rounded.Bedtime, "잠", tint = TextMid) }
        IconButton(onClick = onSettings) { Icon(Icons.Rounded.Tune, "설정", tint = TextMid) }
    }
}

/** 정령: VRoid 파일이 있으면 3D, 없으면 그린 정령 */
@Composable
private fun SpiritOnStage(stage: Int, cheer: Int, modifier: Modifier) {
    val ctx = LocalContext.current
    val anim = rememberInfiniteTransition(label = "glow")
    val pulse by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(3400), RepeatMode.Reverse), label = "pulse")
    val kind = remember(stage) { SpiritModels.forStage(ctx, stage) }
    var model by remember { mutableStateOf<SpiritModels.Loaded?>(null) }
    LaunchedEffect(kind) { model = if (kind == null || !Filament3D.ready) null else withContext(Dispatchers.IO) { SpiritModels.load(ctx, kind) } }
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) { stageGlow(stage, pulse) }
        val m = model
        if (m != null) key(m.key) { Spirit3D(m, 1f, cheer, Modifier.fillMaxSize()) }
        else SpiritFigure(stage, cheer, Modifier.fillMaxSize().padding(vertical = 6.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(text: String, onTap: () -> Unit, onFix: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 96.dp)
            .background(Panel, RoundedCornerShape(24.dp)).border(1.dp, Line, RoundedCornerShape(24.dp))
            .combinedClickable(onClick = onTap, onLongClick = onFix)
            .padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
    ) {
        Text(text, style = Type.body.copy(fontSize = 17.sp, lineHeight = 26.sp))
        Text("그거 아니거든", style = Type.small, color = TextLo,
            modifier = Modifier.align(Alignment.End).clickable(onClick = onFix).padding(4.dp))
    }
}

@Composable
private fun InputRow(value: String, onChange: (String) -> Unit, onSend: () -> Unit, onCancel: () -> Unit, hint: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value, onChange, modifier = Modifier.fillMaxWidth(), colors = nightFieldColors(), textStyle = Type.body,
            placeholder = { Text(hint, style = Type.small) }, minLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onSend, modifier = Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)) { Text("보내기", fontWeight = FontWeight.Bold) }
            TextButton(onClick = onCancel) { Text("그만", color = TextMid) }
        }
    }
}

@Composable
private fun GainsCard(s: SpiritData.Snapshot, modifier: Modifier) {
    NightPanel(modifier.padding(top = 8.dp)) {
        Text("오늘 받은 힘", style = Type.head)
        val gains = SpiritCalc.gains(s.today)
        if (gains.isEmpty()) Text("아직 없어. 하나만 하자.", style = Type.small)
        gains.forEach { g ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(g.feed.what, style = Type.body, modifier = Modifier.weight(1f))
                Text("+${g.points}", color = Accent, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ───────────────────────── 지난 얘기 ─────────────────────────

/** 정령이 한 말과 그때 내가 한 대답이 날마다 쌓인다 */
@Composable
fun HistoryScreen(tick: Int) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var ver by remember { mutableIntStateOf(0) }
    val log = remember(tick, ver) { store.spiritLog() }
    val fixes = remember(ver) { store.voiceFixes() }
    var fixing by remember { mutableStateOf<SpokenLine?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (log.isEmpty()) Text("아직 나눈 얘기가 없어.", style = Type.small)
        log.groupBy { it.time.toLocalDate() }.toSortedMap(compareByDescending { it }).forEach { (d, l) ->
            Text(dayTitle(d), style = Type.head, modifier = Modifier.padding(top = 10.dp))
            l.forEach { x ->
                val mine = x.key == "me"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Column(
                        Modifier.fillMaxWidth(if (mine) 0.7f else 0.88f)
                            .background(if (mine) Accent.copy(alpha = 0.18f) else Panel, RoundedCornerShape(16.dp))
                            .clickable(enabled = !mine) { fixing = x }.padding(12.dp)
                    ) {
                        Text(x.text, style = Type.body)
                        Text(UsageCalc.clock(x.time), fontSize = 11.sp, color = TextLo)
                    }
                }
            }
        }
        if (fixes.isNotEmpty()) {
            Text("고쳐 준 말", style = Type.head, modifier = Modifier.padding(top = 12.dp))
            VoiceFixesList(fixes, onDelete = { store.deleteVoiceFix(it.at); ver++ })
        }
        Text("정령 말을 누르면 '그거 아니거든'으로 말투를 고칠 수 있어요.", style = Type.small)
        Spacer(Modifier.height(16.dp))
    }
    fixing?.let { x ->
        VoiceFixDialog(listOf(Say(x.key, x.text)), onSave = { say, mine -> store.addVoiceFix(say, mine); fixing = null; ver++ }, onDismiss = { fixing = null })
    }
}

private fun dayTitle(d: LocalDate): String {
    val diff = LocalDate.now().toEpochDay() - d.toEpochDay()
    return when (diff) { 0L -> "오늘"; 1L -> "어제"; else -> "${d.monthValue}월 ${d.dayOfMonth}일" }
}

// ───────────────────────── 나에 대해 ─────────────────────────

/** 심리검사와 지난 이야기. 정령이 믿음과 옛 각본 얘기를 할 때 여기서 따온다 */
@Composable
fun AboutScreen(tick: Int) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var ver by remember { mutableIntStateOf(0) }
    val docs = remember(tick, ver) { store.docs() }
    var open by remember { mutableStateOf<String?>(null) }
    var read by remember { mutableStateOf<CbtRead?>(null) }
    LaunchedEffect(tick, ver) { read = withContext(Dispatchers.IO) { SpiritData.cbtRead(store, LocalDateTime.now()) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val r = read
        Text(
            when {
                r?.lifeQuote != null && r.theme != null -> "네가 써 둔 거에 '${r.lifeQuote}' 있잖아. 요즘 쓰는 '${r.theme.belief}'라는 말이랑 이어져 보여서 내가 자꾸 그 얘기 하는 거야."
                docs.isEmpty() -> "심리검사 결과나 지난 이야기 넣어 주면 너를 더 잘 알 수 있어. 네 말 그대로 기억해 둘게."
                else -> "여기 적어 준 거 다 읽었어. 믿음이랑 옛 각본 얘기할 때 같이 볼게."
            }, style = Type.body,
        )
        listOf(BgDoc.TEST to "심리검사", BgDoc.LIFE to "지난 이야기").forEach { (kind, label) ->
            val mine = docs.filter { it.kind == kind }
            NightPanel(Modifier.clickable { open = kind }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = Type.head, modifier = Modifier.weight(1f))
                    Text("${mine.size}개 ›", color = Accent, fontWeight = FontWeight.SemiBold)
                }
                mine.take(3).forEach { d ->
                    Spacer(Modifier.height(8.dp))
                    Text(d.title.ifBlank { "(제목 없음)" }, style = Type.body)
                    if (d.text.isNotBlank()) Text(d.text.take(60), style = Type.small, maxLines = 2)
                }
                if (mine.isEmpty()) Text(if (kind == BgDoc.TEST) "검사 이름이랑 점수, 해석을 넣어 두면 돼요." else "어릴 때부터 지금까지, 기억나는 일을 편하게 써요.", style = Type.small)
            }
        }
        Text("아주 민감한 정보라 휴대폰 안에 저장해요. 드라이브 보내기를 켠 경우에만 드라이브로 올라가요.", style = Type.small)
        Spacer(Modifier.height(16.dp))
    }
    open?.let { kind -> DocsScreen(kind, store, onClose = { open = null; ver++ }) }
}
