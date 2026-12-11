package com.sungwoo.wdep

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime

/** SAMI2C3 기준 보기 링크와 작은 버튼 */
@Composable
internal fun GoalInfoLink() {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }, contentPadding = PaddingValues(0.dp)) { Text("ⓘ", style = Type.small) }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("좋은 목표 조건") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GoalCheck.CRITERIA.forEach { (en, ko) -> Text("$en · $ko", style = Type.small) }
                Spacer(Modifier.height(4.dp))
                Text("현실치료 Wubbolding의 SAMI2C3. 하나라도 빠지면 정령이 짚는다.", style = Type.small)
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("닫기") } },
    )
}

@Composable
internal fun PillButton(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick, shape = RoundedCornerShape(50),
        colors = if (primary) ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)
            else ButtonDefaults.buttonColors(containerColor = PanelHi, contentColor = TextHi),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp), elevation = null,
    ) { Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
}
