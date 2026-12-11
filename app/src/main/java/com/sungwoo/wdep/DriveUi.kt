package com.sungwoo.wdep

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.delay

/** 설정: 구글 드라이브로 매일 기록 보내기 */
@Composable
fun DriveSection(tick: Int) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var on by remember { mutableStateOf(store.driveEnabled) }
    var status by remember(tick) { mutableStateOf(store.driveStatus) }
    var ask by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val sha1 = remember { DriveSync.certSha1(ctx) }

    // 켜져 있는 동안 올리기 결과를 몇 초마다 다시 읽는다
    LaunchedEffect(on) {
        while (on) { status = store.driveStatus; delay(3000) }
    }

    fun enable() {
        store.driveEnabled = true
        store.driveStatus = "켰어요. 어제 기록을 올리는 중이에요."
        on = true; status = store.driveStatus
        DriveSync.schedule(ctx)
        DriveSync.runNow(ctx)
    }

    fun fail(msg: String) {
        busy = false
        store.driveStatus = msg; status = msg
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        busy = false
        val token = runCatching {
            Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(res.data).accessToken
        }.getOrNull()
        if (token != null) enable() else fail("구글 로그인을 마치지 못했어요. 다시 켜 주세요.")
    }

    fun connect() {
        busy = true
        Identity.getAuthorizationClient(ctx).authorize(DriveSync.request())
            .addOnSuccessListener { r ->
                val sender = r.pendingIntent?.intentSender
                if (r.hasResolution() && sender != null) {
                    launcher.launch(IntentSenderRequest.Builder(sender).build())
                } else {
                    busy = false
                    enable()
                }
            }
            .addOnFailureListener { e -> fail(DriveSync.explain(e)) }
    }

    Text("구글 드라이브로 매일 기록 보내기", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("매일 오전 6시 30분쯤 전날 활동-기분기록지를 내 드라이브의 '${DriveSync.FOLDER}' 폴더에 글 파일로 올려요.", fontSize = 13.sp, color = Color.DarkGray)
        }
        Switch(
            checked = on, enabled = !busy,
            onCheckedChange = { v ->
                if (v) ask = true
                else {
                    store.driveEnabled = false; on = false
                    DriveSync.cancel(ctx)
                    store.driveStatus = "껐어요. 이제 드라이브로 보내지 않아요."; status = store.driveStatus
                }
            }
        )
    }
    if (busy) Text("구글 로그인 중…", fontSize = 13.sp, color = Color.Gray)
    if (status.isNotBlank()) Text(status, fontSize = 13.sp, color = if (on) Accent else Color.Gray)
    if (on) {
        OutlinedButton(onClick = {
            DriveSync.runNow(ctx)
            store.driveStatus = "어제 기록을 올리는 중이에요."; status = store.driveStatus
        }) { Text("어제 기록 지금 보내기") }
    }
    if (sha1 != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("앱 서명 SHA-1 (구글 클라우드 등록에 써요)\n$sha1", fontSize = 11.sp, color = Color.Gray, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("SHA-1", sha1))
                Toast.makeText(ctx, "SHA-1을 복사했어요", Toast.LENGTH_SHORT).show()
            }) { Text("복사") }
        }
    }

    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("기분 기록이 구글 드라이브로 나가요", fontSize = 18.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("켜면 매일 아침 전날 기록을 글 파일로 만들어 내 구글 드라이브 '${DriveSync.FOLDER}' 폴더에 올려요.")
                Text("들어가는 것: 시간 칸마다 활동, 기분, 내가 쓴 글, 장소 이름(붙인 이름이나 동네), 폰 사용·수면·공부 시간, 워치 심박·걸음·운동.")
                Text("사진과 정확한 위치(좌표)는 올리지 않아요.")
                Text("권한은 이 앱이 만든 파일만 보고 고칠 수 있는 것만 받아요. 언제든 여기서 끌 수 있어요.")
            }
        },
        confirmButton = { TextButton(onClick = { ask = false; connect() }) { Text("알겠어요, 켜기") } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("취소") } },
    )
}
