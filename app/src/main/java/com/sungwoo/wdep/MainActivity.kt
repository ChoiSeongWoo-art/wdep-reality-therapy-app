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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.*
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.draw.clip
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
    private val mealAsk = androidx.compose.runtime.mutableStateOf<MealKind?>(null)

    private fun readMeal(i: Intent?) {
        i?.getStringExtra(Meals.EXTRA)?.let { n -> mealAsk.value = runCatching { MealKind.valueOf(n) }.getOrNull() }
        i?.removeExtra(Meals.EXTRA)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readMeal(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Bedtime.ensureChannel(this)
        Bedtime.scheduleNext(this)
        Meals.scheduleNext(this)
        FocusAlarm.scheduleNext(this)
        readMeal(intent)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick.intValue++ }
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { AppTheme { MainScreen(resumeTick.intValue, mealAsk = mealAsk.value, onMealAsked = { mealAsk.value = null }) } }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }
}

@Composable
internal fun MainScreen(
    tick: Int, now: () -> java.time.LocalDateTime = { java.time.LocalDateTime.now() },
    mealAsk: MealKind? = null, onMealAsked: () -> Unit = {}, start: Screen = Screen.STAGE,
) {
    // 처음은 정령 무대. 위로 밀면 기록, 아래로 밀면 지난 얘기, 왼쪽으로 밀면 나에 대해
    var screen by rememberSaveable { mutableStateOf(start) }
    LaunchedEffect(mealAsk) { if (mealAsk != null) screen = Screen.STAGE }
    BackHandler(enabled = screen != Screen.STAGE) { screen = Screen.STAGE }
    Box(Modifier.fillMaxSize().systemBarsPadding()) {
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                val (inn, out) = slideFor(if (targetState == Screen.STAGE) initialState else targetState, toStage = targetState == Screen.STAGE)
                inn togetherWith out
            },
            label = "screen",
        ) { sc ->
            if (sc == Screen.STAGE) {
                StageScreen(tick, now, mealAsk, onMealAsked, onOpen = { screen = it })
            } else Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { screen = Screen.STAGE }) { Text("‹ 정령", color = TextMid, fontSize = 15.sp) }
                    Text(sc.title, style = Type.head, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.width(72.dp))
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (sc) {
                        Screen.RECORD -> ActivityTab(tick)
                        Screen.HISTORY -> HistoryScreen(tick)
                        Screen.PLAN -> PlannerTab(tick, now)
                        Screen.ABOUT -> AboutScreen(tick)
                        Screen.SLEEP -> SleepTab(tick)
                        else -> SettingsTab(tick)
                    }
                }
            }
        }
    }
}

/** 밀어서 연 방향 그대로 들어오고, 돌아갈 때는 반대로 나간다 */
private fun slideFor(sc: Screen, toStage: Boolean): Pair<EnterTransition, ExitTransition> {
    val dir = when (sc) { Screen.RECORD -> 0; Screen.HISTORY -> 1; else -> 2 }   // 0 아래에서, 1 위에서, 2 오른쪽에서
    val sign = if (toStage) -1 else 1
    return when (dir) {
        0 -> slideInVertically { sign * it } + fadeIn() to slideOutVertically { -sign * it } + fadeOut()
        1 -> slideInVertically { -sign * it } + fadeIn() to slideOutVertically { sign * it } + fadeOut()
        else -> slideInHorizontally { sign * it } + fadeIn() to slideOutHorizontally { -sign * it } + fadeOut()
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
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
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
                Text("끄면 세 기능이 모두 멈춰요", fontSize = 12.sp, color = TextMid)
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
        Text("기상 시각까지는 설정을 바꿀 수 없지만, 휴대폰 설정에서 접근성을 끄거나 앱을 지우는 건 막지 않아요.", fontSize = 12.sp, color = TextMid)

        DenisAlertSection(tick)
        HabitSection(tick)
        MealSection(tick)

        PlaceSection(tick)

        BgDocsSection(tick)

        var modelMsg by remember { mutableStateOf("") }
        ModelFilesCard(onChanged = { modelMsg = it }, msg = modelMsg)

        DriveSection(tick)
        SafetySection()

        Text("기록 백업", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Text(
            "앱을 지우거나 휴대폰을 바꾸면 기록이 사라져요. 백업 파일을 만들어 두면 나중에 그대로 불러올 수 있어요. 수면 그래프 중 헬스 커넥트 기록은 헬스 커넥트에 남아 있어서 따로 백업하지 않아요.",
            fontSize = 13.sp, color = TextMid
        )
        key(backupTick) {
            val last = store.lastBackup
            Text(
                if (last == null) "아직 백업 파일을 만든 적이 없어요." else "마지막 백업: ${last.format(DateTimeFormatter.ofPattern("M월 d일 HH:mm"))}",
                fontSize = 14.sp, color = if (last == null) Warn else TextMid
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { exportLauncher.launch("WDEP 백업 ${LocalDate.now()}.json") }) { Text("백업 파일 만들기") }
            OutlinedButton(enabled = !locked, onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                Text("백업 불러오기")
            }
        }
        val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
        Text("앱 버전 $version", fontSize = 12.sp, color = TextMid)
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
        Text(value, color = if (enabled) Accent else TextMid, fontWeight = FontWeight.SemiBold)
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
                Text(note, fontSize = 12.sp, color = TextMid)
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


/** 드니스가 먼저 부르는 알림: 켜기·끄기(바로 멈춤), 하루 최대 횟수. 예보는 2시간에 한 번까지 */
@Composable
private fun DenisAlertSection(tick: Int) {
    val ctx = LocalContext.current
    val store = remember(tick) { Store(ctx) }
    var on by remember(tick) { mutableStateOf(store.alertsOn) }
    var max by remember(tick) { mutableIntStateOf(store.alertMax) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("드니스 알림", style = Type.head)
                Text("위험 시간 30분 전 예보, 딱 걸림, 밥 알림 · 끄면 바로 멈춰요", style = Type.small)
            }
            Switch(checked = on, onCheckedChange = {
                on = it; store.alertsOn = it
                FocusAlarm.scheduleNext(ctx)
                Meals.scheduleNext(ctx)
            })
        }
        if (on) {
            Text("하루 최대 ${max}번", style = Type.body)
            Slider(value = max.toFloat(), onValueChange = { max = it.toInt(); store.alertMax = max },
                valueRange = 1f..5f, steps = 3)
            Text("2시간 안에는 다시 부르지 않아요. '오늘 기록 끝'을 누른 날은 그날 더 안 불러요.", style = Type.small)
        }
    }
}

/** 안전: 이 앱은 상담이나 치료를 대신하지 않는다, 힘들 때 연락할 곳 */
@Composable
private fun SafetySection() {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("안전", style = Type.head)
        Text(Safety.DISCLAIMER, style = Type.body)
        Text("힘들 때: 자살예방상담전화 109(24시간, 문자 가능), 카카오톡 마들랜(24시간), 정신건강 위기상담전화 ${Safety.MENTAL}", style = Type.small)
        TextButton(onClick = { open = true }, contentPadding = PaddingValues(0.dp)) { Text("도움받을 곳 열기") }
    }
    if (open) SafetyScreen(false, onClose = { open = false })
}
