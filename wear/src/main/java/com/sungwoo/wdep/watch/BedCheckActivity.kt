package com.sungwoo.wdep.watch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.*
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** 워치 취침 점검: D(지금 하는 일)와 E(도움이 되나) 고르고 '지금 잘게요' 또는 '조금 더' */
class BedCheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                BedCheck(WatchStore(this)) { doing, eval, decision ->
                    WatchBed.answer(this, doing, eval, decision); finish()
                }
            }
        }
    }
}

val DOING = listOf("폰 보는 중", "영상 보는 중", "게임 중", "공부 중", "누워 있음")
val EVAL = listOf("도움 돼요", "조금 돼요", "도움 안 돼요")

@Composable
fun BedCheck(store: WatchStore, onAnswer: (String, String, String) -> Unit) {
    val hm = DateTimeFormatter.ofPattern("H:mm")
    val s = store.settings
    var doing by remember { mutableStateOf("") }
    var eval by remember { mutableStateOf("") }
    val ready = doing.isNotBlank() && eval.isNotBlank()
    val later = store.later()
    val list = rememberScalingLazyListState()
    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(list) }) {
        ScalingLazyColumn(Modifier.fillMaxWidth(), state = list) {
            item { Text("취침 ${s.bed.format(hm)} · 지금 ${LocalTime.now().format(hm)}", fontSize = 12.sp, color = Accent) }
            if (later > 0) item { Text("오늘 밤 '조금 더' ${later}번", fontSize = 11.sp, color = Color.LightGray) }
            item { Text("D. 지금 무엇을 하고 있나요?", textAlign = TextAlign.Center) }
            DOING.forEach { d ->
                item {
                    ToggleChip(
                        checked = doing == d, onCheckedChange = { doing = d },
                        label = { Text(d) }, toggleControl = { Icon(imageVector = ToggleChipDefaults.radioIcon(doing == d), contentDescription = null) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            item { Text("E. 일찍 자고 싶은 마음에 도움이 되나요?", textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp)) }
            EVAL.forEach { e ->
                item {
                    ToggleChip(
                        checked = eval == e, onCheckedChange = { eval = e },
                        label = { Text(e) }, toggleControl = { Icon(imageVector = ToggleChipDefaults.radioIcon(eval == e), contentDescription = null) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            item {
                Chip(
                    onClick = { onAnswer(doing, eval, WatchBed.SLEEP) }, enabled = ready,
                    label = { Text(WatchBed.SLEEP) }, colors = ChipDefaults.primaryChipColors(),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
            }
            item {
                Chip(
                    onClick = { onAnswer(doing, eval, WatchBed.LATER) }, enabled = ready,
                    label = { Text(WatchBed.LATER) },
                    secondaryLabel = { Text("${BedPlan.repeatMinutes(s, later + 1)}분 뒤 다시 울려요") },
                    colors = ChipDefaults.secondaryChipColors(), modifier = Modifier.fillMaxWidth()
                )
            }
            if (!ready) item { Text("둘 다 고르면 누를 수 있어요", fontSize = 11.sp, color = Color.Gray) }
        }
    }
}
