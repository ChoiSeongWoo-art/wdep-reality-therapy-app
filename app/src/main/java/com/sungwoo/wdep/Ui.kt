package com.sungwoo.wdep

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

// ───────── 밤하늘 테마 (판타지 밤하늘 + 캐릭터 키우기 게임) ─────────
// 색은 이것만 쓴다: 밤 배경, 반투명 판, 글자 세 단계, 물빛 강조색 하나, 경고색
val SkyTop = Color(0xFF060C1F)
val SkyBottom = Color(0xFF12224A)
val Panel = Color(0x14FFFFFF)       // 반투명 판
val PanelHi = Color(0x24FFFFFF)     // 눌리는 것, 강조된 판
val Line = Color(0x29FFFFFF)        // 판 테두리, 나누는 선
val TextHi = Color(0xFFEEF2FF)
val TextMid = Color(0xFFA9B5D3)
val TextLo = Color(0xFF6E7CA0)
val Accent = Color(0xFF6CC6FF)      // 물빛 (강조색은 이것 하나)
val OnAccent = Color(0xFF061430)
val Warn = Color(0xFFFF8A80)

// 예전 이름 (다른 화면이 쓰고 있어서 밤 테마 값으로 맞춰 둔다)
val Ink = TextHi
val Paper = Color.Transparent
val Night = SkyTop
val NightText = TextHi
val Moon = Color(0xFFFFD98A)

/** 글자 크기는 네 가지만 쓴다 */
object Type {
    val title = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, color = TextHi)
    val head = TextStyle(fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, color = TextHi)
    val body = TextStyle(fontSize = 15.sp, lineHeight = 23.sp, color = TextHi)
    val small = TextStyle(fontSize = 13.sp, lineHeight = 19.sp, color = TextMid)
}

@Composable
fun AppTheme(sky: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent, onPrimary = OnAccent,
            secondary = Accent, onSecondary = OnAccent,
            secondaryContainer = Color(0xFF1C3566), onSecondaryContainer = TextHi,
            background = SkyTop, onBackground = TextHi,
            surface = Color(0xFF111D3D), onSurface = TextHi,
            surfaceVariant = Color(0xFF1A2A52), onSurfaceVariant = TextMid,
            surfaceContainer = Color(0xFF14234A), surfaceContainerHigh = Color(0xFF182A55),
            surfaceContainerHighest = Color(0xFF1D3160), surfaceContainerLow = Color(0xFF111D3D),
            outline = Line, outlineVariant = Line, error = Warn,
        ),
        typography = Typography(bodyLarge = Type.body, bodyMedium = Type.body, labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)),
    ) {
        if (sky) Box(Modifier.fillMaxSize()) { NightSky(); content() } else content()
    }
}

/** 밤하늘 배경: 위는 짙고 아래로 갈수록 푸른 하늘, 작은 별, 아래쪽의 은은한 물빛 */
@Composable
fun BoxScope.NightSky() {
    Canvas(Modifier.matchParentSize()) {
        drawRect(Brush.verticalGradient(listOf(SkyTop, SkyBottom)))
        drawCircle(
            Brush.radialGradient(listOf(Accent.copy(alpha = 0.16f), Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * 0.42f), radius = size.width * 0.75f),
            radius = size.width * 0.75f, center = Offset(size.width * 0.5f, size.height * 0.42f),
        )
        val r = Random(7)
        repeat(70) {
            val x = r.nextFloat() * size.width
            val y = r.nextFloat() * size.height * 0.8f
            val a = 0.15f + r.nextFloat() * 0.5f
            drawCircle(Color.White.copy(alpha = a), radius = 0.8f + r.nextFloat() * 1.8f, center = Offset(x, y))
        }
    }
}

/** 반투명 판 하나. 판 안에 판을 또 넣지 않는다 */
@Composable
fun NightPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().background(Panel, RoundedCornerShape(24.dp)).border(1.dp, Line, RoundedCornerShape(24.dp)).padding(20.dp),
        content = content,
    )
}

@Composable
fun nightFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextHi, unfocusedTextColor = TextHi,
    focusedBorderColor = Accent, unfocusedBorderColor = Line,
    focusedPlaceholderColor = TextLo, unfocusedPlaceholderColor = TextLo,
    focusedLabelColor = Accent, unfocusedLabelColor = TextMid,
    cursorColor = Accent,
)
