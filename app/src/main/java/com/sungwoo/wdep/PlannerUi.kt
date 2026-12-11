package com.sungwoo.wdep

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

private val DAY_NAMES = listOf("월", "화", "수", "목", "금", "토", "일")

/**
 * 오늘 할 일. 과목(시험일·범위), 요일별 공부 시간, 캘린더 일정으로 매일 알아서 짠다.
 * 지금 할 칸이 빛나고, 직접 고치거나 넣으면 정령이 좋은 목표가 될 때까지 같이 고친다.
 */
@Composable
internal fun PlannerTab(tick: Int, now: () -> LocalDateTime = { LocalDateTime.now() }) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var changed by remember { mutableIntStateOf(0) }
    val t = remember(tick, changed) { now() }
    val today = t.toLocalDate()
    var made by remember { mutableStateOf<Say?>(null) }
    val events = remember(tick, changed) { Cal.today(ctx, store, today) }
    LaunchedEffect(tick) {
        if (store.autoPlanned != today.toString() && store.subjects().isNotEmpty()) {
            made = AutoPlan.madeLine(store.makeToday(now(), Cal.today(ctx, store, today)), Cal.today(ctx, store, today)); changed++
        }
    }
    val blocks = remember(tick, changed) { store.planBlocks(today) }
    val subjects = remember(tick, changed) { store.subjects() }
    val all = remember(tick, changed) { store.studyAll(t) }
    val results = blocks.map { PlannerCalc.result(it, all, t) }
    val open = remember(tick, changed) { store.studyOpen("manual") }
    var editing by remember { mutableStateOf<PlanBlock?>(null) }
    var setup by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val done = results.count { it.state == PlanResult.State.DONE }
        val finished = results.count { it.state != PlanResult.State.UPCOMING && it.state != PlanResult.State.NOW }
        Text(
            made?.text ?: when {
                subjects.isEmpty() && blocks.isEmpty() -> "과목부터 넣어 줘. 시험 날이랑 범위 알려 주면 오늘 할 일은 내가 알아서 짠다."
                blocks.isEmpty() -> "오늘은 공부 칸이 없네. 다시 짜 달라고 하든지, 직접 넣든지."
                finished == 0 -> "${blocks.size}개 있다. 그 시간에 딴짓하면 나 나간다?"
                else -> "${finished}개 중에 ${done}개 지켰다."
            },
            style = Type.body,
        )

        // 공부 시작과 끝
        PlanCardBox {
            if (open == null) {
                val cur = PlannerCalc.current(blocks, t)
                Text(if (cur != null) "지금 ${cur.label.ifBlank { "공부" }} 할 시간" else "시작할 때 눌러",
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { store.setStudyOpen("manual", LocalDateTime.now()); changed++ },
                    modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                ) { Text("공부 시작", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
            } else {
                val mins = Duration.between(open, t).toMinutes().coerceAtLeast(0)
                Text("${UsageCalc.clock(open)}부터 공부 중, ${HabitCalc.minText(mins.toInt())}째",
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val end = LocalDateTime.now()
                        if (end.isAfter(open)) store.addStudySession(open, end)
                        store.setStudyOpen("manual", null); store.settlePlans(LocalDateTime.now()); changed++
                    },
                    modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PanelHi, contentColor = TextHi),
                ) { Text("공부 끝", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
            }
        }

        // 오늘 칸과 일정 (시간 순서)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val rows = results.map { it.block.from to it } + events.map { it.start to it }
            if (rows.isEmpty()) Text("적어 둔 거 없음", style = Type.small)
            rows.sortedBy { it.first }.forEach { (_, r) ->
                when (r) {
                    is PlanResult -> PlanRow(r, onEdit = { editing = r.block })
                    is CalEvent -> EventRow(r)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("+ 넣기") {
                val last = blocks.lastOrNull()
                val s = last?.end ?: LocalTime.of(t.hour, 0).plusHours(1)
                editing = PlanBlock(0L, today, s, s.plusMinutes(50), "")
            }
            if (subjects.isNotEmpty()) PillButton("다시 짜 줘") {
                made = AutoPlan.madeLine(store.makeToday(LocalDateTime.now(), Cal.today(ctx, store, today)), Cal.today(ctx, store, today)); changed++
            }
            PillButton("과목·시간") { setup = true }
        }

        // 과목 진도
        if (subjects.isNotEmpty()) PlanCardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("과목 진도", style = Type.head, modifier = Modifier.weight(1f))
                GoalInfoLink()
            }
            subjects.sortedBy { it.deadline ?: LocalDate.MAX }.forEach { s -> SubjectProgress(s, today) }
        }
        Text(
            "계획한 시간에 다른 앱을 10분 넘게 쓰면 정령이 그 앱 위로 나와요. 칸을 지키면 그만큼 과목 진도가 올라가고, 다음 날은 그다음 범위부터 짜요.",
            style = Type.small,
        )
        Spacer(Modifier.height(12.dp))
    }

    editing?.let { b ->
        PlanEditDialog(b, AutoPlan.hint(subjects, UsageCalc.clock(t.plusHours(1).withMinute(0))),
            onSave = { nb -> store.savePlanBlock(if (nb.id == 0L) nb.copy(id = System.currentTimeMillis()) else nb); editing = null; changed++ },
            onDelete = if (b.id != 0L) ({ store.deletePlanBlock(b.id); editing = null; changed++ }) else null,
            onDismiss = { editing = null })
    }
    if (setup) PlanSetupDialog(store, onClose = { setup = false; changed++ })
}

@Composable
private fun PlanCardBox(content: @Composable ColumnScope.() -> Unit) {
    NightPanel(Modifier.fillMaxWidth(), content = content)
}

@Composable
private fun PlanRow(r: PlanResult, onEdit: () -> Unit) {
    val b = r.block
    val (label, color) = when (r.state) {
        PlanResult.State.UPCOMING -> "예정" to TextMid
        PlanResult.State.NOW -> "지금" to Accent
        PlanResult.State.DONE -> "지킴" to Color(0xFF4ADE9A)
        PlanResult.State.PARTLY -> "조금 함" to Color(0xFFFFB067)
        PlanResult.State.MISSED -> "못 함" to Warn
    }
    val now = r.state == PlanResult.State.NOW
    Row(
        Modifier.fillMaxWidth()
            .background(if (now) Accent.copy(alpha = 0.16f) else Panel, RoundedCornerShape(18.dp))
            .border(if (now) 1.5.dp else 1.dp, if (now) Accent else Line, RoundedCornerShape(18.dp))
            .clickable(onClick = onEdit).padding(horizontal = 16.dp, vertical = if (now) 18.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(78.dp)) {
            Text(UsageCalc.clock(b.from), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
            Text("~ " + UsageCalc.clock(b.to), fontSize = 13.sp, color = TextMid)
        }
        Column(Modifier.weight(1f)) {
            Text(b.label.ifBlank { "공부" }, fontSize = if (now) 18.sp else 16.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
            val sub = if (r.state == PlanResult.State.UPCOMING) "${HabitCalc.minText(b.minutes)}${if (b.auto) " · 내가 짬" else ""}"
            else "${HabitCalc.minText(b.minutes)} 중 ${HabitCalc.minText(r.studied)} 공부"
            Text(sub, fontSize = 13.sp, color = TextMid)
        }
        Box(Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color)
        }
    }
}

@Composable
private fun EventRow(e: CalEvent) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(78.dp)) {
            Text(UsageCalc.clock(e.start), fontSize = 14.sp, color = TextLo)
            Text("~ " + UsageCalc.clock(e.end), fontSize = 12.sp, color = TextLo)
        }
        Text(e.title, fontSize = 14.sp, color = TextMid, modifier = Modifier.weight(1f))
        Text("일정", fontSize = 12.sp, color = TextLo)
    }
}

@Composable
private fun SubjectProgress(s: Subject, today: LocalDate) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row {
            Text(s.name, style = Type.body, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            val d = s.deadline?.let { ChronoUnit.DAYS.between(today, it) }
            Text("${s.done}/${s.total}${s.unit}" + (if (d != null) " · " + (if (d > 0) "D-$d" else if (d == 0L) "오늘 시험" else "끝남") else ""),
                style = Type.small)
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { if (s.total == 0) 0f else s.done.toFloat() / s.total },
            modifier = Modifier.fillMaxWidth().height(6.dp), color = Accent, trackColor = PanelHi, drawStopIndicator = {}, gapSize = 0.dp,
        )
    }
}

/** 정령이 고친 문장을 내밀고, 받거나 직접 고치거나 */
@Composable
internal fun CoachBox(step: GoalCheck.Step?, passed: Boolean, onTake: () -> Unit) {
    if (step == null && !passed) return
    Column(
        Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(step?.say?.text ?: GoalCheck.OK.text, style = Type.body)
        if (step != null) PillButton("그렇게 할게", primary = true, onClick = onTake)
    }
}

@Composable
private fun PlanEditDialog(b: PlanBlock, hint: GoalCheck.Hint, onSave: (PlanBlock) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(b.label) }
    var start by remember { mutableStateOf(b.start) }
    var end by remember { mutableStateOf(b.end) }
    var step by remember { mutableStateOf<GoalCheck.Step?>(null) }
    var passed by remember { mutableStateOf(false) }
    fun pick(init: LocalTime, title: String, set: (LocalTime) -> Unit) {
        TimePickerDialog(ctx, { _, h, m -> set(LocalTime.of(h, m)) }, init.hour, init.minute, false)
            .apply { setTitle(title) }.show()
    }
    fun built() = if (text.trim() == b.label) b.copy(start = start, end = end)
        else b.copy(subject = text.trim(), task = "", subjectId = 0, amount = 0, auto = false, start = start, end = end)
    fun check() { val nb = built(); step = GoalCheck.plan(text, nb.minutes, hint); passed = step == null }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (b.id == 0L) "할 일 넣기" else "할 일 고치기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(text, { text = it; step = null; passed = false }, label = { Text("뭐 할 건데") },
                    placeholder = { Text("예: 통계 3장 끝내기") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pick(start, "시작 시각") { start = it; step = null; passed = false } }, modifier = Modifier.weight(1f)) { Text("시작 " + UsageCalc.clock(b.date.atTime(start))) }
                    OutlinedButton(onClick = { pick(end, "끝 시각") { end = it; step = null; passed = false } }, modifier = Modifier.weight(1f)) { Text("끝 " + UsageCalc.clock(b.date.atTime(end))) }
                }
                if (end == start) Text("시작이랑 끝이 같잖아", fontSize = 13.sp, color = Warn)
                else if (!end.isAfter(start)) Text("밤 넘겨서 다음 날 ${UsageCalc.clock(b.date.atTime(end))}까지", fontSize = 13.sp, color = TextMid)
                CoachBox(step, passed) {
                    val s = step ?: return@CoachBox
                    text = s.fix
                    s.fixMinutes?.let { end = start.plusMinutes(it.toLong()) }
                    check()
                }
            }
        },
        confirmButton = {
            TextButton(enabled = end != start, onClick = {
                if (step == null && !passed) { check(); if (passed) onSave(built()) }
                else onSave(built())
            }) { Text(if (step != null) "내 말대로 저장" else "저장") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("지우기", color = Warn) }
                TextButton(onClick = onDismiss) { Text("취소") }
            }
        },
    )
}

/** 과목(시험일·범위)과 요일별 공부 시간, 캘린더 */
@Composable
private fun PlanSetupDialog(store: Store, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var ver by remember { mutableIntStateOf(0) }
    val subjects = remember(ver) { store.subjects() }
    val slots = remember(ver) { store.weekSlots() }
    var subj by remember { mutableStateOf<Subject?>(null) }
    var slot by remember { mutableStateOf<WeekSlot?>(null) }
    var cal by remember { mutableStateOf(store.calendarOn && Cal.allowed(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        store.calendarOn = ok; cal = ok
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("과목·시간") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("과목", style = Type.head)
                if (subjects.isEmpty()) Text("시험 날이랑 범위를 넣으면 남은 날로 나눠서 매일 짠다.", style = Type.small)
                subjects.forEach { s ->
                    Row(Modifier.fillMaxWidth().clickable { subj = s }.padding(vertical = 6.dp)) {
                        Text(s.name, style = Type.body, modifier = Modifier.weight(1f))
                        Text("${s.done}/${s.total}${s.unit}" + (s.deadline?.let { " · ${it.monthValue}/${it.dayOfMonth}" } ?: ""), style = Type.small)
                    }
                }
                TextButton(onClick = { subj = Subject(0, "") }, contentPadding = PaddingValues(0.dp)) { Text("+ 과목") }
                HorizontalDivider(color = Line)
                Text("요일별 공부 시간", style = Type.head)
                if (slots.isEmpty()) Text("안 넣으면 매일 저녁 7시부터 9시까지로 짠다.", style = Type.small)
                slots.forEach { w ->
                    Row(Modifier.fillMaxWidth().clickable { slot = w }.padding(vertical = 6.dp)) {
                        Text(DAY_NAMES[w.day - 1], style = Type.body, modifier = Modifier.width(32.dp))
                        Text("${w.start} ~ ${w.end}", style = Type.body)
                    }
                }
                TextButton(onClick = { slot = WeekSlot(0, 1, LocalTime.of(19, 0), LocalTime.of(21, 0)) }, contentPadding = PaddingValues(0.dp)) { Text("+ 시간") }
                HorizontalDivider(color = Line)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("캘린더 일정 피하기", style = Type.body)
                        Text("수업이나 약속 시간에는 공부 칸을 안 넣는다. 일정은 읽기만 한다.", style = Type.small)
                    }
                    Switch(cal, { on ->
                        if (!on) { store.calendarOn = false; cal = false }
                        else if (Cal.allowed(ctx)) { store.calendarOn = true; cal = true }
                        else ask.launch(Manifest.permission.READ_CALENDAR)
                    })
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("닫기") } },
    )
    subj?.let { s ->
        SubjectDialog(s, onSave = { n -> store.saveSubject(if (n.id == 0L) n.copy(id = System.currentTimeMillis()) else n); store.autoPlanned = ""; subj = null; ver++ },
            onDelete = if (s.id != 0L) ({ store.deleteSubject(s.id); subj = null; ver++ }) else null,
            onDismiss = { subj = null })
    }
    slot?.let { w ->
        SlotDialog(w, onSave = { n -> store.saveWeekSlots(store.weekSlots().filter { it.id != n.id } + (if (n.id == 0L) n.copy(id = System.currentTimeMillis()) else n)); store.autoPlanned = ""; slot = null; ver++ },
            onDelete = if (w.id != 0L) ({ store.saveWeekSlots(store.weekSlots().filter { it.id != w.id }); slot = null; ver++ }) else null,
            onDismiss = { slot = null })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectDialog(s: Subject, onSave: (Subject) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(s.name) }
    var deadline by remember { mutableStateOf(s.deadline) }
    var unit by remember { mutableStateOf(s.unit) }
    var total by remember { mutableStateOf(s.total.toString()) }
    var done by remember { mutableStateOf(s.done.toString()) }
    var per by remember { mutableStateOf(s.perBlock.toString()) }
    val num = KeyboardOptions(keyboardType = KeyboardType.Number)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (s.id == 0L) "과목 넣기" else "과목 고치기") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("과목") }, placeholder = { Text("예: 통계") }, singleLine = true)
                OutlinedButton(onClick = {
                    val d = deadline ?: LocalDate.now().plusDays(14)
                    DatePickerDialog(ctx, { _, y, m, dd -> deadline = LocalDate.of(y, m + 1, dd) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                }) { Text(deadline?.let { "시험 ${it.monthValue}월 ${it.dayOfMonth}일" } ?: "시험 날 고르기") }
                Text("범위 단위", style = Type.small)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Subject.UNITS.forEach { u -> FilterChip(unit == u, { unit = u }, label = { Text(u) }) }
                }
                OutlinedTextField(total, { total = it.filter(Char::isDigit) }, label = { Text("전체 몇 $unit") }, keyboardOptions = num, singleLine = true)
                OutlinedTextField(done, { done = it.filter(Char::isDigit) }, label = { Text("이미 끝낸 $unit") }, keyboardOptions = num, singleLine = true)
                OutlinedTextField(per, { per = it.filter(Char::isDigit) }, label = { Text("50분에 몇 $unit 할 수 있어") }, keyboardOptions = num, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val t = total.toIntOrNull()?.coerceAtLeast(1) ?: 1
                onSave(s.copy(name = name.trim(), deadline = deadline, unit = unit, total = t,
                    done = (done.toIntOrNull() ?: 0).coerceIn(0, t), perBlock = (per.toIntOrNull() ?: 1).coerceAtLeast(1)))
            }) { Text("저장") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("지우기", color = Warn) }
                TextButton(onClick = onDismiss) { Text("취소") }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotDialog(w: WeekSlot, onSave: (WeekSlot) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var day by remember { mutableIntStateOf(w.day) }
    var start by remember { mutableStateOf(w.start) }
    var end by remember { mutableStateOf(w.end) }
    fun pick(init: LocalTime, set: (LocalTime) -> Unit) =
        TimePickerDialog(ctx, { _, h, m -> set(LocalTime.of(h, m)) }, init.hour, init.minute, false).show()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("공부 시간") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DAY_NAMES.forEachIndexed { i, n -> FilterChip(day == i + 1, { day = i + 1 }, label = { Text(n) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pick(start) { start = it } }, modifier = Modifier.weight(1f)) { Text("시작 $start") }
                    OutlinedButton(onClick = { pick(end) { end = it } }, modifier = Modifier.weight(1f)) { Text("끝 $end") }
                }
            }
        },
        confirmButton = { TextButton(enabled = start != end, onClick = { onSave(w.copy(day = day, start = start, end = end)) }) { Text("저장") } },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("지우기", color = Warn) }
                TextButton(onClick = onDismiss) { Text("취소") }
            }
        },
    )
}
