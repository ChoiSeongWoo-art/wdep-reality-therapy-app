package com.sungwoo.wdep

import android.Manifest
import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.location.Address
import android.location.Geocoder
import android.location.LocationManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.util.Locale

/** 기록하기에 붙인 사진. 앱 안 저장 공간에만 둔다 (드라이브로 보내지 않음) */
object Photos {
    private fun dir(ctx: Context) = File(ctx.filesDir, "photos").apply { mkdirs() }

    fun file(ctx: Context, name: String) = File(dir(ctx), name)

    /** 고른 사진을 긴 쪽 1600픽셀로 줄여 앱 안에 복사한다. 파일 이름을 돌려준다 */
    fun save(ctx: Context, uri: Uri): String? = runCatching {
        val src = ImageDecoder.createSource(ctx.contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { dec, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = maxOf(w, h) / 1600.0
            if (scale > 1) dec.setTargetSize((w / scale).toInt(), (h / scale).toInt())
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val name = "note-${System.currentTimeMillis()}.jpg"
        FileOutputStream(file(ctx, name)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        name
    }.getOrNull()

    fun thumb(ctx: Context, name: String, max: Int = 700): Bitmap? = runCatching {
        val f = file(ctx, name)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= max) sample *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    fun delete(ctx: Context, name: String) {
        if (name.isNotBlank()) runCatching { file(ctx, name).delete() }
    }
}

/** 지금 있는 곳의 동네 이름. 좌표는 저장하지 않고 이름만 쓴다 */
object Places {
    fun granted(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun lookup(ctx: Context, done: (String?) -> Unit) {
        val lm = ctx.getSystemService(LocationManager::class.java)
        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> { done(null); return }
        }
        try {
            lm.getCurrentLocation(provider, null, ctx.mainExecutor) { loc ->
                val l = loc ?: runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
                if (l == null) done(null) else name(ctx, l.latitude, l.longitude, done)
            }
        } catch (_: Exception) {
            done(null)
        }
    }

    private fun name(ctx: Context, lat: Double, lon: Double, done: (String?) -> Unit) {
        if (!Geocoder.isPresent()) { done(null); return }
        try {
            Geocoder(ctx, Locale.KOREA).getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                override fun onGeocode(list: MutableList<Address>) {
                    val n = list.firstOrNull()?.let { short(it) }
                    ctx.mainExecutor.execute { done(n) }
                }

                override fun onError(message: String?) {
                    ctx.mainExecutor.execute { done(null) }
                }
            })
        } catch (_: Exception) {
            done(null)
        }
    }

    /** "서울특별시 관악구 신림동"처럼 동네까지만 */
    private fun short(a: Address): String? =
        listOfNotNull(a.locality ?: a.adminArea, a.subLocality, a.thoroughfare)
            .filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { null }
}

/**
 * '기록하기' 화면: 날짜·시각, 위치, 사진, 글, 확인.
 * 감정·생각·관계로 나누는 건 AI가 하므로 글만 자유롭게 쓴다. 저장하면 그 시각의 시간 칸에 들어간다.
 */
@Composable
fun NoteScreen(start: Note, isNew: Boolean, onDismiss: () -> Unit, onSave: (Note) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var time by remember { mutableStateOf(start.time) }
    var text by remember { mutableStateOf(start.text) }
    var place by remember { mutableStateOf(start.place) }
    var placeMsg by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf(start.photo) }
    var thumb by remember { mutableStateOf<Bitmap?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(photo) {
        thumb = if (photo.isBlank()) null else withContext(Dispatchers.IO) { Photos.thumb(ctx, photo) }
    }

    fun fetchPlace() {
        placeMsg = "위치 정보 조회 중.."
        Places.lookup(ctx) { n ->
            if (n != null) { place = n; placeMsg = "" } else placeMsg = "위치를 찾지 못했어요. 눌러서 다시 해 보기"
        }
    }

    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) fetchPlace() else placeMsg = "위치 권한을 허용하지 않았어요. 위치 없이 적어도 돼요."
    }
    // 처음 쓸 때는 권한을 묻지 않는다. 이미 허용했으면 새 기록에 지금 위치를 넣는다
    LaunchedEffect(Unit) { if (isNew && place.isBlank() && Places.granted(ctx)) fetchPlace() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) { Photos.save(ctx, uri) }
            if (saved != null) {
                if (photo.isNotBlank() && photo != start.photo) Photos.delete(ctx, photo)
                photo = saved
            }
        }
    }

    fun cancel() {
        if (photo.isNotBlank() && photo != start.photo) Photos.delete(ctx, photo)
        onDismiss()
    }

    fun pickTime() {
        DatePickerDialog(ctx, { _, y, m, d ->
            TimePickerDialog(ctx, { _, h, mi ->
                time = LocalDateTime.of(y, m + 1, d, h, mi)
            }, time.hour, time.minute, false).show()
        }, time.year, time.monthValue - 1, time.dayOfMonth).show()
    }

    Dialog(onDismissRequest = { cancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Paper) {
            Column(Modifier.fillMaxSize().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { cancel() }) { Text("←", fontSize = 22.sp, color = Ink) }
                    Text("기록하기", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.width(56.dp))
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        "%d.%02d.%02d %s ▾".format(time.year, time.monthValue, time.dayOfMonth, UsageCalc.clock(time)),
                        fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { pickTime() }.padding(top = 8.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val label = when {
                            place.isNotBlank() -> "📍 $place"
                            placeMsg.isNotBlank() -> "📍 $placeMsg"
                            else -> "📍 위치 넣기"
                        }
                        Text(
                            label, fontSize = 15.sp, color = Color.Gray,
                            modifier = Modifier.weight(1f).clickable {
                                if (Places.granted(ctx)) fetchPlace()
                                else locLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                            }
                        )
                        if (place.isNotBlank()) TextButton(onClick = { place = "" }) { Text("빼기", fontSize = 13.sp) }
                    }
                    Box(
                        Modifier.size(130.dp).clip(RoundedCornerShape(14.dp))
                            .border(BorderStroke(1.dp, Color(0xFFD9D4C9)), RoundedCornerShape(14.dp))
                            .clickable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        contentAlignment = Alignment.Center
                    ) {
                        val b = thumb
                        if (b != null) Image(b.asImageBitmap(), "사진", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Text("🖼\n이미지 등록 +", fontSize = 13.sp, color = Color.Gray, textAlign = TextAlign.Center)
                    }
                    if (photo.isNotBlank()) {
                        TextButton(onClick = {
                            if (photo != start.photo) Photos.delete(ctx, photo)
                            photo = ""
                        }, contentPadding = PaddingValues(0.dp)) { Text("사진 빼기", fontSize = 13.sp) }
                    }
                    OutlinedTextField(
                        value = text, onValueChange = { text = it },
                        placeholder = { Text("이 순간의 상황과 감정을 적어보세요.") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp),
                        shape = RoundedCornerShape(14.dp),
                    )
                    Text(
                        "자유롭게 적으면 돼요. 감정·생각·누구와 무슨 일이 있었는지는 AI가 글에서 나눠서 정리해요. 사진은 휴대폰 안에만 두고, 위치는 동네 이름만 저장해요.",
                        fontSize = 12.sp, color = Color.Gray
                    )
                    if (!isNew) {
                        TextButton(onClick = { confirmDelete = true }, contentPadding = PaddingValues(0.dp)) {
                            Text("이 기록 지우기", color = Warn)
                        }
                    }
                }
                Button(
                    onClick = {
                        if (start.photo.isNotBlank() && photo != start.photo) Photos.delete(ctx, start.photo)
                        onSave(start.copy(time = time.withSecond(0).withNano(0), text = text.trim(), place = place, photo = photo))
                    },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp).height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222222)),
                ) { Text("확인", fontSize = 17.sp) }
            }
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("이 기록을 지울까요?") },
        text = { Text("글과 사진이 휴대폰에서 지워져요. 되돌릴 수 없어요.") },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                if (photo.isNotBlank() && photo != start.photo) Photos.delete(ctx, photo)
                Photos.delete(ctx, start.photo)
                onDelete()
            }) { Text("지우기", color = Warn) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } },
    )
}
