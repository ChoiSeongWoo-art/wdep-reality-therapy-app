package com.sungwoo.wdep

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * "이건 아니야": 정령이 한 말 중 하나를 골라, 이렇게 말해야 한다고 오빠가 직접 고쳐 쓴다.
 * 고친 말은 같은 상황에서 다음부터 그 말투로 나오고, 드라이브에도 말투 예시로 올라간다.
 */
@Composable
internal fun VoiceFixDialog(says: List<Say>, onSave: (Say, String) -> Unit, onDismiss: () -> Unit) {
    var picked by remember { mutableStateOf(if (says.size == 1) says.first() else null) }
    var mine by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (picked == null) "어떤 말이 아니야?" else "이렇게 말했으면 좋겠어") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val p = picked
                if (p == null) {
                    says.forEach { s ->
                        Text(s.text, fontSize = 15.sp, lineHeight = 22.sp, color = Ink,
                            modifier = Modifier.fillMaxWidth().background(Color(0xFFF2F4F6), RoundedCornerShape(14.dp))
                                .clickable { picked = s; mine = s.text }.padding(12.dp))
                    }
                } else {
                    Text(p.text, fontSize = 14.sp, lineHeight = 21.sp, color = Color(0xFF8B95A1))
                    OutlinedTextField(mine, { mine = it }, label = { Text("정령이 이렇게 말하게") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                    Text("앱 이름, 시간, 과목, 내가 적은 말은 그대로 두면 다음에 그때그때 바뀌어서 들어가요.",
                        fontSize = 12.sp, lineHeight = 18.sp, color = Color(0xFF8B95A1))
                }
            }
        },
        confirmButton = {
            val p = picked
            if (p != null) TextButton(enabled = mine.isNotBlank() && mine.trim() != p.text, onClick = { onSave(p, mine) }) { Text("저장") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

/** 정령 탭 아래: 내가 고쳐 준 말 목록 */
@Composable
internal fun VoiceFixesList(fixes: List<VoiceFix>, onDelete: (VoiceFix) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        fixes.asReversed().forEach { f ->
            Column(Modifier.fillMaxWidth().border(1.dp, Color(0xFFE5E8EB), RoundedCornerShape(14.dp)).padding(12.dp)) {
                Text(f.original, fontSize = 13.sp, lineHeight = 19.sp, color = Color(0xFFB0B8C1))
                Text(f.mine, fontSize = 15.sp, lineHeight = 22.sp, color = Ink, fontWeight = FontWeight.Medium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onDelete(f) }) { Text("지우기", fontSize = 12.sp, color = Color(0xFF8B95A1)) }
                }
            }
        }
    }
}
