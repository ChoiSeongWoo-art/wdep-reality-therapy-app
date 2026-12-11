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
        val checks = store.bedChecks(store.nightKey())
        setContent {
            AppTheme {
                BedtimeScreen(
                    bedtime = store.bedtime,
                    repeat = store.repeatMinutes,
                    earlier = if (preview) 0 else checks.size,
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
private fun BedtimeScreen(
    bedtime: LocalTime, repeat: Int, earlier: Int, preview: Boolean,
    onSleep: (String, String) -> Unit, onLater: (String, String) -> Unit,
) {
    var doing by remember { mutableStateOf("") }
    var eval by remember { mutableStateOf("") }
    val ready = doing.isNotBlank() && eval.isNotEmpty()
    Surface(Modifier.fillMaxSize(), color = Night) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(Modifier.height(24.dp))
            if (preview) Text("미리 보기: 답해도 기록되지 않아요", color = Moon, fontWeight = FontWeight.SemiBold)
            Text("취침 시각 ${bedtime.format(HM)}", color = Moon, fontSize = 15.sp)
            Text("지금 ${LocalTime.now().format(HM)}", color = NightText, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            if (earlier > 0) Text("오늘 밤 ${earlier}번째 '조금 더'를 고른 뒤예요.", color = Moon)

            Text("D. 지금 무엇을 하고 있나요?", color = NightText, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            OutlinedTextField(
                value = doing, onValueChange = { doing = it },
                placeholder = { Text("예: 침대에서 쇼츠 보는 중") },
                modifier = Modifier.fillMaxWidth(), colors = nightFieldColors()
            )
            Text("E. 그 행동이 일찍 자고 싶은 마음(W)에 도움이 되나요?", color = NightText, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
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
                onClick = { onLater(doing.trim(), eval) }, enabled = ready,
                modifier = Modifier.fillMaxWidth()
            ) { Text("조금 더 할게요 (${repeat}분 뒤 다시 울려요)", color = NightText) }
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

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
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
