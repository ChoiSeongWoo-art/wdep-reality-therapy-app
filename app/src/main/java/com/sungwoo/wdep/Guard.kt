package com.sungwoo.wdep

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val HM = DateTimeFormatter.ofPattern("HH:mm")

/** 취침 시각에 뜨는 전체 화면 점검. 두 질문에 답해야 닫을 수 있다. */
class BedtimeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { /* 뒤로 가기로는 닫을 수 없음 */ }
        })
        val store = Store(this)
        val preview = intent.getBooleanExtra("preview", false)
        val later = if (preview) 0 else store.laterCount()
        val yKey = store.nightKey().minusDays(1)
        val yPress = store.pressAt(yKey)
        val yLater = store.laterCount(yKey)
        val lastNight = when {
            yPress != null && yLater > 0 -> "어젯밤에는 '조금 더'를 ${yLater}번 고르고 ${yPress.toLocalTime().format(HM)}에 '지금 잘게요'를 눌렀어요."
            yPress != null -> "어젯밤에는 ${yPress.toLocalTime().format(HM)}에 '지금 잘게요'를 눌렀어요."
            yLater > 0 -> "어젯밤에는 '조금 더'를 ${yLater}번 고르고 '지금 잘게요'는 누르지 않았어요."
            else -> null
        }
        // 이번에 '조금 더'를 고르면 몇 분 뒤에 다시 울리는지
        val nextRepeat = if (later + 1 >= 2) minOf(5, store.repeatMinutes) else store.repeatMinutes
        setContent {
            AppTheme {
                BedtimeScreen(
                    bedtime = store.bedtime,
                    repeat = nextRepeat,
                    earlier = later,
                    want = store.sleepWant(),
                    lastNight = lastNight,
                    waitSeconds = if (later >= 2) 15 else 0,
                    preview = preview,
                    onSleep = { doing, eval ->
                        if (preview) { finish(); return@BedtimeScreen }
                        store.addBedCheck(BedCheck(LocalDateTime.now().withNano(0).toString(), doing, eval, "지금 잘게요"))
                        store.markSlept()
                        Bedtime.clearNotification(this)
                        Bedtime.scheduleNext(this)
                        goHome(); finish()
                    },
                    onLater = { doing, eval ->
                        if (preview) { finish(); return@BedtimeScreen }
                        store.addBedCheck(BedCheck(LocalDateTime.now().withNano(0).toString(), doing, eval, "조금 더 할게요"))
                        Bedtime.clearNotification(this)
                        Bedtime.scheduleNext(this)
                        finish()
                    },
                )
            }
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
internal fun BedtimeScreen(
    bedtime: LocalTime, repeat: Int, earlier: Int, preview: Boolean,
    want: String?, lastNight: String?, waitSeconds: Int,
    onSleep: (String, String) -> Unit, onLater: (String, String) -> Unit,
) {
    var doing by remember { mutableStateOf("") }
    var eval by remember { mutableStateOf("") }
    val ready = doing.isNotBlank() && eval.isNotEmpty()
    // '조금 더'를 여러 번 고른 밤에는 이 버튼을 바로 못 누르게 잠시 기다리게 한다
    var left by remember { mutableIntStateOf(waitSeconds) }
    LaunchedEffect(Unit) { while (left > 0) { delay(1000); left-- } }
    Surface(Modifier.fillMaxSize(), color = Night) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(Modifier.height(24.dp))
            if (preview) Text("미리 보기: 답해도 기록되지 않아요", color = Moon, fontWeight = FontWeight.SemiBold)
            Text("취침 시각 ${bedtime.format(HM)}", color = Moon, fontSize = 15.sp)
            Text("지금 ${LocalTime.now().format(HM)}", color = NightText, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            if (earlier > 0) Text("오늘 밤 '조금 더'를 이미 ${earlier}번 골랐어요.", color = Moon)
            if (lastNight != null) Text(lastNight, color = Moon, fontSize = 14.sp)
            if (want != null) {
                Card(colors = CardDefaults.cardColors(containerColor = NightText.copy(alpha = 0.12f))) {
                    Column(Modifier.padding(14.dp)) {
                        Text("내가 원한다고 쓴 것 (W)", color = Moon, fontSize = 13.sp)
                        Text(want, color = NightText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Text("D. 지금 무엇을 하고 있나요?", color = NightText, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            OutlinedTextField(
                value = doing, onValueChange = { doing = it },
                placeholder = { Text("예: 침대에서 쇼츠 보는 중") },
                modifier = Modifier.fillMaxWidth(), colors = nightFieldColors()
            )
            Text(if (want != null) "E. 그 행동이 위의 W를 얻는 데 도움이 되나요?" else "E. 그 행동이 일찍 자고 싶은 마음(W)에 도움이 되나요?", color = NightText, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EVAL_CHOICES.forEach { c ->
                    FilterChip(selected = eval == c, onClick = { eval = c }, label = { Text(c) })
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { onSleep(doing.trim(), eval) }, enabled = ready,
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) { Text("지금 잘게요", fontSize = 18.sp) }
            OutlinedButton(
                onClick = { onLater(doing.trim(), eval) }, enabled = ready && left == 0,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (left > 0) "조금 더 할게요 (${left}초 뒤에 누를 수 있어요)"
                    else "조금 더 할게요 (${repeat}분 뒤 다시 울려요)",
                    color = NightText
                )
            }
            if (earlier >= 1) Text("'조금 더'를 2번 고르면 그다음부터 알림이 5분마다 울리고, 이 버튼은 15초 기다려야 눌려요.", color = Moon, fontSize = 13.sp)
            if (!ready) Text("두 질문에 답해야 버튼이 눌려요.", color = Moon, fontSize = 13.sp)
        }
    }
}

/** 취침 시간에 막아 둔 앱을 열면 나오는 화면 */
class BlockedActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = intent.getStringExtra("label") ?: "이 앱"
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { goHome() }
        })
        val store = Store(this)
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = Night) {
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, androidx.compose.ui.Alignment.CenterVertically)
                    ) {
                        Text("$app 은(는) ${store.waketime.format(HM)}까지 막혀 있어요", color = NightText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("지금 이 앱을 여는 게, 내가 정말 원하는 것(W)을 얻는 데 도움이 되나요?", color = Moon, fontSize = 16.sp)
                        if (!store.sleptTonight()) {
                            Button(onClick = {
                                startActivity(Intent(this@BlockedActivity, BedtimeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                finish()
                            }, modifier = Modifier.fillMaxWidth()) { Text("취침 점검하러 가기") }
                        }
                        OutlinedButton(onClick = { goHome() }, modifier = Modifier.fillMaxWidth()) {
                            Text("홈 화면으로", color = NightText)
                        }
                    }
                }
            }
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

/** 접근성 서비스: 지금 열린 앱 이름만 보고, 취침 시간에 막은 앱이면 돌려보낸다 */
class BlockerService : AccessibilityService() {
    private var lastPkg = ""
    private var lastAt = 0L

    /** 지금 앞에 있는 앱 (오래 쓰는 습관 알림에 씀) */
    private var fgPkg = ""
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val pm = getSystemService(android.os.PowerManager::class.java)
            val pkg = fgPkg
            if (pm.isInteractive && pkg.isNotEmpty()) {
                Thread { runCatching { HabitWatch.check(this@BlockerService, pkg) } }.start()
            }
            handler.postDelayed(this, 2 * 60_000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 60_000L)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        // 키보드와 상태 표시줄은 '앞에 있는 앱'으로 치지 않는다
        if (pkg != "com.android.systemui" && !pkg.contains("inputmethod") && !pkg.contains("honeyboard")) fgPkg = pkg
        val s = Store(this)
        if (!s.enforce || !s.inWindow() || pkg !in s.blockedApps) return
        val now = SystemClock.elapsedRealtime()
        if (pkg == lastPkg && now - lastAt < 1500) return
        lastPkg = pkg; lastAt = now
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { pkg }
        performGlobalAction(GLOBAL_ACTION_HOME)
        startActivity(
            Intent(this, BlockedActivity::class.java)
                .putExtra("label", label)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    override fun onInterrupt() {}
}
