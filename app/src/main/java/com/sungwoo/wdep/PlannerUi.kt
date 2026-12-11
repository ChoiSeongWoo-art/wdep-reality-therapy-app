package com.sungwoo.wdep

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/** 공부 탭: 오늘의 스터디 플래너. 계획한 시간에 다른 앱을 오래 쓰면 정령이 나타난다 */
@Composable
internal fun PlannerTab(tick: Int, now: () -> LocalDateTime = { LocalDateTime.now() }) {
    val ctx = LocalContext.current
    val store = remember(tick) { Store(ctx) }
    var changed by remember { mutableIntStateOf(0) }
    val t = remember(tick, changed) { now() }
    val today = t.toLocalDate()
    val blocks = remember(tick, changed) { store.planBlocks(today) }
    val yesterday = remember(tick, changed) { store.planBlocks(today.minusDays(1)) }
    val all = remember(tick, changed) { store.studyAll(t) }
    val results = blocks.map { PlannerCalc.result(it, all, t) }
    val open = remember(tick, changed) { store.studyOpen("manual") }
    var editing by remember { mutableStateOf<PlanBlock?>(null) }

    Column(
        Modifier.fillMaxSize().background(Paper).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("오늘 공부 계획", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
        val done = results.count { it.state == PlanResult.State.DONE }
        val finished = results.count { it.state != PlanResult.State.UPCOMING && it.state != PlanResult.State.NOW }
        Text(
            when {
                blocks.isEmpty() -> "아직 계획이 없어요. 과목과 시간을 적어 두면, 그 시간에 다른 앱을 오래 쓸 때 정령이 나타나요."
                finished == 0 -> "계획 ${blocks.size}개. 계획한 시간에 다른 앱을 10분 넘게 쓰면 정령이 나타나요."
                else -> "지난 계획 ${finished}개 중에 ${done}개 지켰어요. 지킨 계획은 정령을 자라게 해요."
            },
            fontSize = 14.sp, color = Color(0xFF6B7684), lineHeight = 21.sp,
        )

        // 공부 시작과 끝
        PlanCardBox {
            if (open == null) {
                val cur = PlannerCalc.current(blocks, t)
                Text(if (cur != null) "지금은 ${cur.subject.ifBlank { "공부" }} 시간이에요" else "공부를 시작할 때 눌러 주세요",
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { store.setStudyOpen("manual", LocalDateTime.now()); changed++ },
                    modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent),
                ) { Text("공부 시작", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
            } else {
                val mins = Duration.between(open, t).toMinutes().coerceAtLeast(0)
                Text("${UsageCalc.clock(open)}부터 공부 중, ${HabitCalc.minText(mins.toInt())}째",
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val end = LocalDateTime.now()
                        if (end.isAfter(open)) store.addStudySession(open, end)
                        store.setStudyOpen("manual", null); changed++
                    },
                    modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Ink),
                ) { Text("공부 끝", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
            }
        }

        // 계획 목록
        PlanCardBox {
            if (blocks.isEmpty()) {
                Text("적어 둔 계획이 없어요", fontSize = 15.sp, color = Color(0xFF8B95A1))
            }
            results.forEachIndexed { i, r ->
                if (i > 0) Spacer(Modifier.height(4.dp))
                PlanRow(r, onEdit = { editing = r.block })
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val last = blocks.lastOrNull()
                    val s = last?.end ?: LocalTime.of(t.hour, 0).plusHours(1)
                    editing = PlanBlock(0L, today, s, s.plusMinutes(50), "")
                }, shape = RoundedCornerShape(14.dp)) { Text("+ 계획 넣기") }
                if (blocks.isEmpty() && yesterday.isNotEmpty()) {
                    OutlinedButton(onClick = {
                        yesterday.forEachIndexed { i, b ->
                            store.savePlanBlock(b.copy(id = System.currentTimeMillis() + i, date = today))
                        }
                        changed++
                    }, shape = RoundedCornerShape(14.dp)) { Text("어제 계획 가져오기") }
                }
            }
        }

        Text(
            "계획한 시간에 공부 앱이 아닌 앱을 10분 넘게 쓰면, 앱을 켜 두지 않아도 정령이 그 앱 위로 나타나요. " +
                "'알았어, 지금 공부할게'를 누르면 공부 시작도 같이 눌러져요. 설정의 '폰을 오래 쓸 때 정령이 나타나기'가 켜져 있어야 해요.",
            fontSize = 13.sp, color = Color(0xFF8B95A1), lineHeight = 20.sp,
        )
        Spacer(Modifier.height(12.dp))
    }

    editing?.let { b ->
        PlanEditDialog(b,
            onSave = { nb -> store.savePlanBlock(if (nb.id == 0L) nb.copy(id = System.currentTimeMillis()) else nb); editing = null; changed++ },
            onDelete = if (b.id != 0L) ({ store.deletePlanBlock(b.id); editing = null; changed++ }) else null,
            onDismiss = { editing = null })
    }
}

@Composable
private fun PlanCardBox(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(22.dp)).padding(18.dp), content = content)
}

@Composable
private fun PlanRow(r: PlanResult, onEdit: () -> Unit) {
    val b = r.block
    val (label, color) = when (r.state) {
        PlanResult.State.UPCOMING -> "예정" to Color(0xFF8B95A1)
        PlanResult.State.NOW -> "지금" to Accent
        PlanResult.State.DONE -> "지켰어요" to Color(0xFF1AA46B)
        PlanResult.State.PARTLY -> "조금 했어요" to Color(0xFFE38B1C)
        PlanResult.State.MISSED -> "못 했어요" to Color(0xFFE5484D)
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(92.dp)) {
            Text(UsageCalc.clock(b.from), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Text("~ " + UsageCalc.clock(b.to), fontSize = 13.sp, color = Color(0xFF8B95A1))
        }
        Column(Modifier.weight(1f)) {
            Text(b.subject.ifBlank { "공부" }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            val sub = if (r.state == PlanResult.State.UPCOMING) "${HabitCalc.minText(b.minutes)} 계획"
            else "${HabitCalc.minText(b.minutes)} 중 ${HabitCalc.minText(r.studied)} 공부"
            Text(sub, fontSize = 13.sp, color = Color(0xFF6B7684))
        }
        Box(Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color)
        }
    }
}

@Composable
private fun PlanEditDialog(b: PlanBlock, onSave: (PlanBlock) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var subject by remember { mutableStateOf(b.subject) }
    var start by remember { mutableStateOf(b.start) }
    var end by remember { mutableStateOf(b.end) }
    fun pick(init: LocalTime, title: String, set: (LocalTime) -> Unit) {
        TimePickerDialog(ctx, { _, h, m -> set(LocalTime.of(h, m)) }, init.hour, init.minute, false)
            .apply { setTitle(title) }.show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (b.id == 0L) "공부 계획 넣기" else "공부 계획 고치기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(subject, { subject = it }, label = { Text("과목이나 할 일") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pick(start, "시작 시각") { start = it } }, modifier = Modifier.weight(1f)) { Text("시작 " + UsageCalc.clock(b.date.atTime(start))) }
                    OutlinedButton(onClick = { pick(end, "끝 시각") { end = it } }, modifier = Modifier.weight(1f)) { Text("끝 " + UsageCalc.clock(b.date.atTime(end))) }
                }
                if (end == start) Text("시작과 끝이 같아요", fontSize = 13.sp, color = Color(0xFFE5484D))
                else if (!end.isAfter(start)) Text("밤을 넘겨 다음 날 ${UsageCalc.clock(b.date.atTime(end))}까지예요", fontSize = 13.sp, color = Color(0xFF6B7684))
            }
        },
        confirmButton = {
            TextButton(enabled = end != start, onClick = { onSave(b.copy(subject = subject.trim(), start = start, end = end)) }) { Text("저장") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("지우기", color = Color(0xFFE5484D)) }
                TextButton(onClick = onDismiss) { Text("취소") }
            }
        },
    )
}
