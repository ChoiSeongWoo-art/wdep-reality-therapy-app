package com.sungwoo.wdep

import android.Manifest
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import org.json.JSONArray
import org.json.JSONObject

private val HM = DateTimeFormatter.ofPattern("HH:mm")
private val MD = DateTimeFormatter.ofPattern("M/d")

class MainActivity : ComponentActivity() {
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Bedtime.ensureChannel(this)
        Bedtime.scheduleNext(this)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick.intValue++ }
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { AppTheme { MainScreen(resumeTick.intValue) } }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }
}

@Composable
internal fun MainScreen(tick: Int) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("오늘 점검", "수면", "활동", "기록", "설정")
    Scaffold(
        containerColor = Paper,
        bottomBar = {
            NavigationBar(containerColor = Color(0xFFECE8DF)) {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = { Text(listOf("W", "☾", "◷", "≡", "⚙")[i], fontWeight = FontWeight.Bold) },
                        label = { Text(t) }
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> WdepTab()
                1 -> SleepTab(tick)
                2 -> ActivityTab(tick)
                3 -> RecordsTab()
                else -> SettingsTab(tick)
            }
        }
    }
}

// ───────────────────────── 오늘 점검 (WDEP) ─────────────────────────

@Composable
private fun WdepTab() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    // 저장하기 전까지 쓰던 답은 휴대폰에 임시로 보관한다 (탭을 옮기거나 앱이 닫혀도 남음)
    val d0 = remember { store.draft }
    var want by remember { mutableStateOf(d0.optString("want")) }
    var needs by remember { mutableStateOf(d0.optJSONArray("needs").strings().toSet()) }
    var doing by remember { mutableStateOf(d0.optString("doing")) }
    var thinking by remember { mutableStateOf(d0.optString("thinking")) }
    var feeling by remember { mutableStateOf(d0.optString("feeling")) }
    var body by remember { mutableStateOf(d0.optString("body")) }
    var evalChoice by remember { mutableStateOf(d0.optString("evalChoice")) }
    var evalReason by remember { mutableStateOf(d0.optString("evalReason")) }
    var plan by remember { mutableStateOf(d0.optString("plan")) }
    var planWhen by remember { mutableStateOf(d0.optString("planWhen")) }
    var samic by remember { mutableStateOf(d0.optJSONArray("samic").strings().mapNotNull { it.toIntOrNull() }.toSet()) }
    var confirmClear by remember { mutableStateOf(false) }
    // 아직 지켰는지 표시하지 않은 가장 최근 계획 (오늘 점검을 시작하기 전에 먼저 돌아본다)
    var pending by remember { mutableStateOf(store.records().firstOrNull { it.kept.isEmpty() && it.plan.isNotBlank() }) }
    var missed by remember { mutableStateOf<WdepRecord?>(null) }
    var keptMsg by remember { mutableStateOf(false) }
    var prevPlan by remember { mutableStateOf(d0.optString("prevPlan")) }
    val hasDraft = listOf(want, doing, thinking, feeling, body, evalChoice, evalReason, plan, planWhen).any { it.isNotBlank() } ||
        needs.isNotEmpty() || samic.isNotEmpty()

    LaunchedEffect(want, needs, doing, thinking, feeling, body, evalChoice, evalReason, plan, planWhen, samic, prevPlan) {
        store.draft = JSONObject()
            .put("want", want).put("needs", JSONArray(needs.toList())).put("doing", doing)
            .put("thinking", thinking).put("feeling", feeling).put("body", body)
            .put("evalChoice", evalChoice).put("evalReason", evalReason)
            .put("plan", plan).put("planWhen", planWhen)
            .put("samic", JSONArray(samic.map { it.toString() }))
            .put("prevPlan", prevPlan)
    }

    fun clearAll() {
        want = ""; needs = emptySet(); doing = ""; thinking = ""; feeling = ""; body = ""
        evalChoice = ""; evalReason = ""; plan = ""; planWhen = ""; samic = emptySet(); prevPlan = ""
        store.clearDraft()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("오늘 점검", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("위에서부터 순서대로 답해 보세요. 막히거나 확인받고 싶으면 단계마다 'Claude에게 물어보기'를 누르세요.", color = Color.Gray)
        pending?.let { r ->
            PlanCard("지난 계획, 지켰나요?") {
                Text("W: ${r.want}", fontSize = 14.sp)
                Text("P: ${r.plan}" + if (r.planWhen.isNotBlank()) " (${r.planWhen})" else "", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("${r.createdAt.take(10)}에 세운 계획이에요. 이유보다 사실만 골라 주세요.", fontSize = 12.sp, color = Color.Gray)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        store.saveRecord(r.copy(kept = "지켰어요")); pending = null; keptMsg = true
                    }) { Text("지켰어요") }
                    OutlinedButton(onClick = {
                        store.saveRecord(r.copy(kept = "못 지켰어요")); pending = null; missed = r
                    }) { Text("못 지켰어요") }
                }
            }
        }
        if (keptMsg) {
            PlanCard("지켰어요") {
                Text("같은 계획을 이어 가도 되고, 한 단계 더 해 볼 계획을 새로 세워도 돼요.", fontSize = 14.sp)
                TextButton(onClick = { keptMsg = false }) { Text("닫기") }
            }
        }
        missed?.let { r ->
            PlanCard("못 지킨 계획, 더 작게 다시 세워 볼까요?") {
                Text("현실치료에서는 못 지킨 까닭을 따지기보다, 바로 할 수 있을 만큼 작은 계획을 다시 세워요.", fontSize = 14.sp)
                Text("예: '0시 30분에 폰 두고 눕기' 대신 '0시 30분에 폰 충전기를 책상에 꽂아 두기'", fontSize = 13.sp, color = Color.Gray)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        want = r.want; needs = r.needs.toSet(); plan = ""; planWhen = ""; samic = emptySet()
                        prevPlan = r.plan; missed = null
                    }) { Text("같은 W로 다시 세우기") }
                    TextButton(onClick = { missed = null }) { Text("나중에") }
                }
            }
        }
        if (hasDraft) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("쓰던 내용은 저장하기 전까지 남아 있어요.", fontSize = 13.sp, color = Color.Gray, modifier = Modifier.weight(1f))
                TextButton(onClick = { confirmClear = true }) { Text("지우고 새로 쓰기", color = Warn, fontSize = 13.sp) }
            }
        }
        val draft = {
            AskClaude.Draft(
                want, NEEDS.filter { it in needs }, doing, thinking, feeling, body,
                evalChoice, evalReason, plan, planWhen, SAMIC.filterIndexed { i, _ -> i in samic }.map { it.substringBefore(" (") }
            )
        }

        Step("W", "원하는 것")
        Field(want, { want = it }, "내가 정말 원하는 건 뭔가요?", "예: 아침에 개운하게 일어나서 1교시 듣기")
        Text("그 밑에 있는 욕구 (여러 개 골라도 돼요)", fontSize = 14.sp)
        FlowChips(NEEDS, needs) { n -> needs = if (n in needs) needs - n else needs + n }
        AskButton { AskClaude.send(ctx, "W", draft()) }

        Step("D", "지금 하는 행동 (전체행동)")
        Text("앞바퀴: 내가 직접 바꿀 수 있어요", color = Accent, fontSize = 13.sp)
        Field(doing, { doing = it }, "행동하기: 그걸 위해 지금 무엇을 하고 있나요?", "예: 새벽 2시까지 유튜브 보기")
        Field(thinking, { thinking = it }, "생각하기: 그때 무슨 생각을 하나요?", "예: 오늘 한 게 없으니 이거라도 봐야지")
        Text("뒷바퀴: 앞바퀴를 바꾸면 따라 바뀌어요", color = Accent, fontSize = 13.sp)
        Field(feeling, { feeling = it }, "느끼기: 어떤 감정이 드나요?", "예: 불안, 무기력")
        Field(body, { body = it }, "생리 반응: 몸은 어떤가요?", "예: 눈이 뻑뻑하고 다음 날 피곤함")
        AskButton { AskClaude.send(ctx, "D", draft()) }

        Step("E", "자기평가")
        Text("지금 하는 행동이 원하는 걸 얻는 데 도움이 되나요?", fontSize = 15.sp)
        FlowChips(EVAL_CHOICES, setOf(evalChoice)) { evalChoice = it }
        Field(evalReason, { evalReason = it }, "왜 그렇게 생각하나요?", "")
        AskButton { AskClaude.send(ctx, "E", draft()) }

        Step("P", "계획")
        if (prevPlan.isNotBlank()) {
            Text("지난번에 못 지킨 계획: $prevPlan", fontSize = 13.sp, color = Warn)
            Text("이번에는 그보다 작고, 오늘 바로 할 수 있는 것으로 세워 보세요.", fontSize = 13.sp, color = Color.Gray)
        }
        Field(plan, { plan = it }, "무엇을 할 건가요?", "예: 0시 30분에 폰을 책상에 두고 눕기")
        Field(planWhen, { planWhen = it }, "언제부터, 언제?", "예: 오늘 밤부터 7일 동안")
        Text("SAMIC3: 모두 체크해야 저장돼요", fontWeight = FontWeight.SemiBold)
        SAMIC.forEachIndexed { i, s ->
            Row(
                Modifier.fillMaxWidth().clickable { samic = if (i in samic) samic - i else samic + i },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = i in samic, onCheckedChange = { samic = if (it) samic + i else samic - i })
                Text(s, fontSize = 14.sp)
            }
        }
        AskButton { AskClaude.send(ctx, "P", draft()) }

        Button(
            onClick = {
                val missing = buildList {
                    if (want.isBlank()) add("W")
                    if (doing.isBlank()) add("D 행동하기")
                    if (evalChoice.isEmpty()) add("E")
                    if (plan.isBlank()) add("P")
                    if (samic.size < SAMIC.size) add("SAMIC3 ${SAMIC.size - samic.size}개")
                }
                if (missing.isNotEmpty()) {
                    Toast.makeText(ctx, "아직 비어 있어요: ${missing.joinToString(", ")}", Toast.LENGTH_LONG).show()
                } else {
                    store.saveRecord(
                        WdepRecord(
                            System.currentTimeMillis(), LocalDateTime.now().withNano(0).toString(),
                            want.trim(), NEEDS.filter { it in needs }, doing.trim(), thinking.trim(),
                            feeling.trim(), body.trim(), evalChoice, evalReason.trim(),
                            plan.trim(), planWhen.trim(), ""
                        )
                    )
                    clearAll()
                    Toast.makeText(ctx, "저장했어요. '기록' 탭에서 볼 수 있어요.", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { Text("저장하기", fontSize = 17.sp) }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("쓰던 내용을 지울까요?") },
            text = { Text("저장하지 않은 답이 모두 지워져요.") },
            confirmButton = { TextButton(onClick = { clearAll(); confirmClear = false }) { Text("지우기", color = Warn) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("취소") } }
        )
    }
}

@Composable
private fun PlanCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3D6))) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            content()
        }
    }
}

@Composable
private fun AskButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
        Text("Claude에게 물어보기", fontSize = 13.sp, color = Accent)
    }
}

@Composable
private fun Step(letter: String, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
        Box(
            Modifier.size(34.dp).background(Accent, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) { Text(letter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
        Spacer(Modifier.width(10.dp))
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, hint: String) {
    OutlinedTextField(
        value = value, onValueChange = onChange,
        label = { Text(label) },
        placeholder = { if (hint.isNotEmpty()) Text(hint) },
        modifier = Modifier.fillMaxWidth()
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowChips(options: List<String>, selected: Set<String>, onClick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            FilterChip(selected = o in selected, onClick = { onClick(o) }, label = { Text(o) })
        }
    }
}

// ───────────────────────── 기록 ─────────────────────────

@Composable
private fun RecordsTab() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var records by remember { mutableStateOf(store.records()) }
    var confirmDelete by remember { mutableStateOf<WdepRecord?>(null) }

    if (records.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("아직 저장한 점검이 없어요.", color = Color.Gray)
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 16.dp)
    ) {
        item { Text("기록", fontSize = 26.sp, fontWeight = FontWeight.Bold) }
        item { KeptSummary(records) }
        items(records, key = { it.id }) { r ->
            var open by remember { mutableStateOf(false) }
            Card(Modifier.fillMaxWidth().clickable { open = !open }) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(LocalDateTime.parse(r.createdAt).format(DateTimeFormatter.ofPattern("M월 d일 HH:mm")), color = Color.Gray, fontSize = 12.sp)
                    Text("W  ${r.want}", fontWeight = FontWeight.SemiBold)
                    Text("P  ${r.plan}" + if (r.planWhen.isNotBlank()) " (${r.planWhen})" else "")
                    if (open) {
                        if (r.needs.isNotEmpty()) Text("욕구: ${r.needs.joinToString(", ")}", fontSize = 14.sp)
                        Text("D 행동: ${r.doing}", fontSize = 14.sp)
                        if (r.thinking.isNotBlank()) Text("   생각: ${r.thinking}", fontSize = 14.sp)
                        if (r.feeling.isNotBlank()) Text("   느낌: ${r.feeling}", fontSize = 14.sp)
                        if (r.body.isNotBlank()) Text("   몸: ${r.body}", fontSize = 14.sp)
                        Text("E ${r.evalChoice}" + if (r.evalReason.isNotBlank()) " — ${r.evalReason}" else "", fontSize = 14.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf("지켰어요", "못 지켰어요").forEach { k ->
                            FilterChip(selected = r.kept == k, onClick = {
                                store.saveRecord(r.copy(kept = if (r.kept == k) "" else k))
                                records = store.records()
                            }, label = { Text(k) })
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { confirmDelete = r }) { Text("삭제", color = Warn) }
                    }
                }
            }
        }
    }
    confirmDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("이 기록을 지울까요?") },
            text = { Text("지운 기록은 되살릴 수 없어요.") },
            confirmButton = {
                TextButton(onClick = { store.deleteRecord(r.id); records = store.records(); confirmDelete = null }) { Text("지우기", color = Warn) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("취소") } }
        )
    }
}

/** 최근 7일 동안 저장한 계획을 몇 개 지켰는지 */
@Composable
private fun KeptSummary(records: List<WdepRecord>) {
    val since = LocalDateTime.now().minusDays(7)
    val recent = records.filter { r ->
        runCatching { LocalDateTime.parse(r.createdAt) }.getOrNull()?.isAfter(since) == true
    }
    val kept = recent.count { it.kept == "지켰어요" }
    val missed = recent.count { it.kept == "못 지켰어요" }
    val unmarked = recent.size - kept - missed
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFE6EFE4))) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("최근 7일", color = Color.Gray, fontSize = 13.sp)
            if (recent.isEmpty()) {
                Text("최근 7일 동안 저장한 계획이 없어요.")
            } else {
                Text("계획 ${recent.size}개 중 ${kept}개 지켰어요", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("못 지킴 ${missed}개 · 아직 표시 안 함 ${unmarked}개", fontSize = 13.sp, color = Color.DarkGray)
            }
        }
    }
}

// ───────────────────────── 설정 ─────────────────────────

private data class AppItem(val pkg: String, val label: String)

private val NEVER_BLOCK = setOf(
    "com.android.settings", "com.samsung.android.dialer", "com.android.phone",
    "com.google.android.dialer", "com.samsung.android.messaging", "com.google.android.apps.messaging",
    "com.sec.android.app.clockpackage", "com.google.android.deskclock",
)

@Composable
private fun SettingsTab(tick: Int) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var bed by remember { mutableStateOf(store.bedtime) }
    var wake by remember { mutableStateOf(store.waketime) }
    var repeat by remember { mutableIntStateOf(store.repeatMinutes) }
    var enforce by remember { mutableStateOf(store.enforce) }
    var blocked by remember { mutableStateOf(store.blockedApps) }
    var showApps by remember { mutableStateOf(false) }
    var showStudy by remember { mutableStateOf(false) }
    var study by remember { mutableStateOf(Usage.studyApps(ctx, store)) }
    val locked = enforce && store.inWindow()

    val notiLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var pendingImport by remember { mutableStateOf<String?>(null) }
    var backupTick by remember { mutableIntStateOf(0) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(store.exportJson().toByteArray()) }
        }.isSuccess
        if (ok) { store.lastBackup = LocalDateTime.now().withNano(0); backupTick++ }
        Toast.makeText(ctx, if (ok) "백업 파일을 만들었어요." else "백업 파일을 만들지 못했어요.", Toast.LENGTH_LONG).show()
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()
        if (text == null) Toast.makeText(ctx, "파일을 읽지 못했어요.", Toast.LENGTH_LONG).show()
        else pendingImport = text
    }

    fun apply() {
        store.bedtime = bed; store.waketime = wake; store.repeatMinutes = repeat
        store.enforce = enforce; store.blockedApps = blocked
        Bedtime.scheduleNext(ctx)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("설정", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        if (locked) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFF3D9CF))) {
                Text(
                    "지금은 취침 시간이라 ${wake.format(HM)}까지 설정을 바꿀 수 없어요.",
                    Modifier.padding(14.dp), color = Warn
                )
            }
        }

        Text("시간", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        SettingRow("취침 시각", bed.format(HM), !locked) {
            TimePickerDialog(ctx, { _, h, m -> bed = LocalTime.of(h, m); apply() }, bed.hour, bed.minute, true).show()
        }
        SettingRow("기상 시각 (앱 막기 끝)", wake.format(HM), !locked) {
            TimePickerDialog(ctx, { _, h, m -> wake = LocalTime.of(h, m); apply() }, wake.hour, wake.minute, true).show()
        }
        Text("알림 반복 간격", fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 10, 15).forEach { m ->
                FilterChip(selected = repeat == m, enabled = !locked, onClick = { repeat = m; apply() }, label = { Text("${m}분") })
            }
        }

        Text("강제성", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("취침 알림·전체 화면 점검·앱 막기 켜기")
                Text("끄면 세 기능이 모두 멈춰요", fontSize = 12.sp, color = Color.Gray)
            }
            Switch(checked = enforce, enabled = !locked, onCheckedChange = { enforce = it; apply() })
        }
        SettingRow("막을 앱", if (blocked.isEmpty()) "없음" else "${blocked.size}개", !locked) { showApps = true }
        SettingRow(
            "공부 앱 (활동 기록에 '공부'로 적힘)",
            if (study.isEmpty()) "못 찾음, 골라 주세요" else study.joinToString(", ") { Usage.labelOf(ctx, it) }, true
        ) { showStudy = true }

        Text("권한 (모두 '켜짐'이어야 강제성이 제대로 작동해요)", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        key(tick) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            PermRow("알림", nm.areNotificationsEnabled()) {
                notiLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            val fsi = if (Build.VERSION.SDK_INT >= 34) nm.canUseFullScreenIntent() else true
            PermRow("전체 화면 알림", fsi) {
                if (Build.VERSION.SDK_INT >= 34) ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}"))
                )
            }
            PermRow("앱 막기와 오래 쓰기 알림 (접근성)", a11yOn(ctx)) {
                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            PermRow("사용 정보 접근 (활동 기록 자동 채우기)", Usage.hasAccess(ctx)) { Usage.openSettings(ctx) }
            val pm = ctx.getSystemService(PowerManager::class.java)
            PermRow("배터리 최적화 제외", pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                ctx.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                )
            }
        }
        OutlinedButton(onClick = {
            ctx.startActivity(Intent(ctx, BedtimeActivity::class.java).putExtra("preview", true))
        }) { Text("취침 점검 화면 미리 보기") }
        Text("기상 시각까지는 설정을 바꿀 수 없지만, 휴대폰 설정에서 접근성을 끄거나 앱을 지우는 건 막지 않아요.", fontSize = 12.sp, color = Color.Gray)

        HabitSection(tick)

        PlaceSection(tick)

        BgDocsSection(tick)

        DriveSection(tick)

        Text("기록 백업", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Text(
            "앱을 지우거나 휴대폰을 바꾸면 기록이 사라져요. 백업 파일을 만들어 두면 나중에 그대로 불러올 수 있어요. 수면 그래프 중 헬스 커넥트 기록은 헬스 커넥트에 남아 있어서 따로 백업하지 않아요.",
            fontSize = 13.sp, color = Color.Gray
        )
        key(backupTick) {
            val last = store.lastBackup
            Text(
                if (last == null) "아직 백업 파일을 만든 적이 없어요." else "마지막 백업: ${last.format(DateTimeFormatter.ofPattern("M월 d일 HH:mm"))}",
                fontSize = 14.sp, color = if (last == null) Warn else Color.DarkGray
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { exportLauncher.launch("WDEP 백업 ${LocalDate.now()}.json") }) { Text("백업 파일 만들기") }
            OutlinedButton(enabled = !locked, onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                Text("백업 불러오기")
            }
        }
        val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
        Text("앱 버전 $version", fontSize = 12.sp, color = Color.Gray)
        Spacer(Modifier.height(24.dp))
    }

    pendingImport?.let { text ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("백업을 불러올까요?") },
            text = { Text("지금 앱에 있는 기록과 설정이 모두 백업 파일 내용으로 바뀌어요.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    val n = runCatching { store.importJson(text) }
                    n.onSuccess { count ->
                        bed = store.bedtime; wake = store.waketime; repeat = store.repeatMinutes
                        enforce = store.enforce; blocked = store.blockedApps; backupTick++
                        Bedtime.scheduleNext(ctx)
                        Toast.makeText(ctx, "불러왔어요. 점검 기록 ${count}개", Toast.LENGTH_LONG).show()
                    }.onFailure { e ->
                        Toast.makeText(ctx, "불러오지 못했어요: ${e.message ?: "파일 형식이 달라요"}", Toast.LENGTH_LONG).show()
                    }
                }) { Text("불러오기", color = Warn) }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("취소") } }
        )
    }

    if (showApps) AppPicker(blocked, onDismiss = { showApps = false }) { blocked = it; apply() }
    if (showStudy) AppPicker(
        study, onDismiss = { showStudy = false },
        title = "공부 앱 고르기", note = "이 앱을 화면에 켜 둔 시간이 활동-기분기록지에 '공부'로 적혀요."
    ) { study = it; store.studyApps = it }
}

@Composable
private fun SettingRow(title: String, value: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f))
        Text(value, color = if (enabled) Accent else Color.Gray, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PermRow(title: String, ok: Boolean, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        if (ok) Text("켜짐", color = Accent, fontWeight = FontWeight.SemiBold)
        else TextButton(onClick = onFix) { Text("켜러 가기", color = Warn) }
    }
}

private fun a11yOn(ctx: Context): Boolean {
    val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    val me = ComponentName(ctx, BlockerService::class.java)
    return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
}

@Composable
private fun AppPicker(
    current: Set<String>, onDismiss: () -> Unit,
    title: String = "취침 시간에 막을 앱",
    note: String = "전화·문자·시계·설정은 목록에 없어요(항상 열려요).",
    onSave: (Set<String>) -> Unit,
) {
    val ctx = LocalContext.current
    val apps = remember {
        val pm = ctx.packageManager
        pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.ResolveInfoFlags.of(0)
        ).map { AppItem(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .distinctBy { it.pkg }
            .filter { it.pkg != ctx.packageName && it.pkg !in NEVER_BLOCK }
            .sortedWith(compareBy({ it.pkg !in current }, { it.label }))
    }
    var sel by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(note, fontSize = 12.sp, color = Color.Gray)
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(apps, key = { it.pkg }) { a ->
                        Row(
                            Modifier.fillMaxWidth().clickable { sel = if (a.pkg in sel) sel - a.pkg else sel + a.pkg },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = a.pkg in sel, onCheckedChange = { sel = if (it) sel + a.pkg else sel - a.pkg })
                            Text(a.label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(sel); onDismiss() }) { Text("저장") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}
