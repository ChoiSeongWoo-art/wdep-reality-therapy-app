package com.sungwoo.wdep

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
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

/** 설정: 위치 기록과 자주 가는 곳 이름 */
@Composable
fun PlaceSection(tick: Int) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var on by remember { mutableStateOf(store.placeEnabled) }
    var ask by remember { mutableStateOf(false) }
    var bgOk by remember(tick) { mutableStateOf(Places.backgroundGranted(ctx)) }
    var msg by remember { mutableStateOf("") }
    var named by remember(tick) { mutableStateOf(store.namedPlaces()) }
    var naming by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var newName by remember { mutableStateOf("") }

    fun turnOn() {
        store.placeEnabled = true; on = true
        msg = if (PlaceTracker.start(ctx)) "" else "위치 기록을 시작하지 못했어요. 휴대폰 위치가 켜져 있는지 봐 주세요."
    }

    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        bgOk = ok
        turnOn()
    }
    val fgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) {
            if (!Places.backgroundGranted(ctx)) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else { bgOk = true; turnOn() }
        } else msg = "위치 권한을 허용하지 않아서 켜지 않았어요."
    }

    Text("위치 기록", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "켜면 기록지 시간 칸마다 머문 곳(집, 도서관, 동네 이름)이 자동으로 들어가요.",
            fontSize = 13.sp, color = Color.DarkGray, modifier = Modifier.weight(1f)
        )
        Switch(checked = on, onCheckedChange = { v ->
            if (v) ask = true
            else { store.placeEnabled = false; on = false; PlaceTracker.stop(ctx); msg = "껐어요. 이제 위치를 기록하지 않아요." }
        })
    }
    if (on && !bgOk) {
        Text("폰을 안 보고 있을 때도 기록하려면 위치 권한을 '항상 허용'으로 바꿔 주세요.", fontSize = 13.sp, color = Warn)
        TextButton(onClick = {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
        }, contentPadding = PaddingValues(0.dp)) { Text("앱 권한 설정 열기") }
    }
    if (msg.isNotBlank()) Text(msg, fontSize = 13.sp, color = Color.Gray)

    Text("자주 가는 곳 이름", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    if (named.isEmpty()) Text("아직 없어요. 기록지 칸을 눌러 붙이거나, 지금 있는 곳에 붙일 수 있어요.", fontSize = 13.sp, color = Color.Gray)
    named.forEach { p ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("📍 ${p.name}", Modifier.weight(1f))
            TextButton(onClick = {
                store.saveNamedPlaces(named.filter { it != p }); named = store.namedPlaces()
            }) { Text("지우기", color = Warn, fontSize = 12.sp) }
        }
    }
    OutlinedButton(onClick = {
        if (!Places.granted(ctx)) {
            fgLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        } else {
            msg = "지금 위치를 찾는 중이에요."
            Places.current(ctx, { lat, lon -> msg = ""; naming = lat to lon }, { msg = "지금 위치를 찾지 못했어요." })
        }
    }) { Text("지금 있는 곳에 이름 붙이기") }

    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("위치를 기록할까요?", fontSize = 18.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("15분쯤마다, 150m 넘게 옮겼을 때만 휴대폰 위치를 기록해요. 배터리를 아끼려고 큰 이동만 봐요.")
                Text("정확한 좌표는 이 휴대폰 안에만 두고 60일이 지나면 지워요.")
                Text("기록지와 드라이브 파일에는 '집'처럼 붙인 이름이나 동네 이름만 들어가요.")
                Text("다음 화면에서 위치 권한을 묻고, 그다음 '항상 허용'을 고르면 폰을 안 볼 때도 기록돼요.")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                ask = false
                if (Places.granted(ctx)) {
                    if (!Places.backgroundGranted(ctx)) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else { bgOk = true; turnOn() }
                } else fgLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }) { Text("켜기") }
        },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("취소") } },
    )

    naming?.let { (lat, lon) ->
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text("지금 있는 곳 이름") },
            text = {
                OutlinedTextField(
                    value = newName, onValueChange = { newName = it.take(20) },
                    placeholder = { Text("예: 집, 도서관") }, singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newName.isNotBlank()) {
                        store.saveNamedPlaces(named.filter { it.name != newName.trim() } + NamedPlace(newName.trim(), lat, lon))
                        named = store.namedPlaces()
                    }
                    newName = ""; naming = null
                }) { Text("저장") }
            },
            dismissButton = { TextButton(onClick = { naming = null }) { Text("취소") } },
        )
    }
}
