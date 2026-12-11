package com.sungwoo.wdep

import android.content.Context
import android.net.Uri
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 휴대폰 안의 기록을 모아 정령이 받은 힘을 계산한다 */
object SpiritData {
    fun day(s: Store, date: LocalDate, now: LocalDateTime = LocalDateTime.now()): SpiritDay {
        val from = date.atTime(UsageCalc.SHEET_START_HOUR, 0)
        val to = minOf(from.plusDays(1), now)
        val sessions = s.studyAll(now).sumOf { seg ->
            val a = maxOf(seg.start, from); val b = minOf(seg.end, to)
            if (b.isAfter(a)) Duration.between(a, b).toMinutes().toInt() else 0
        }
        val study = maxOf(sessions + (s.usage(date)?.study?.sum() ?: 0), s.dailyStudy(date) ?: 0)
        val slept = s.pressAt(date)?.let { !it.isAfter(targetBed(date, s.bedtime)) } ?: false
        val (noticed, changed) = s.workThrough(date)
        val all = s.studyAll(now)
        val planDone = s.planBlocks(date).count { PlannerCalc.result(it, all, now).state == PlanResult.State.DONE }
        val tried = s.experiments().count { it.date == date && it.done == true }
        val decided = s.script.decidedAt.take(10) == date.toString()
        return SpiritDay(date, study, slept, s.move(date)?.steps?.sum() ?: 0, s.notes(date), noticed, changed, planDone, tried, decided)
    }

    /** 지난 2주 글로 인지행동치료 읽기 (장부는 건드리지 않음) */
    fun cbtRead(s: Store, now: LocalDateTime): CbtRead {
        val today = UsageCalc.sheetDate(now)
        val days = (0L..13L).map { day(s, today.minusDays(it), now).let { d -> d.copy(notes = d.written) } }
        return Cbt.read(days, s.docs().map { it.title + ". " + it.text }, s.experiments(), s.script)
    }

    class Snapshot(
        val today: SpiritDay, val yesterday: SpiritDay, val total: Int, val gained: Int,
        val peopleDaysRecent: Int,
        val days: List<SpiritDay> = emptyList(),
        val cbt: CbtRead? = null,
        val life: Say? = null,
        val lateLastNight: Boolean = false,
        val lateRun: Int = 0,   // 어젯밤부터 거꾸로 며칠 내리 늦게 잤는지
    )

    /** 최근 14일을 다시 계산해 장부에 더하고 (줄지는 않음), 전체 힘을 돌려준다 */
    fun snapshot(s: Store, now: LocalDateTime = LocalDateTime.now()): Snapshot {
        val today = UsageCalc.sheetDate(now)
        val days = (0L..13L).map { day(s, today.minusDays(it), now) }
        s.mergeSpiritLedger(days.associate { d -> d.date.toString() to SpiritCalc.gains(d).sumOf { it.points } })
        val total = s.spiritLedger().values.sum()
        val gained = if (s.spiritSeen < 0) 0 else (total - s.spiritSeen).coerceAtLeast(0)
        s.spiritSeen = total
        val people = days.drop(1).take(4).count { d -> d.notes.any(SpiritCalc::withPeople) }
        val script = s.script
        val exps = s.experiments()
        val written = days.map { it.copy(notes = it.written) }
        val cbt = Cbt.read(written, s.docs().map { it.title + ". " + it.text }, exps, script)
        // 전날 밤(목표 취침 시각 뒤) 폰을 30분 넘게 썼는지
        val late = days.map { d -> (s.usage(d.date.minusDays(1))?.bedAfter ?: 0) >= 30 }
        val life = Cbt.lifeLine(written.map { Cbt.thoughts(it.notes).isNotEmpty() }, late)
        val run = late.takeWhile { it }.size
        return Snapshot(days[0], days[1], total, gained, people, days, cbt, life, late[0], run)
    }
}

/** VRoid 에서 만든 정령 모습 파일. 어린 모습과 다 자란 모습 */
object SpiritModels {
    enum class Kind(val file: String, val label: String) { YOUNG("young", "어린 모습"), ADULT("adult", "다 자란 모습") }

    class Loaded(val glb: ByteArray, val rig: Vrm.Rig, val key: String)

    private fun dir(ctx: Context) = File(ctx.filesDir, "spirit").also { it.mkdirs() }
    private fun glb(ctx: Context, k: Kind) = File(dir(ctx), "${k.file}.glb")
    private fun rig(ctx: Context, k: Kind) = File(dir(ctx), "${k.file}.json")

    fun has(ctx: Context, k: Kind) = glb(ctx, k).exists() && rig(ctx, k).exists()

    /** 고른 파일을 읽어 앱이 그리기 좋게 고쳐 저장한다. 실패하면 까닭을 돌려준다 */
    fun import(ctx: Context, uri: Uri, k: Kind): String? = runCatching {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return "파일을 열지 못했어요."
        if (!Vrm.isGlb(bytes)) return "VRM 파일이 아니에요. VRoid에서 'VRM 내보내기'로 만든 파일을 골라 주세요."
        val p = Vrm.prepare(bytes)
        glb(ctx, k).writeBytes(p.glb)
        rig(ctx, k).writeText(p.rig.toJson().toString())
        null
    }.getOrElse { "파일을 읽다가 문제가 생겼어요: ${it.message}" }

    fun remove(ctx: Context, k: Kind) { glb(ctx, k).delete(); rig(ctx, k).delete() }

    /** 단계에 맞는 모습. 앞의 세 단계는 어린 모습, 뒤의 두 단계는 다 자란 모습. 하나만 있으면 그것 */
    fun forStage(ctx: Context, stage: Int): Kind? {
        val want = if (stage <= 2) Kind.YOUNG else Kind.ADULT
        return want.takeIf { has(ctx, it) } ?: Kind.entries.firstOrNull { has(ctx, it) }
    }

    fun load(ctx: Context, k: Kind): Loaded? = runCatching {
        val g = glb(ctx, k)
        Loaded(g.readBytes(), Vrm.Rig.from(org.json.JSONObject(rig(ctx, k).readText())), "${k.file}:${g.lastModified()}")
    }.getOrNull()
}

private val Sky = PanelHi
private val Water = Accent
private val Sub = TextMid

@Composable
private fun SoftCard(content: @Composable ColumnScope.() -> Unit) = NightPanel(content = content)

/** 정령 주위를 천천히 도는 얇은 물 고리와 물방울. 뒤쪽 반은 정령 뒤에, 앞쪽 반은 앞에 그린다 */
private fun DrawScope.ring(turn: Float, stage: Int, front: Boolean) {
    val rings = if (stage >= 3) 2 else 1
    for (r in 0 until rings) {
        val cy = size.height * (0.62f - 0.2f * r)
        val rx = size.width * (0.36f - 0.05f * r); val ry = rx * 0.22f
        val topLeft = Offset(size.width / 2 - rx, cy - ry)
        drawArc(Water.copy(alpha = if (front) 0.55f else 0.25f), if (front) 0f else 180f, 180f, false, topLeft, Size(rx * 2, ry * 2), style = Stroke(2.5f))
        val drops = 3 + stage
        for (i in 0 until drops) {
            val a = 2 * PI * (turn + i.toFloat() / drops + r * 0.5f)
            val inFront = sin(a) > 0
            if (inFront != front) continue
            val p = Offset(size.width / 2 + rx * cos(a).toFloat(), cy + ry * sin(a).toFloat())
            val rad = if (inFront) 6f else 4f
            drawCircle(Color.White.copy(alpha = 0.9f), rad, p)
            drawCircle(Water.copy(alpha = 0.6f), rad, p, style = Stroke(1.5f))
        }
    }
}

private fun DrawScope.sparkles(turn: Float, stage: Int) {
    val n = 4 + stage * 2
    for (i in 0 until n) {
        val ph = (turn * 2f + i * 0.37f) % 1f
        val x = size.width * ((i * 0.618f) % 1f)
        val y = size.height * (0.9f - ph * 0.8f)
        val a = sin(PI * ph).toFloat() * 0.7f
        drawCircle(Color.White.copy(alpha = a), 3f + (i % 3), Offset(x, y))
    }
}

@Composable
internal fun Spirit3D(m: SpiritModels.Loaded, scale: Float, cheer: Int, modifier: Modifier) {
    var r by remember { mutableStateOf<SpiritRenderer?>(null) }
    AndroidView(factory = { c ->
        TextureView(c).also { tv ->
            r = SpiritRenderer(tv).also { it.stageScale = scale; it.load(m.glb, m.rig); it.start() }
        }
    }, modifier = modifier)
    LaunchedEffect(scale) { r?.stageScale = scale }
    LaunchedEffect(cheer) { if (cheer > 0) r?.cheer() }
    DisposableEffect(Unit) { onDispose { r?.stop() } }
}

@Composable
internal fun ModelFilesCard(onChanged: (String) -> Unit, msg: String) {
    val ctx = LocalContext.current
    var which by remember { mutableStateOf(SpiritModels.Kind.YOUNG) }
    var busy by remember { mutableStateOf(false) }
    var ver by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val err = withContext(Dispatchers.IO) { SpiritModels.import(ctx, uri, which) }
                busy = false; ver++
                onChanged(err ?: "${which.label}을 넣었어요.")
            }
        }
    }
    SoftCard {
        Text("정령 모습 파일", fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("VRoid에서 VRM으로 내보낸 파일을 넣어요. 처음 세 단계는 어린 모습, 그다음은 다 자란 모습으로 보여요.", fontSize = 12.sp, color = Sub, lineHeight = 18.sp)
        key(ver) {
            SpiritModels.Kind.entries.forEach { k ->
                val has = SpiritModels.has(ctx, k)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(k.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (has) "넣어 둠" else "아직 없음", fontSize = 12.sp, color = if (has) Water else Sub)
                    }
                    if (has) TextButton(onClick = { SpiritModels.remove(ctx, k); ver++; onChanged("${k.label}을 뺐어요.") }) { Text("빼기", color = Sub) }
                    Button(
                        onClick = { which = k; pick.launch(arrayOf("*/*")) }, enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Sky, contentColor = Water),
                        elevation = null,
                    ) { Text(if (has) "바꾸기" else "고르기") }
                }
            }
        }
        if (busy) Text("파일을 읽는 중이에요…", fontSize = 12.sp, color = Sub, modifier = Modifier.padding(top = 8.dp))
        else if (msg.isNotEmpty()) Text(msg, fontSize = 12.sp, color = Sub, modifier = Modifier.padding(top = 8.dp))
    }
}

/** 다른 앱 위에 나타날 때 쓰는 작은 정령: 뒤의 빛, 3D 정령(파일이 있으면), 물 고리 */
@Composable
internal fun SpiritMini(modifier: Modifier) {
    val ctx = LocalContext.current
    val anim = rememberInfiniteTransition(label = "mini")
    val turn by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "turn")
    val pulse by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(3400), RepeatMode.Reverse), label = "pulse")
    var model by remember { mutableStateOf<SpiritModels.Loaded?>(null) }
    var stage by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        stage = SpiritCalc.stageIndex(Store(ctx).spiritLedger().values.sum())
        val k = SpiritModels.forStage(ctx, stage)
        model = if (k == null || !Filament3D.ready) null else withContext(Dispatchers.IO) { SpiritModels.load(ctx, k) }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height * 0.5f)
            val r = size.minDimension * 0.5f
            drawCircle(Brush.radialGradient(listOf(Water.copy(alpha = 0.55f + 0.15f * pulse), Color.Transparent), c, r), r, c)
            ring(turn, stage, front = false)
        }
        val m = model
        if (m != null) key(m.key) { Spirit3D(m, 1f, 1, Modifier.fillMaxSize()) }
        else SpiritFigure(stage, 0, Modifier.fillMaxSize().padding(6.dp))
        Canvas(Modifier.fillMaxSize()) { ring(turn, stage, front = true); sparkles(turn, stage) }
    }
}
