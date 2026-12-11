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

/** 정령이 같이 하는 행동 실험: 권하기, 하는 중, 다음 날 결과 듣기 */
@Composable
internal fun ExperimentPanel(store: Store, today: LocalDate, read: CbtRead?, recent: Thought?, fixes: List<VoiceFix>, onChanged: () -> Unit) {
    var ver by remember { mutableIntStateOf(0) }
    val exps = remember(ver) { store.experiments() }
    var answer by remember { mutableStateOf<Experiment?>(null) }   // '했어'를 누르고 결과를 고르는 중
    var heard by remember { mutableStateOf<Say?>(null) }           // 방금 들은 결과에 대한 말
    val pending = Cbt.pending(exps, today)
    val active = exps.firstOrNull { it.date == today && it.done == null }
    val plan = if (read == null) null else Cbt.proposal(read, recent)
    fun said(s: Say) = Voice.apply(listOf(s), fixes).first().text
    fun save(e: Experiment) { store.saveExperiment(e); heard = Cbt.resultLine(e); answer = null; ver++; onChanged() }

    if (pending == null && active == null && plan == null && heard == null) return
    NightPanel {
        Text("실험", style = Type.head)
        Spacer(Modifier.height(8.dp))
        when {
            heard != null -> Text(said(heard!!), style = Type.body)
            pending != null && answer == null -> {
                Text("${dayWord(pending.date, today)} '${pending.task}' 하기로 했잖아. 했냐?", style = Type.body)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("했어", primary = true) { answer = pending }
                    PillButton("못 했어") { save(pending.copy(done = false)) }
                }
            }
            answer != null -> {
                Text("'${answer!!.predict}'며. 실제로는 어땠냐?", style = Type.body)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("생각보다 괜찮았어", primary = true) { save(answer!!.copy(done = true, better = true)) }
                    PillButton("생각대로였어") { save(answer!!.copy(done = true, better = false)) }
                }
            }
            active != null -> {
                Text(active.task, style = Type.body, fontWeight = FontWeight.SemiBold)
                Text("내일 물어본다.", style = Type.small)
                TextButton(onClick = { store.deleteExperiment(active.id); ver++ }, contentPadding = PaddingValues(0.dp)) {
                    Text("그만두기", style = Type.small)
                }
            }
            plan != null -> {
                Text(said(plan.say), style = Type.body)
                Spacer(Modifier.height(12.dp))
                PillButton("해 볼게", primary = true) {
                    store.saveExperiment(Experiment(System.currentTimeMillis(), today, plan.group, plan.task, plan.predict))
                    ver++
                }
            }
        }
    }
}

/** 인생 각본 다시 쓰기: 알아차리기 → 믿음 → 옛 각본 → 새 결정 → 새 각본대로 살기 */
@Composable
internal fun ScriptPanel(store: Store, read: CbtRead?, fixes: List<VoiceFix>, onChanged: () -> Unit) {
    if (read == null || read.step < 1) return
    var ver by remember { mutableIntStateOf(0) }
    val script = remember(ver) { store.script }
    var writingOwn by remember { mutableStateOf(false) }
    var deciding by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    fun set(s: Script) { store.script = s; ver++; onChanged() }

    NightPanel {
        Text("내 각본", style = Type.head)
        Spacer(Modifier.height(10.dp))
        // 다섯 단계
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cbt.STEPS.indices.forEach { i ->
                Box(Modifier.size(10.dp).background(if (i <= read.step) Accent else PanelHi, CircleShape))
                if (i < Cbt.STEPS.lastIndex) Box(Modifier.width(18.dp).height(2.dp).background(if (i < read.step) Accent else PanelHi))
            }
            Spacer(Modifier.width(12.dp))
            Text(Cbt.STEPS[read.step], style = Type.small)
        }
        Spacer(Modifier.height(12.dp))
        val theme = read.theme
        when {
            script.decision.isNotBlank() && !deciding -> {
                Text("'${script.decision}'", fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
                Text("네가 직접 쓴 새 각본. 옛날 각본 나오면 내가 이거 들이민다.", style = Type.small)
                TextButton(onClick = { text = script.decision; deciding = true }, contentPadding = PaddingValues(0.dp)) {
                    Text("다시 쓰기", style = Type.small)
                }
            }
            deciding || (script.agreed != null || script.own.isNotBlank()) -> {
                val old = script.own.ifBlank { theme?.script ?: "" }
                if (old.isNotBlank()) Text("옛 각본: '$old'", style = Type.small)
                Spacer(Modifier.height(6.dp))
                Text("이제 새로 써라. 남이 정해 준 거 말고 네가 정한 걸로.", style = Type.body)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text.ifEmpty { if (!deciding) "내 인생은 " else text }, onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(), colors = nightFieldColors(), textStyle = Type.body,
                )
                Spacer(Modifier.height(10.dp))
                PillButton("이걸로 정할게", primary = true) {
                    val d = text.trim()
                    if (d.length > 6) {
                        set(script.copy(decision = d, decidedAt = LocalDateTime.now().withNano(0).toString()))
                        deciding = false; text = ""
                    }
                }
            }
            theme != null && writingOwn -> {
                Text("그럼 네가 생각하는 옛 각본은 뭔데? '내 인생은 이럴 거다'로 써 봐라.", style = Type.body)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(),
                    colors = nightFieldColors(), textStyle = Type.body)
                Spacer(Modifier.height(10.dp))
                PillButton("이게 내 옛 각본", primary = true) {
                    if (text.isNotBlank()) { set(script.copy(agreed = false, own = text.trim())); text = ""; writingOwn = false }
                }
            }
            theme != null && read.step >= 2 -> {
                Text(Voice.apply(listOf(Cbt.scriptLine(theme, read.lifeQuote)), fixes).first().text, style = Type.body)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("맞는 것 같아", primary = true) { set(script.copy(agreed = true)) }
                    PillButton("아닌 것 같아") { writingOwn = true }
                }
            }
            else -> Text("네 생각 버릇 ${read.thoughts.size}개 모았다. 더 모이면 그 밑에 뭐 깔려 있는지 말해 줄게.", style = Type.body)
        }
    }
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

private fun dayWord(d: LocalDate, today: LocalDate) = when (today.toEpochDay() - d.toEpochDay()) {
    1L -> "어제"; 2L -> "그저께"; else -> "${d.monthValue}월 ${d.dayOfMonth}일에"
}
