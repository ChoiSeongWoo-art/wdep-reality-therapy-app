package com.sungwoo.wdep

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val HM = DateTimeFormatter.ofPattern("HH:mm")
private val MD = DateTimeFormatter.ofPattern("M/d")

val OnTime = Color(0xFF2F6F73)
val Late = Color(0xFFE08A2E)
val NapGray = Color(0xFFB9B4AA)
private val Track = Color(0xFFECE8DF)

fun durText(m: Long): String = if (m < 60) "${m}분" else "${m / 60}시간 ${m % 60}분"

fun nightLabel(key: LocalDate): String =
    "${key.format(MD)} (${key.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)})"

fun originLabel(ctx: Context, pkg: String): String = when (pkg) {
    SAMSUNG_HEALTH -> "삼성 헬스"
    IMPORTED -> "삼성 헬스 파일"
    else -> try {
        ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }
}

@Composable
fun SleepTab(tick: Int) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var days by rememberSaveable { mutableIntStateOf(7) }
    var checked by remember { mutableStateOf(false) }
    var granted by remember { mutableStateOf<Set<String>?>(null) }
    var data by remember { mutableStateOf<SleepData?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<LocalDate?>(null) }
    var showRaw by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { reload++ }
    val scope = rememberCoroutineScope()
    var importMsg by remember { mutableStateOf<String?>(null) }
    var showImportHelp by remember { mutableStateOf(false) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            importMsg = "불러오는 중..."
            val r = withContext(Dispatchers.IO) { SleepImporter.importUris(ctx, uris) }
            val df = DateTimeFormatter.ofPattern("yyyy/M/d").withZone(ZoneId.systemDefault())
            importMsg = if (r.found > 0) {
                "수면 기록 ${r.found}개를 찾았고, 그중 ${r.added}개를 새로 넣었어요 (${df.format(r.first!!)} ~ ${df.format(r.last!!)})." +
                    (r.error?.let { "\n$it" } ?: "")
            } else r.error
            reload++
        }
    }

    LaunchedEffect(tick, reload, days) {
        granted = SleepRepo.granted(ctx)
        checked = true
        data = SleepRepo.load(ctx, days, SleepRepo.state(ctx, granted) == HcState.READY)
    }
    val state = SleepRepo.state(ctx, granted)
    val bed = store.bedtime
    val wake = store.waketime
    val currentKey = store.nightKey()
    val eveningNow = LocalDateTime.now().hour >= 12

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("수면", fontSize = 26.sp, fontWeight = FontWeight.Bold)

        // ── 연결 상태 ──
        if (checked) when (state) {
            HcState.NO_PERMISSION -> NoticeCard("워치 수면 기록이 아직 연결되지 않았어요.") {
                Button(onClick = { permLauncher.launch(SLEEP_PERMS) }) { Text("수면 기록 읽기 허용") }
            }
            HcState.NEEDS_UPDATE -> NoticeCard("헬스 커넥트 업데이트가 필요해요. 그전에는 직접 넣은 기록만 보여요.") {}
            HcState.UNAVAILABLE -> NoticeCard("이 폰에서 헬스 커넥트를 쓸 수 없어요. 직접 넣은 기록만 보여요.") {}
            HcState.READY -> {}
        }

        val d = data
        if (d != null && state == HcState.READY) {
            val missing = d.nights.count { it.main.isEmpty() && !(it.key == currentKey && eveningNow) }
            when {
                d.error != null -> NoticeCard("헬스 커넥트에서 기록을 읽다가 오류가 났어요.\n${d.error}") {
                    SyncButtons(ctx) { reload++ }
                }
                d.raw.isEmpty() -> NoticeCard("헬스 커넥트에 수면 기록이 하나도 없어요. 삼성 헬스가 아직 수면을 보내지 않은 상태예요.") {
                    SyncSteps(); SyncButtons(ctx) { reload++ }
                }
                missing > 0 -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("기록이 빠진 밤 ${missing}일", color = Late, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { showHelp = !showHelp }) { Text(if (showHelp) "닫기" else "해결 방법") }
                    }
                    if (showHelp) NoticeCard(null) { SyncSteps(); SyncButtons(ctx) { reload++ } }
                }
            }
        }

        // ── 기간 ──
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(7, 14, 30).forEach { n ->
                FilterChip(selected = days == n, onClick = { days = n; selected = null }, label = { Text("${n}일") })
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { reload++ }) { Text("다시 불러오기") }
        }

        if (d == null) { Text("불러오는 중...", color = Color.Gray); return@Column }

        // ── 한눈에 보기 ──
        Summary(d.nights, bed, days)

        // ── 그래프: 하루 한 줄 ──
        SleepRows(d.nights, bed, wake, selected, currentKey, eveningNow) { key ->
            selected = if (selected == key) null else key
        }
        LegendRow()
        Text("줄을 누르면 그날 밤을 자세히 볼 수 있어요. 빈 날은 직접 넣을 수 있어요.", fontSize = 12.sp, color = Color.Gray)

        selected?.let { key ->
            d.nights.firstOrNull { it.key == key }?.let { n ->
                NightDetail(n, bed, ctx) {
                    manualEntry(ctx, store, key, bed, wake) { reload++ }
                }
            }
        }

        // ── 지난 기록 불러오기 ──
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(14.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("지난 기록 불러오기", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("헬스 커넥트로 안 넘어온 지난 수면은 삼성 헬스 데이터 파일로 넣을 수 있어요.", fontSize = 13.sp)
                TextButton(onClick = { showImportHelp = !showImportHelp }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (showImportHelp) "▲ 파일 받는 방법 닫기" else "▼ 파일 받는 방법")
                }
                if (showImportHelp) {
                    Text(
                        "1. 삼성 헬스 → ⋮ → 설정 → 삼성 계정과 동기화 → 지금 동기화\n" +
                            "2. privacy.samsung.com에 삼성 계정으로 로그인 → 데이터 다운로드 요청 → Samsung Health 선택\n" +
                            "3. 파일이 준비됐다는 안내가 오면 폰에 내려받기\n" +
                            "4. 아래 버튼으로 받은 zip 파일 고르기. 안 열리면 압축을 풀고 이름에 sleep이 들어간 파일을 고르기",
                        fontSize = 13.sp, lineHeight = 19.sp
                    )
                    OutlinedButton(onClick = {
                        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://privacy.samsung.com"))) } catch (_: Exception) {}
                    }) { Text("privacy.samsung.com 열기") }
                }
                Button(onClick = { pickFiles.launch(arrayOf("*/*")) }) { Text("삼성 헬스 파일 고르기") }
                importMsg?.let { Text(it, fontSize = 13.sp, color = if (it.contains("넣었어요")) OnTime else Warn) }
            }
        }

        // ── 원본 기록 ──
        if (d.raw.isNotEmpty() || state == HcState.READY) {
            TextButton(onClick = { showRaw = !showRaw }) {
                Text((if (showRaw) "▲ " else "▼ ") + "원본 기록 ${d.raw.size}개 보기 (헬스 커넥트·파일)")
            }
            if (showRaw) {
                Text("삼성 헬스 화면과 비교해 보세요. 여기 없는 날은 삼성 헬스가 아직 헬스 커넥트로 보내지 않은 거예요.", fontSize = 12.sp, color = Color.Gray)
                d.raw.forEach { r ->
                    Text(
                        "${r.start.format(DateTimeFormatter.ofPattern("M/d HH:mm"))} → ${r.end.format(DateTimeFormatter.ofPattern("M/d HH:mm"))}" +
                            " · ${durText(Duration.between(r.start, r.end).toMinutes())} · ${originLabel(ctx, r.origin)}",
                        fontSize = 13.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun NoticeCard(text: String?, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFF6EBDD))) {
        Column(Modifier.padding(14.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (text != null) Text(text, fontSize = 14.sp)
            content()
        }
    }
}

@Composable
private fun SyncSteps() {
    Text(
        "1. 삼성 헬스 → ⋮ → 설정 → 헬스 커넥트에서 '수면'을 보내도록(쓰기) 허용해요.\n" +
            "2. 삼성 헬스 홈 화면을 아래로 당겨 동기화해요. 워치가 폰에 연결돼 있어야 해요.\n" +
            "3. 이 화면에서 '다시 불러오기'를 눌러요.\n" +
            "헬스 커넥트에 연결하기 전에 쌓인 기록은 넘어오지 않을 수 있어요. 그런 날은 줄을 눌러 직접 넣으면 돼요.",
        fontSize = 13.sp, lineHeight = 19.sp
    )
}

@Composable
private fun SyncButtons(ctx: Context, onReload: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            val i = ctx.packageManager.getLaunchIntentForPackage(SAMSUNG_HEALTH)
            if (i != null) ctx.startActivity(i) else Toast.makeText(ctx, "삼성 헬스를 찾지 못했어요", Toast.LENGTH_SHORT).show()
        }) { Text("삼성 헬스 열기") }
        OutlinedButton(onClick = {
            try { ctx.startActivity(HealthConnectClient.getHealthConnectManageDataIntent(ctx)) }
            catch (_: Exception) { Toast.makeText(ctx, "헬스 커넥트 화면을 열지 못했어요", Toast.LENGTH_SHORT).show() }
        }) { Text("헬스 커넥트") }
    }
}

@Composable
fun Summary(nights: List<NightSleep>, bed: LocalTime, days: Int) {
    val slept = nights.filter { it.minutes != null }
    if (slept.isEmpty()) return
    val avg = slept.mapNotNull { it.minutes }.average().toLong()
    val onTime = slept.count { !it.start!!.isAfter(targetBed(it.key, bed)) }
    val gaps = slept.mapNotNull { n ->
        n.pressAt?.let { p -> Duration.between(p, n.start).toMinutes().takeIf { it >= 0 } }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatBox("평균 수면", durText(avg), Modifier.weight(1f))
        StatBox("목표(${bed.format(HM)}) 전에 잠든 날", "${onTime}일 / ${slept.size}일", Modifier.weight(1f))
    }
    if (gaps.isNotEmpty()) {
        StatBox("'잘게요' 누르고 잠들기까지 평균", durText(gaps.average().toLong()), Modifier.fillMaxWidth())
    }
    // 가장 최근 밤부터 거꾸로 세어, 목표 시각 전에 잠든 밤이 몇 밤 이어졌는지
    val streak = slept.sortedByDescending { it.key }
        .takeWhile { !it.start!!.isAfter(targetBed(it.key, bed)) }.size
    StatBox(
        "목표 지키기",
        if (streak > 0) "${streak}밤 연속으로 지켰어요" else "가장 최근 밤은 목표보다 늦게 잠들었어요",
        Modifier.fillMaxWidth()
    )
    // '조금 더'를 고른 밤과 안 고른 밤의 잔 시간을 비교한다 (둘 다 있을 때만)
    val withLater = slept.filter { it.laterCount > 0 }.mapNotNull { it.minutes }
    val noLater = slept.filter { it.laterCount == 0 }.mapNotNull { it.minutes }
    if (withLater.isNotEmpty() && noLater.isNotEmpty()) {
        val diff = noLater.average().toLong() - withLater.average().toLong()
        StatBox(
            "'조금 더'를 고른 밤 ${withLater.size}번 vs 안 고른 밤 ${noLater.size}번",
            "평균 ${durText(withLater.average().toLong())} vs ${durText(noLater.average().toLong())}" +
                if (diff > 0) " (${durText(diff)} 덜 잠)" else "",
            Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun StatBox(title: String, value: String, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Color(0xFFD7E8E6))) {
        Column(Modifier.padding(12.dp)) {
            Text(title, fontSize = 12.sp, color = Color.DarkGray)
            Text(value, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** 그래프 가로축 범위: 그날 정오부터 잰 분 */
private fun off(key: LocalDate, t: LocalDateTime): Long = Duration.between(key.atTime(12, 0), t).toMinutes()

private fun hourLabel(offsetMin: Long): String {
    val h = ((offsetMin / 60) + 12).mod(24)
    return "${h}시"
}

/** 하루 한 줄짜리 수면 그래프. 왼쪽은 날짜, 가운데 막대는 잠든 시각~깬 시각, 오른쪽은 잔 시간. */
@Composable
fun SleepRows(
    nights: List<NightSleep>, bed: LocalTime, wake: LocalTime,
    selected: LocalDate?, currentKey: LocalDate, eveningNow: Boolean,
    onSelect: (LocalDate) -> Unit,
) {
    // 보여 줄 시간 범위를 기록에 맞춰 정한다
    val values = buildList {
        nights.forEach { n ->
            n.start?.let { add(off(n.key, it)) }
            n.end?.let { add(off(n.key, it)) }
            n.pressAt?.let { add(off(n.key, it)) }
            add(off(n.key, targetBed(n.key, bed)))
            add(off(n.key, targetWake(n.key, wake)))
        }
    }
    var lo = ((values.minOrNull() ?: 600L) - 30).floorDiv(60L) * 60
    var hi = (((values.maxOrNull() ?: 1320L) + 30 + 59).floorDiv(60L)) * 60
    lo = lo.coerceIn(360L, 1080L)
    hi = hi.coerceIn(lo + 480L, 1800L)
    val span = (hi - lo).toFloat()
    val step = if (hi - lo <= 720) 120L else 180L
    val ticks = generateSequence(((lo + step - 1).floorDiv(step)) * step) { it + step }.takeWhile { it <= hi }.toList()

    val labelW = 64.dp
    val durW = 66.dp

    Column(Modifier.fillMaxWidth()) {
        // 시각 눈금
        Row(Modifier.fillMaxWidth().height(18.dp)) {
            Spacer(Modifier.width(labelW))
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                ticks.forEach { t ->
                    val x = maxWidth * ((t - lo) / span) - 15.dp
                    Text(
                        hourLabel(t), fontSize = 10.sp, color = Color.Gray, maxLines = 1,
                        modifier = Modifier.offset(x = x.coerceIn(0.dp, maxWidth - 30.dp)).width(30.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(Modifier.width(durW))
        }
        nights.reversed().forEach { n ->
            val isSel = n.key == selected
            val pending = n.main.isEmpty() && n.key == currentKey && eveningNow
            Row(
                Modifier.fillMaxWidth().height(32.dp)
                    .background(if (isSel) Color(0xFFDDE9E8) else Color.Transparent, RoundedCornerShape(6.dp))
                    .clickable { onSelect(n.key) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (n.key == currentKey && eveningNow) "오늘 밤" else nightLabel(n.key),
                    Modifier.width(labelW).padding(start = 4.dp), fontSize = 12.sp,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal
                )
                Canvas(Modifier.weight(1f).fillMaxHeight()) {
                    drawRow(n, bed, wake, lo, span, ticks)
                }
                val m = n.minutes
                Text(
                    when { m != null -> durText(m); pending -> "아직"; else -> "기록 없음" },
                    Modifier.width(durW).padding(end = 2.dp), fontSize = 11.sp, textAlign = TextAlign.End,
                    color = when {
                        m == null -> Color.Gray
                        n.source == "직접" -> Color.DarkGray
                        else -> Ink
                    },
                    fontWeight = if (m != null) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

private fun DrawScope.drawRow(n: NightSleep, bed: LocalTime, wake: LocalTime, lo: Long, span: Float, ticks: List<Long>) {
    val w = size.width; val h = size.height
    fun x(t: LocalDateTime): Float = (((off(n.key, t) - lo) / span).coerceIn(0f, 1f)) * w
    // 바탕과 눈금선
    drawRoundRect(Track, Offset(0f, h * 0.2f), Size(w, h * 0.6f), CornerRadius(h * 0.3f))
    ticks.forEach { t ->
        val xx = ((t - lo) / span) * w
        drawLine(Color(0x1A000000), Offset(xx, 0f), Offset(xx, h), 1f)
    }
    // 목표 취침(빨간 점선)·기상(회색 점선)
    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
    val xb = x(targetBed(n.key, bed))
    drawLine(Warn, Offset(xb, 0f), Offset(xb, h), 3f, pathEffect = dash)
    val xw = x(targetWake(n.key, wake))
    drawLine(Color(0xFF8C99A3), Offset(xw, 0f), Offset(xw, h), 2f, pathEffect = dash)
    // 낮잠
    n.naps.forEach { s ->
        val x1 = x(s.start); val x2 = x(s.end)
        if (x2 - x1 > 1f) drawRoundRect(NapGray, Offset(x1, h * 0.32f), Size(x2 - x1, h * 0.36f), CornerRadius(h * 0.18f))
    }
    // 본 수면: 목표 시각 전에 잠들면 초록, 늦으면 주황. 직접 넣은 기록은 흐리게
    val start = n.start
    if (start != null) {
        val late = start.isAfter(targetBed(n.key, bed))
        val base = if (late) Late else OnTime
        val color = if (n.source == "직접") base.copy(alpha = 0.45f) else base
        // 수면 중 깬 시간은 따로 표시하지 않고, 잠든 시각~깬 시각을 한 막대로 그린다
        val x1 = x(start); val x2 = x(n.end ?: start)
        drawRoundRect(color, Offset(x1, h * 0.2f), Size((x2 - x1).coerceAtLeast(3f), h * 0.6f), CornerRadius(h * 0.3f))
    }
    // '잘게요' 누른 시각
    n.pressAt?.let {
        val c = Offset(x(it), h / 2)
        drawCircle(Moon, h * 0.2f, c)
        drawCircle(Ink, h * 0.2f, c, style = Stroke(2f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LegendRow() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LegendBox(OnTime, "목표 전에 잠듦")
        LegendBox(Late, "목표보다 늦게 잠듦")
        LegendBox(NapGray, "따로 잔 잠")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(Moon, CircleShape))
            Spacer(Modifier.width(4.dp)); Text("잘게요 누름", fontSize = 12.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(2.dp).height(12.dp).background(Warn))
            Spacer(Modifier.width(4.dp)); Text("목표 취침 시각", fontSize = 12.sp)
        }
    }
}

@Composable
private fun LegendBox(c: Color, t: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 14.dp, height = 8.dp).background(c, RoundedCornerShape(4.dp)))
        Spacer(Modifier.width(4.dp)); Text(t, fontSize = 12.sp)
    }
}

@Composable
private fun NightDetail(n: NightSleep, bed: LocalTime, ctx: Context, onManual: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(14.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${nightLabel(n.key)} 밤", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            val s = n.start; val e = n.end; val m = n.minutes
            if (s != null && e != null && m != null) {
                Text("잠든 시각 ${s.format(HM)} → 깬 시각 ${e.format(HM)}")
                Text("잔 시간 ${durText(m)}")
                val diff = Duration.between(targetBed(n.key, bed), s).toMinutes()
                Text(
                    if (diff <= 0) "목표 시각(${bed.format(HM)})보다 ${durText(-diff)} 일찍 잠들었어요" else "목표 시각(${bed.format(HM)})보다 ${durText(diff)} 늦게 잠들었어요",
                    color = if (diff <= 0) OnTime else Late, fontWeight = FontWeight.SemiBold
                )
            } else {
                Text("이 밤의 수면 기록이 없어요.", color = Color.Gray)
            }
            n.naps.forEach { Text("따로 잔 잠 ${it.start.format(HM)}~${it.end.format(HM)} (${durText(it.minutes)})", fontSize = 13.sp) }
            Text(
                "'잘게요' 누른 시각: " + (n.pressAt?.format(HM) ?: "안 누름") +
                    (if (n.pressAt != null && s != null && !s.isBefore(n.pressAt)) " → ${durText(Duration.between(n.pressAt, s).toMinutes())} 뒤 잠듦" else ""),
                fontSize = 14.sp
            )
            Text("'조금 더 할게요' 고른 횟수: ${n.laterCount}번", fontSize = 14.sp)
            val checks = remember(n.key) { Store(ctx).bedChecks(n.key) }
            if (checks.isNotEmpty()) {
                Text("취침 점검에 쓴 답", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                checks.forEach { c ->
                    val at = runCatching { java.time.LocalDateTime.parse(c.at).format(HM) }.getOrDefault("")
                    Text("$at ${c.decision}: ${c.doing.ifBlank { "(안 씀)" }} (${c.eval})", fontSize = 13.sp, color = Color.DarkGray)
                }
            }
            val src = when (n.source) {
                "헬스" -> n.origins.joinToString(", ") { originLabel(ctx, it) }.ifEmpty { "헬스 커넥트" }
                "직접" -> "직접 넣음"
                else -> ""
            }
            if (src.isNotEmpty()) Text("출처: $src", fontSize = 12.sp, color = Color.Gray)
            if (n.source != "헬스") {
                OutlinedButton(onClick = onManual) { Text(if (n.source == "직접") "직접 넣은 기록 고치기" else "이 밤 수면 직접 넣기") }
            }
        }
    }
}

private fun manualEntry(ctx: Context, store: Store, key: LocalDate, bed: LocalTime, wake: LocalTime, done: () -> Unit) {
    TimePickerDialog(ctx, { _, sh, sm ->
        TimePickerDialog(ctx, { _, eh, em ->
            val start = (if (sh < 12) key.plusDays(1) else key).atTime(sh, sm)
            var end = key.plusDays(1).atTime(eh, em)
            if (!end.isAfter(start)) end = end.plusDays(1)
            store.setManualSleep(key, start, end)
            Toast.makeText(ctx, "${nightLabel(key)} 밤 수면을 저장했어요.", Toast.LENGTH_SHORT).show()
            done()
        }, wake.hour, wake.minute, true).apply { setTitle("일어난 시각") }.show()
    }, bed.hour, bed.minute, true).apply { setTitle("잠든 시각") }.show()
}
