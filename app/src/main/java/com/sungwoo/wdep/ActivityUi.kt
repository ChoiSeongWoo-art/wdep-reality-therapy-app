package com.sungwoo.wdep

import android.app.TimePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.health.connect.client.PermissionController
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private const val DAYS_BACK = 60
private val AutoFill = Color(0x334FD1C5)   // 폰 사용 기록으로 자동으로 채운 칸
private val MyFill = PanelHi            // 직접 적은 칸
private val StudyFill = Color(0x45FFD98A)   // 공부 앱(열품타) 시간이 자동으로 들어간 칸
private val GridLine = Line
private val WEEK_MD = DateTimeFormatter.ofPattern("M월 d일")

/**
 * 활동 탭: 행동활성화 워크북의 '활동-기분기록지'.
 * 하루를 오전 6시부터 1시간 칸 24개로 나누고, 칸마다 활동과 기분(강도 0~10)을 적는다.
 * 활동 칸은 폰 사용 기록으로 자동으로 채워지고, 직접 고칠 수 있다. 기록은 이 휴대폰 안에만 저장한다.
 */
@Composable
fun ActivityTab(tick: Int) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var access by remember { mutableStateOf(Usage.hasAccess(ctx)) }
    var ver by remember { mutableIntStateOf(0) }
    var sleeps by remember { mutableStateOf<List<Seg>>(emptyList()) }
    var sleepReady by remember { mutableStateOf(true) }
    var heartReady by remember { mutableStateOf(true) }
    var heartAsk by remember { mutableIntStateOf(0) }
    val heartLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        heartAsk++
    }
    LaunchedEffect(tick, heartAsk) {
        access = Usage.hasAccess(ctx)
        if (access) {
            withContext(Dispatchers.IO) { runCatching { Usage.snapshot(ctx) } }
            ver++
        }
        // 갤럭시 워치 → 삼성 헬스 → 헬스 커넥트로 들어온 수면 기록 (수면 탭과 같은 방법으로 읽음)
        val granted = SleepRepo.granted(ctx)
        val ready = SleepRepo.state(ctx, granted) == HcState.READY
        sleepReady = ready
        sleeps = withContext(Dispatchers.IO) {
            runCatching {
                SleepRepo.load(ctx, DAYS_BACK + 1, ready).nights.flatMap { n ->
                    val s = n.start; val e = n.end
                    (if (s != null && e != null) listOf(Seg(s, e)) else emptyList()) + n.naps
                }
            }.getOrDefault(emptyList())
        }
        // 밤에 드라이브로 올릴 때 헬스 커넥트를 못 읽을 수 있어서 남겨 둔다
        if (sleeps.isNotEmpty()) withContext(Dispatchers.IO) { store.sleepCache = sleeps }
        // 워치 심박: 최근 8일을 읽어 휴대폰 안에 남겨 둔다 (기록지는 남겨 둔 것을 보여 줌)
        heartReady = granted == null || granted.containsAll(WATCH_CORE)
        // 위치 기록이 켜져 있으면 다시 걸어 두고, 동네 이름이 빈 기록을 채운다
        PlaceTracker.ensure(ctx)
        withContext(Dispatchers.IO) { runCatching { Places.fillAreas(ctx) } }
        if (granted != null && HeartRepo.anyReady(granted)) {
            withContext(Dispatchers.IO) {
                val today = Usage.sheetToday()
                runCatching { HeartRepo.load(ctx, (7 downTo 0).map { today.minusDays(it.toLong()) }) }
            }
        }
        ver++
    }

    val today = remember(tick) { Usage.sheetToday() }
    val pager = rememberPagerState(initialPage = DAYS_BACK - 1) { DAYS_BACK }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("활동-기분기록지", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("무슨 활동을 했고 그때 어떤 기분이었는지 적어요. 칸을 누르면 고칠 수 있어요. 옆으로 밀면 다른 날이에요.", fontSize = 13.sp, color = TextMid)
            if (!access) UsageBanner { Usage.openSettings(ctx) }
            if (!sleepReady) Text("잠든 시각과 일어난 시각을 워치 기록으로 채우려면 '수면' 탭에서 '수면 기록 읽기 허용'을 눌러 주세요.", fontSize = 12.sp, color = Warn)
            if (!heartReady) TextButton(onClick = { heartLauncher.launch(WATCH_PERMS) }, contentPadding = PaddingValues(0.dp)) {
                Text("워치 심박·걸음·운동을 기록지에 넣으려면 여기를 눌러 읽기를 허용해 주세요.", fontSize = 12.sp, color = Warn)
            }
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f), beyondViewportPageCount = 1) { page ->
            val date = today.minusDays((DAYS_BACK - 1 - page).toLong())
            DaySheet(
                date = date, today = today, store = store, ver = ver, sleeps = sleeps,
                onPrev = { scope.launch { pager.animateScrollToPage(page - 1) } },
                onNext = { scope.launch { pager.animateScrollToPage(page + 1) } },
                canPrev = page > 0, canNext = page < DAYS_BACK - 1,
            )
        }
    }
}

@Composable
private fun UsageBanner(onOpen: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("활동 칸을 폰 사용 기록으로 자동으로 채우려면 '사용 정보 접근'을 켜 주세요.", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("목록에서 '한말먼저'를 찾아 켜면 돼요. 어떤 앱을 언제 얼마나 썼는지만 읽고, 앱 안의 내용은 읽지 않아요. 설정에서 드라이브 보내기를 켜지 않으면 기록은 휴대폰 밖으로 나가지 않아요.", fontSize = 12.sp, color = TextMid)
            TextButton(onClick = onOpen, contentPadding = PaddingValues(0.dp)) { Text("사용 정보 접근 켜러 가기") }
        }
    }
}

@Composable
private fun DaySheet(
    date: LocalDate, today: LocalDate, store: Store, ver: Int, sleeps: List<Seg>,
    onPrev: () -> Unit, onNext: () -> Unit, canPrev: Boolean, canNext: Boolean,
) {
    val ctx = LocalContext.current
    var edits by remember { mutableIntStateOf(0) }
    val usage = remember(date, ver) { store.usage(date) }
    val heart = remember(date, ver) { store.heart(date) }
    val move = remember(date, ver) { store.move(date) }
    val points = remember(date, ver) { store.placePoints() }
    val named = remember(date, ver, edits) { store.namedPlaces() }
    val entries = remember(date, edits) { store.moodDay(date) }
    val notes = remember(date, edits) { store.notes(date) }
    val studies = remember(date, edits, ver) { store.studyAll() }
    var editing by remember { mutableStateOf<Int?>(null) }
    var scoring by remember { mutableStateOf<Int?>(null) }
    var crisis by remember { mutableStateOf(false) }
    var closedNow by remember { mutableStateOf(false) }
    // 기록하기 화면: 고칠 메모와 새 메모인지
    var noteOpen by remember { mutableStateOf<Pair<Note, Boolean>?>(null) }
    fun newNote() {
        val t = LocalTime.now().withSecond(0).withNano(0)
        val at = if (t.hour < UsageCalc.SHEET_START_HOUR) date.plusDays(1).atTime(t) else date.atTime(t)
        noteOpen = Note(System.currentTimeMillis(), at, "") to true
    }
    val nowSlot = if (date == today) ((LocalTime.now().hour - UsageCalc.SHEET_START_HOUR + 24) % 24) else 24

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onPrev, enabled = canPrev) { Text("◀") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        nightLabel(date) + if (date == today) " 오늘" else "",
                        fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                    )
                    usage?.let { Text("폰 사용 모두 ${durText(it.totalMin.toLong())}", fontSize = 12.sp, color = TextMid) }
                }
                TextButton(onClick = onNext, enabled = canNext) { Text("▶") }
            }
            Button(
                onClick = { newNote() },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(48.dp),
            ) { Text("+ 기록하기", fontSize = 16.sp) }
            if (date == today) Text(Denis.sheetLine().text, style = Type.body, color = Accent, modifier = Modifier.padding(vertical = 4.dp))
            StudyCard(date, today, store, edits) { edits++ }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                HeaderCell("시간", Modifier.width(70.dp))
                HeaderCell("활동", Modifier.weight(1.4f))
                HeaderCell("기분 1~10", Modifier.weight(1f))
            }
        }
        items(24) { slot ->
            val e = entries[slot]
            val auto = if (e?.act.isNullOrBlank()) UsageCalc.autoFor(usage, sleeps, date, slot, studies, move) else null
            val hour = (UsageCalc.SHEET_START_HOUR + slot) % 24
            val slotNotes = notes.filter { UsageCalc.slotOf(it.time) == slot }
            SlotRow(
                notes = slotNotes.map { "✎ ${UsageCalc.clock(it.time)} ${it.text.replace('\n', ' ')}" },
                heart = HeartCalc.heartText(heart, slot),
                steps = move?.steps?.getOrElse(slot) { 0 } ?: 0,
                place = e?.place?.takeIf { it.isNotBlank() }
                    ?: MoveCalc.placeFor(points, named, date, slot, move, usage?.hours?.getOrElse(slot) { 0 }),
                stress = HeartCalc.stressText(heart, slot),
                label = UsageCalc.slotLabel(slot),
                act = e?.act?.takeIf { it.isNotBlank() } ?: auto ?: "",
                isAuto = auto != null,
                isStudy = UsageCalc.hasStudy(auto),
                mood = e?.let { moodText(it) } ?: "",
                score = e?.score ?: -1,
                bedtime = store.inWindow(LocalTime.of(hour, 30)),
                future = slot > nowSlot,
                onClick = { editing = slot },
                onScore = { scoring = slot },
            )
        }
        if (date == today) item {
            val done = closedNow || store.eveningDone == today
            if (done) Text(Denis.eveningDone().text, style = Type.body, color = Accent, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            else Button(
                onClick = { store.eveningDone = today; closedNow = true },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(50.dp),
            ) { Text("오늘 기록 끝", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            if (!done) Text("누르면 오늘은 드니스가 더 부르지 않아요.", fontSize = 12.sp, color = TextMid, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }
        item {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).background(AutoFill))
                Text(" 폰 사용·워치 수면 자동 기록  ", fontSize = 12.sp, color = TextMid)
                Box(Modifier.size(14.dp).background(StudyFill))
                Text(" 공부 앱(열품타) 자동 기록", fontSize = 12.sp, color = TextMid)
            }
            if (heart != null) Text(
                "♥ 72/98 = 그 시간 워치 심박 평균/최고. ↑ 표시는 평소 안정 심박(${heart.baseline})보다 ${HeartCalc.HIGH_BY} 넘게 높았던 시간이고, HRV가 있으면 HRV를 보여 줘요. " +
                    "삼성 헬스 스트레스 점수는 다른 앱으로 넘어오지 않아서 이렇게 대신 보여 줘요. 스트레스 점수와 같지 않고, 운동해도 높아져요.",
                fontSize = 12.sp, color = TextMid
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("시간 칸이 남색", fontSize = 12.sp, color = Color(0xFF2A3F78), fontWeight = FontWeight.Bold)
                Text(" = 취침 시간", fontSize = 12.sp, color = TextMid)
            }
        }
        item {
            OutlinedButton(
                onClick = { AskClaude.share(ctx, "활동기록", Record.askText(DriveSync.dayText(store, date, sleeps))) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            ) { Text("이날 기록 Claude에게 보내기") }
        }
        item {
            if (date.dayOfWeek == DayOfWeek.SUNDAY) WeekReview(date, store)
            else Text(
                "일요일 기록지 맨 아래에서 그 주 기록을 검토할 수 있어요.",
                fontSize = 12.sp, color = TextMid, modifier = Modifier.padding(top = 12.dp)
            )
        }
    }

    editing?.let { slot ->
        val e = entries[slot]
        SlotDialog(
            title = "${nightLabel(date)} ${UsageCalc.slotLabel(slot)}시",
            auto = UsageCalc.autoFor(usage, sleeps, date, slot, studies, move),
            start = e ?: SlotEntry("", "", -1),
            autoPlace = MoveCalc.placeFor(points, named, date, slot, move, usage?.hours?.getOrElse(slot) { 0 }),
            namePoint = slotPoint(points, date, slot),
            onName = { name, p -> store.saveNamedPlaces(named.filter { it.name != name } + NamedPlace(name, p.lat, p.lon)); edits++ },
            notes = notes.filter { UsageCalc.slotOf(it.time) == slot },
            onEditNote = { n -> editing = null; noteOpen = n to false },
            onDismiss = { editing = null },
            onSave = { store.saveSlot(date, slot, it); edits++; editing = null },
        )
    }

    scoring?.let { slot ->
        val e = entries[slot] ?: SlotEntry("", "", -1)
        ScoreDialog("${nightLabel(date)} ${UsageCalc.slotLabel(slot)}시", e.score,
            onPick = { v -> store.saveSlot(date, slot, e.copy(score = v)); edits++; scoring = null },
            onDismiss = { scoring = null })
    }
    if (crisis) SafetyScreen(false, onClose = { crisis = false })

    noteOpen?.let { (n, isNew) ->
        NoteScreen(
            start = n, isNew = isNew,
            onDismiss = { noteOpen = null },
            onSave = { store.saveNote(it); edits++; noteOpen = null; if (Safety.crisis(it.text)) crisis = true },
            onDelete = { store.deleteNote(n.id); edits++; noteOpen = null },
        )
    }
}

private fun moodText(e: SlotEntry): String =
    if (e.mood.isBlank()) "" else if (e.level in 0..10) "${e.mood}(${e.level})" else e.mood

/** 그 시간 기분 숫자 하나 고르기 (1 아주 나쁨 ~ 10 아주 좋음) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScoreDialog(title: String, now: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("그때 기분 숫자 하나. 1 아주 나쁨 ~ 10 아주 좋음", fontSize = 13.sp, color = TextMid)
                (1..10).chunked(5).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { v ->
                            Box(
                                Modifier.weight(1f).height(48.dp)
                                    .background(if (v == now) Accent else PanelHi, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                    .clickable { onPick(v) },
                                contentAlignment = Alignment.Center,
                            ) { Text("$v", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (v == now) OnAccent else Ink) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        dismissButton = { if (now in 1..10) TextButton(onClick = { onPick(-1) }) { Text("지우기", color = Warn) } },
    )
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier) {
    Text(
        text, modifier.background(Panel).padding(vertical = 6.dp),
        fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
    )
}

@Composable
private fun SlotRow(
    label: String, act: String, isAuto: Boolean, isStudy: Boolean, mood: String,
    bedtime: Boolean, future: Boolean, onClick: () -> Unit,
    score: Int = -1, onScore: () -> Unit = {},
    notes: List<String> = emptyList(), heart: String? = null, stress: String? = null,
    steps: Int = 0, place: String? = null,
) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 44.dp)
            .clickable(onClick = onClick).background(GridLine).padding(bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(70.dp).fillMaxHeight().background(if (bedtime) Color(0xFF2A3F78) else Panel), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, fontSize = 12.sp, color = if (bedtime) Color.White else TextMid, textAlign = TextAlign.Center)
                if (heart != null) Text("♥$heart", fontSize = 10.sp, color = if (bedtime) Color.White else Warn)
                if (steps > 0) Text("걸음 $steps", fontSize = 10.sp, color = if (bedtime) Color.White else TextMid)
                if (stress != null) Text(
                    if (stress.startsWith("HRV")) stress else "↑" + stress.substringAfter("+"),
                    fontSize = 10.sp, color = if (bedtime) Color.White else Warn
                )
            }
        }
        Box(
            Modifier.weight(1.4f).fillMaxHeight().padding(start = 1.dp)
                .background(if (isStudy) StudyFill else if (isAuto) AutoFill else MyFill).padding(6.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Column {
                if (act.isNotEmpty() || notes.isEmpty()) Text(
                    act.ifEmpty { if (future) "" else "+" },
                    fontSize = 13.sp, color = if (act.isEmpty()) TextLo else Ink
                )
                notes.forEach { Text(it, fontSize = 12.sp, color = Accent, maxLines = 2) }
                if (place != null) Text("📍 $place", fontSize = 11.sp, color = TextMid, maxLines = 1)
            }
        }
        Box(
            Modifier.weight(1f).fillMaxHeight().padding(start = 1.dp).background(MyFill).clickable(enabled = !future, onClick = onScore).padding(6.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (score in 1..10) "$score" else if (future) "" else "·", fontSize = if (score in 1..10) 18.sp else 13.sp,
                    fontWeight = FontWeight.Bold, color = if (score in 1..10) Accent else TextLo, modifier = Modifier.width(28.dp))
                if (mood.isNotBlank()) Text(mood, fontSize = 12.sp, color = Ink, maxLines = 2)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotDialog(
    title: String, auto: String?, start: SlotEntry,
    onDismiss: () -> Unit, onSave: (SlotEntry) -> Unit,
    notes: List<Note> = emptyList(), onEditNote: (Note) -> Unit = {},
    autoPlace: String? = null, namePoint: PlacePoint? = null, onName: (String, PlacePoint) -> Unit = { _, _ -> },
) {
    var act by remember { mutableStateOf(start.act.ifBlank { auto ?: "" }) }
    var place by remember { mutableStateOf(start.place) }
    var naming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var mood by remember { mutableStateOf(start.mood) }
    var level by remember { mutableFloatStateOf(if (start.level in 0..10) start.level.toFloat() else 5f) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 18.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = act, onValueChange = { act = it },
                    label = { Text("활동") }, placeholder = { Text("예: 핸드폰 하기") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (auto != null) Text("자동 기록: $auto", fontSize = 12.sp, color = Accent)
                OutlinedTextField(
                    value = place, onValueChange = { place = it },
                    label = { Text("장소 (비우면 자동)") }, placeholder = { Text(autoPlace ?: "예: 도서관") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                if (namePoint != null && !naming) TextButton(onClick = { naming = true }, contentPadding = PaddingValues(0.dp)) {
                    Text("이 시간에 있던 곳에 이름 붙이기 (예: 집, 도서관)", fontSize = 12.sp)
                }
                if (naming && namePoint != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName, onValueChange = { newName = it.take(20) },
                        label = { Text("장소 이름") }, singleLine = true, modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        if (newName.isNotBlank()) onName(newName.trim(), namePoint)
                        naming = false
                    }) { Text("저장") }
                }
                notes.forEach { n ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "✎ ${UsageCalc.clock(n.time)}" + (if (n.place.isNotBlank()) " ${n.place}" else "") + "\n${n.text}",
                            fontSize = 13.sp, modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onEditNote(n) }) { Text("고치기", fontSize = 12.sp) }
                    }
                }
                OutlinedTextField(
                    value = mood, onValueChange = { mood = it },
                    label = { Text("기분 (안 적어도 돼요)") }, placeholder = { Text("예: 막막한") },
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FEELINGS.forEach { f ->
                        FilterChip(selected = mood == f, onClick = { mood = f }, label = { Text(f, fontSize = 12.sp) })
                    }
                }
                Text("강도: ${level.toInt()} (0 전혀 안 느껴짐 ~ 10 아주 강하게 느껴짐)", fontSize = 13.sp)
                Slider(value = level, onValueChange = { level = it }, valueRange = 0f..10f, steps = 9)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // 자동으로 채운 글을 그대로 두면 '자동' 칸으로 남긴다 (나중에 기록이 늘어도 따라 바뀜)
                val keepAuto = auto != null && act.trim() == auto
                onSave(SlotEntry(if (keepAuto) "" else act, mood, if (mood.isBlank()) -1 else level.toInt(), place, start.score))
            }) { Text("저장") }
        },
        dismissButton = {
            Row {
                if (!start.isEmpty()) {
                    TextButton(onClick = { onSave(SlotEntry("", "", -1, "", start.score)) }) { Text("칸 비우기", color = Warn) }
                }
                TextButton(onClick = onDismiss) { Text("취소") }
            }
        }
    )
}

/** 워크북의 '지난주 활동기록지 검토'. 그 주 일요일 기록지 아래에 나온다 */
@Composable
private fun WeekReview(sunday: LocalDate, store: Store) {
    val monday = sunday.minusDays(6)
    var answers by remember(sunday) { mutableStateOf(store.review(monday)) }
    var saved by remember(sunday) { mutableStateOf(true) }
    Card(
        Modifier.fillMaxWidth().padding(top = 16.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("이번 주 기록 검토 (${monday.format(WEEK_MD)}~${sunday.format(WEEK_MD)})", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("어떤 활동이 기분을 나아지게 하고, 어떤 활동이 처지게 했는지 돌아봐요.", fontSize = 13.sp, color = TextMid)
            REVIEW_QUESTIONS.forEachIndexed { i, q ->
                Text("${i + 1}. $q", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = answers[i],
                    onValueChange = { v -> answers = answers.toMutableList().also { it[i] = v }; saved = false },
                    modifier = Modifier.fillMaxWidth(), minLines = 2
                )
            }
            Button(onClick = { store.saveReview(monday, answers); saved = true }, enabled = !saved) {
                Text(if (saved) "저장됨" else "검토 저장하기")
            }
        }
    }
}

/** 그 칸에 있던 곳의 위치 한 점 (칸 안의 마지막 기록, 없으면 칸이 시작할 때 있던 곳) */
private fun slotPoint(points: List<PlacePoint>, date: LocalDate, slot: Int): PlacePoint? {
    val from = date.atTime(UsageCalc.SHEET_START_HOUR, 0).plusHours(slot.toLong())
    val to = from.plusHours(1)
    val sorted = points.sortedBy { it.time }
    return sorted.lastOrNull { !it.time.isBefore(from) && it.time.isBefore(to) }
        ?: sorted.lastOrNull { it.time.isBefore(from) && it.time.isAfter(from.minusHours(12)) }
}

/** 그 기록지 날(오전 6시 ~ 다음 날 오전 6시)과 겹치는 공부 기록 */
private fun sessionsOf(all: List<Seg>, date: LocalDate): List<Seg> {
    val from = date.atTime(UsageCalc.SHEET_START_HOUR, 0)
    val to = from.plusDays(1)
    return all.filter { it.end.isAfter(from) && it.start.isBefore(to) }.sortedBy { it.start }
}

/**
 * 공부 기록 칸. 워치에서 켠 열품타 시간은 휴대폰으로 넘어오지 않아서,
 * '공부 시작·끝' 버튼이나 시각, 하루 공부 시간(분)으로 직접 넣는다.
 */
@Composable
private fun StudyCard(date: LocalDate, today: LocalDate, store: Store, changed: Int, onChange: () -> Unit) {
    val ctx = LocalContext.current
    val open = remember(changed) { store.studyOpen("manual") }
    val sessions = remember(date, changed) { sessionsOf(store.studySessions(), date) }
    var dailyText by remember(date, changed) { mutableStateOf(store.dailyStudy(date)?.toString() ?: "") }
    val from = date.atTime(UsageCalc.SHEET_START_HOUR, 0)
    val timed = sessions.sumOf { s ->
        Duration.between(maxOf(s.start, from), minOf(s.end, from.plusDays(1))).toMinutes()
    }

    fun at(h: Int, m: Int): LocalDateTime =
        if (h < UsageCalc.SHEET_START_HOUR) date.plusDays(1).atTime(h, m) else date.atTime(h, m)

    fun pickTimes() {
        TimePickerDialog(ctx, { _, sh, sm ->
            val start = at(sh, sm)
            TimePickerDialog(ctx, { _, eh, em ->
                var end = at(eh, em)
                if (!end.isAfter(start)) end = end.plusDays(1)
                store.addStudySession(start, end)
                onChange()
            }, (sh + 1) % 24, sm, false).apply { setTitle("공부 끝낸 시각") }.show()
        }, 20, 0, false).apply { setTitle("공부 시작한 시각") }.show()
    }

    Card(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = StudyFill.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("공부 기록 (열품타)", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                val daily = store.dailyStudy(date)
                Text(
                    when {
                        daily != null -> "하루 ${durText(daily.toLong())}"
                        timed > 0 -> "모두 ${durText(timed)}"
                        else -> ""
                    },
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold
                )
            }
            Text("워치로 켠 열품타 시간은 휴대폰으로 넘어오지 않아요. 공부를 시작하고 끝낼 때 여기서 눌러 주세요.", fontSize = 12.sp, color = TextMid)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (date == today) {
                    if (open == null) {
                        Button(onClick = { store.setStudyOpen("manual", LocalDateTime.now()); onChange() }) { Text("공부 시작") }
                    } else {
                        val mins = Duration.between(open, LocalDateTime.now()).toMinutes()
                        Button(onClick = {
                            store.addStudySession(open, LocalDateTime.now())
                            store.setStudyOpen("manual", null)
                            onChange()
                        }) { Text("공부 끝 (${UsageCalc.clock(open)}부터 ${mins}분)") }
                    }
                }
                OutlinedButton(onClick = { pickTimes() }) { Text("시각으로 넣기") }
            }
            sessions.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${UsageCalc.clock(s.start)} ~ ${UsageCalc.clock(s.end)} (${Duration.between(s.start, s.end).toMinutes()}분)",
                        fontSize = 13.sp, modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { store.removeStudySession(s); onChange() }) { Text("지우기", color = Warn, fontSize = 12.sp) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = dailyText, onValueChange = { v -> dailyText = v.filter { it.isDigit() }.take(4) },
                    label = { Text("하루 공부 시간 (분)") }, placeholder = { Text("시각을 모를 때, 예: 180") },
                    singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                TextButton(onClick = { store.setDailyStudy(date, dailyText.toIntOrNull()); onChange() }) { Text("저장") }
            }
        }
    }
}

