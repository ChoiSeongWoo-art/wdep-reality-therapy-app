package com.sungwoo.wdep.watch

import android.Manifest
import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.*
import androidx.wear.input.RemoteInputIntentHelper
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

val Accent = Color(0xFF7FC4C7)
private val HM = DateTimeFormatter.ofPattern("H:mm")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { ToPhone.hello(this) }
        WatchBed.schedule(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent { MaterialTheme { WatchHome() } }
    }
}

@Composable
fun WatchHome() {
    val ctx = LocalContext.current
    val store = remember { WatchStore(ctx) }
    var studyStart by remember { mutableStateOf(store.studyStart) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var phone by remember { mutableStateOf<Boolean?>(null) }
    // 말로 한 기록: (말한 시각, 글)
    var heard by remember { mutableStateOf<Pair<LocalDateTime, String>?>(null) }
    var askedAt by remember { mutableStateOf(LocalDateTime.now()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now(); studyStart = store.studyStart
            phone = withContext(Dispatchers.IO) {
                runCatching { Tasks.await(Wearable.getNodeClient(ctx).connectedNodes).isNotEmpty() }.getOrNull()
            }
            delay(30_000)
        }
    }

    val keyboard = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val t = r.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence("text")?.toString() }
        if (!t.isNullOrBlank()) heard = askedAt to t
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val t = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!t.isNullOrBlank()) heard = askedAt to t
    }
    fun listen() {
        askedAt = LocalDateTime.now().withSecond(0).withNano(0)
        try {
            speech.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "지금 상황과 감정을 말해 주세요")
            )
        } catch (_: ActivityNotFoundException) {
            // 음성 인식 앱이 없으면 워치 입력 화면(음성·키보드)으로
            val i = RemoteInputIntentHelper.createActionRemoteInputIntent()
            RemoteInputIntentHelper.putRemoteInputsExtra(i, listOf(RemoteInput.Builder("text").setLabel("기록").build()))
            keyboard.launch(i)
        }
    }

    val list = rememberScalingLazyListState()
    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(list) }) {
        ScalingLazyColumn(Modifier.fillMaxWidth(), state = list) {
            item { Text("WDEP", fontSize = 16.sp, color = Accent) }

            val h = heard
            if (h != null) {
                item { Text("${h.first.format(HM)}에 말한 기록", fontSize = 12.sp, color = Color.LightGray) }
                item { Text(h.second, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 8.dp)) }
                item {
                    Chip(
                        onClick = {
                            ToPhone.note(ctx, h.first, h.second); heard = null
                            Toast.makeText(ctx, "폰 기록지에 넣었어요", Toast.LENGTH_SHORT).show()
                        },
                        label = { Text("폰에 저장") },
                        colors = ChipDefaults.primaryChipColors(), modifier = Modifier.fillMaxWidth()
                    )
                }
                item { Chip(onClick = { listen() }, label = { Text("다시 말하기") }, colors = ChipDefaults.secondaryChipColors(), modifier = Modifier.fillMaxWidth()) }
                item { CompactChip(onClick = { heard = null }, label = { Text("취소") }) }
                return@ScalingLazyColumn
            }

            item {
                val st = studyStart
                Chip(
                    onClick = { Study.toggle(ctx); studyStart = store.studyStart; now = LocalDateTime.now() },
                    label = { Text(if (st == null) "공부 시작" else "공부 끝") },
                    secondaryLabel = { Text(if (st == null) "열품타 대신 기록" else "${st.format(HM)}부터 ${BedPlan.elapsed(st, now)}") },
                    colors = if (st == null) ChipDefaults.primaryChipColors() else ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Chip(
                    onClick = { listen() },
                    label = { Text("말로 기록하기") },
                    secondaryLabel = { Text("그 시각 칸에 들어가요") },
                    colors = ChipDefaults.secondaryChipColors(), modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Chip(
                    onClick = { ctx.startActivity(Intent(ctx, BedCheckActivity::class.java)) },
                    label = { Text("취침 점검") },
                    secondaryLabel = {
                        Text(if (store.gotSettings) "취침 ${store.settings.bed.format(HM)}" else "폰 앱을 한 번 열어 주세요")
                    },
                    colors = ChipDefaults.secondaryChipColors(), modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Text(
                    when (phone) {
                        true -> "폰과 연결됨"
                        false -> "폰과 끊김. 기록은 워치에 모아 두었다가 연결되면 보내요"
                        null -> ""
                    },
                    fontSize = 11.sp, color = Color.Gray, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }
    }
}
