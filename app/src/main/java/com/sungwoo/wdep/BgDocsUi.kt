package com.sungwoo.wdep

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

/** 설정: 분석 배경 자료 (내 심리검사, 내 생애사) */
@Composable
fun BgDocsSection(tick: Int) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var ver by remember { mutableIntStateOf(0) }
    val docs = remember(tick, ver) { store.docs() }
    var open by remember { mutableStateOf<String?>(null) }

    Text("분석 배경 자료", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    Text(
        "심리검사 결과와 직접 쓴 생애사를 넣어 두면, 기록을 분석할 때 배경으로 함께 봐요. 아주 민감한 정보예요. " +
            "휴대폰 안에 저장하고, 아래 '구글 드라이브로 매일 기록 보내기'를 켠 경우에만 드라이브로 올려요.",
        fontSize = 13.sp, color = Color.DarkGray
    )
    listOf(BgDoc.TEST to "내 심리검사", BgDoc.LIFE to "내 생애사").forEach { (kind, label) ->
        Row(
            Modifier.fillMaxWidth().clickable { open = kind }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, Modifier.weight(1f))
            Text("${docs.count { it.kind == kind }}개", color = Accent, fontWeight = FontWeight.SemiBold)
        }
    }
    open?.let { kind -> DocsScreen(kind, store, onClose = { open = null; ver++ }) }
}

@Composable
private fun DocsScreen(kind: String, store: Store, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var ver by remember { mutableIntStateOf(0) }
    val docs = remember(ver) { store.docs().filter { it.kind == kind }.sortedByDescending { it.date.ifBlank { it.id.toString() } } }
    var editing by remember { mutableStateOf<BgDoc?>(null) }
    val title = if (kind == BgDoc.TEST) "내 심리검사" else "내 생애사"
    val folder = "${DriveSync.FOLDER}/${BgDoc.folderOf(kind)}"

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Paper) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onClose) { Text("←", fontSize = 22.sp, color = Ink) }
                    Text(title, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.width(56.dp))
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3D6))) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("민감한 정보예요", fontWeight = FontWeight.SemiBold)
                            Text(
                                (if (kind == BgDoc.TEST) "검사 점수와 유형은" else "생애사는") +
                                    " 마음 건강과 개인사에 관한 아주 민감한 정보예요. 휴대폰 안에 저장하고, 드라이브 보내기를 켠 경우에만 내 구글 드라이브 '$folder' 폴더로 올려요.",
                                fontSize = 13.sp
                            )
                            Text(
                                "결과지 PDF나 이미 써 둔 파일은 드라이브의 '$folder' 폴더에 직접 넣어도 돼요. (폴더는 드라이브 보내기를 켜고 처음 올릴 때 생겨요. 없으면 같은 이름으로 만들어도 돼요.)",
                                fontSize = 13.sp, color = Color.DarkGray
                            )
                            if (!store.driveEnabled) Text("지금은 드라이브 보내기가 꺼져 있어서 휴대폰 안에만 있어요.", fontSize = 13.sp, color = Warn)
                        }
                    }
                    if (docs.isEmpty()) Text("아직 없어요.", color = Color.Gray)
                    docs.forEach { d ->
                        Card(Modifier.fillMaxWidth().clickable { editing = d }) {
                            Column(Modifier.padding(12.dp)) {
                                Text(d.title.ifBlank { "(제목 없음)" }, fontWeight = FontWeight.SemiBold)
                                Text(
                                    listOfNotNull(
                                        d.date.ifBlank { null },
                                        if (d.files.isEmpty()) null else "첨부 ${d.files.size}개",
                                        if (store.driveEnabled) (if (d.uploaded >= d.updated) "드라이브에 올림" else "올리기 기다리는 중") else null,
                                    ).joinToString(" · "),
                                    fontSize = 12.sp, color = Color.Gray
                                )
                                if (d.text.isNotBlank()) Text(d.text.take(80), fontSize = 13.sp, maxLines = 2)
                            }
                        }
                    }
                }
                Button(
                    onClick = { editing = BgDoc(System.currentTimeMillis(), kind, "", "", "") },
                    modifier = Modifier.fillMaxWidth().padding(20.dp).height(52.dp)
                ) { Text(if (kind == BgDoc.TEST) "+ 검사 결과 넣기" else "+ 생애사 넣기") }
            }
        }
    }

    editing?.let { d ->
        DocEditor(
            start = d, isNew = docs.none { it.id == d.id },
            onDismiss = { editing = null },
            onSave = { store.saveDoc(it); DriveSync.runDocsNow(ctx); editing = null; ver++ },
            onDelete = {
                d.files.forEach { BgFiles.delete(ctx, it) }
                store.deleteDoc(d.id); DriveSync.runDocsNow(ctx); editing = null; ver++
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DocEditor(start: BgDoc, isNew: Boolean, onDismiss: () -> Unit, onSave: (BgDoc) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTest = start.kind == BgDoc.TEST
    var title by remember { mutableStateOf(start.title) }
    var date by remember { mutableStateOf(start.date) }
    var text by remember { mutableStateOf(start.text) }
    var files by remember { mutableStateOf(start.files) }
    var removed by remember { mutableStateOf(listOf<BgFile>()) }
    var confirmDelete by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            withContext(Dispatchers.IO) { BgFiles.copy(ctx, uri) }?.let { files = files + it }
        }
    }

    fun cancel() {
        // 새로 붙였다가 저장하지 않은 파일은 지운다
        files.filter { f -> start.files.none { it.stored == f.stored } }.forEach { BgFiles.delete(ctx, it) }
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = { cancel() },
        title = { Text(if (isTest) "심리검사 결과" else "생애사", fontSize = 18.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isTest) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TEST_NAMES.forEach { n ->
                            FilterChip(selected = title == n, onClick = { title = n }, label = { Text(n, fontSize = 12.sp) })
                        }
                    }
                }
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text(if (isTest) "검사 이름 (목록에 없으면 직접)" else "제목") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = date, onValueChange = { date = it.take(20) },
                    label = { Text(if (isTest) "검사 날짜 (예: 2025-03-02)" else "날짜나 시기 (선택)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text(if (isTest) "결과 (점수·유형을 글로)" else "내용") },
                    placeholder = { Text(if (isTest) "예: 자극추구 75, 위험회피 82 …" else "기억나는 대로 자유롭게 써도 돼요.") },
                    minLines = if (isTest) 5 else 10, modifier = Modifier.fillMaxWidth()
                )
                files.forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("📎 ${f.name}", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { files = files - f; removed = removed + f }) { Text("빼기", fontSize = 12.sp) }
                    }
                }
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                    Text(if (isTest) "결과지 사진·PDF 첨부" else "파일 첨부 (txt, docx, pdf, hwp 등)")
                }
                if (!isNew) TextButton(onClick = { confirmDelete = true }, contentPadding = PaddingValues(0.dp)) {
                    Text("지우기", color = Warn)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() || text.isNotBlank() || files.isNotEmpty(),
                onClick = {
                    removed.filter { f -> start.files.any { it.stored == f.stored } }.forEach { BgFiles.delete(ctx, it) }
                    onSave(start.copy(title = title.trim(), date = date.trim(), text = text, files = files, updated = System.currentTimeMillis()))
                }
            ) { Text("저장") }
        },
        dismissButton = { TextButton(onClick = { cancel() }) { Text("취소") } },
    )

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("지울까요?") },
        text = { Text("휴대폰에서 지우고, 드라이브에 올린 것도 지워요. 되돌릴 수 없어요.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("지우기", color = Warn) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } },
    )
}
