package com.sungwoo.wdep

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * VRoid 파일이 오기 전까지 쓰는 2D 정령. 물과 수정 빛깔의 여자아이가 단계마다 자란다.
 * 아기(0)·어린(1)은 머리가 크고 짧은 원피스, 소녀(2)부터 키가 크고 머리가 길어지며, 어른(3·4)은 긴 드레스와 숄, 작은 관을 쓴다.
 */
private object Fig {
    val SkinLight = Color(0xFFFFEEE6)
    val Skin = Color(0xFFFBDDD0)
    val SkinShade = Color(0xFFEFC1B1)
    val HairTop = Color(0xFF9EE3FF)
    val HairMid = Color(0xFF5AB4F2)
    val HairDeep = Color(0xFF2F64C8)
    val HairLine = Color(0xFF244E9E)
    val DressTop = Color(0xFFF7FCFF)
    val DressBottom = Color(0xFFA9DBFF)
    val Trim = Color(0xFF3F86DA)
    val Sash = Color(0xFF2F6FD0)
    val Eye = Color(0xFF233A86)
    val EyeLow = Color(0xFF4FA6F0)
    val Lash = Color(0xFF1A2550)
    val Blush = Color(0xFFFF9DB0)
    val Crystal = Color(0xFFBDEFFF)
    val CrystalDeep = Color(0xFF58B9F5)
    val Shoe = Color(0xFF2C4F96)
}

private class Shape(
    val height: Float,   // 무대 높이에 대한 키 비율
    val head: Float,     // 머리 반지름 (키 100 기준)
    val hair: Float,     // 뒷머리가 내려오는 곳 (키 100 기준 y)
    val hem: Float,      // 치맛단 y
    val hemWide: Float,  // 치맛단 너비 (머리 반지름 배)
    val shawl: Boolean,
    val tiara: Boolean,
)

private val SHAPES = listOf(
    Shape(0.56f, 19f, 58f, 84f, 2.0f, false, false),
    Shape(0.66f, 17f, 66f, 82f, 2.1f, false, false),
    Shape(0.78f, 14.5f, 74f, 84f, 2.3f, false, false),
    Shape(0.88f, 12.5f, 80f, 92f, 2.7f, true, true),
    Shape(0.95f, 11.5f, 84f, 95f, 3.0f, true, true),
)

@Composable
fun SpiritFigure(stage: Int, cheer: Int, modifier: Modifier, animate: Boolean = true) {
    val s = SHAPES[stage.coerceIn(0, SHAPES.lastIndex)]
    val anim = rememberInfiniteTransition(label = "figure")
    val float by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(3200), RepeatMode.Reverse), label = "float")
    val blink by anim.animateFloat(0f, 1f, infiniteRepeatable(keyframes {
        durationMillis = 4200; 0f at 0; 0f at 3900; 1f at 4000; 0f at 4150
    }), label = "blink")
    val turn by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(12000, easing = LinearEasing)), label = "turn")
    val hop = remember { Animatable(0f) }
    LaunchedEffect(cheer) {
        if (cheer > 0) { hop.animateTo(1f, tween(160)); hop.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 260f)) }
    }
    Canvas(modifier) {
        val f = if (animate) float else 0.5f
        drawFigure(s, stage, f, if (animate) blink else 0f, if (animate) turn else 0f, hop.value)
    }
}

private fun DrawScope.drawFigure(s: Shape, stage: Int, float: Float, blink: Float, turn: Float, hop: Float) {
    val H = size.height * s.height
    val u = H / 100f
    val cx = size.width / 2
    val floorY = size.height * 0.94f
    val lift = (2f + 3f * float) * u * 0.6f + hop * 9f * u
    val top = floorY - H - lift

    // 발밑 그림자와 물 고리
    val shW = s.head * u * (1.9f - 0.5f * float) * if (stage >= 3) 1.2f else 1f
    drawOval(Brush.radialGradient(listOf(Color(0x5520406F), Color.Transparent), Offset(cx, floorY), shW),
        Offset(cx - shW, floorY - shW * 0.22f), Size(shW * 2, shW * 0.44f))
    drawOval(Fig.CrystalDeep.copy(alpha = 0.35f), Offset(cx - shW * 1.15f, floorY - shW * 0.26f), Size(shW * 2.3f, shW * 0.52f), style = Stroke(1.5f))

    translate(cx, top) {
        val r = s.head * u
        val headCy = r + 5 * u
        val shoulderY = headCy + r * 1.05f
        val hemY = s.hem * u
        val waistY = shoulderY + (hemY - shoulderY) * (if (stage >= 2) 0.36f else 0.3f)
        val shoulderW = r * (if (stage >= 3) 1.05f else 0.95f)
        val waistW = r * (if (stage >= 3) 0.55f else 0.72f)
        val hemW = r * s.hemWide / 2f * 1.0f

        // 1. 뒷머리
        backHair(r, headCy, s.hair * u, stage, float)

        // 2. 다리와 신발
        val legTop = hemY - 4 * u
        val legBottom = 100 * u - 3 * u
        if (legBottom > legTop + 2 * u) {
            val lw = r * 0.2f
            for (side in listOf(-1f, 1f)) {
                val lx = side * r * 0.3f
                drawRoundRect(Fig.Skin, Offset(lx - lw / 2, legTop), Size(lw, legBottom - legTop), CornerRadius(lw / 2))
                drawRoundRect(Fig.Shoe, Offset(lx - lw * 0.75f, legBottom - lw * 0.7f), Size(lw * 1.5f, lw * 0.95f), CornerRadius(lw * 0.5f))
            }
        }

        // 3. 숄 (어른)
        if (s.shawl) {
            val p = Path().apply {
                moveTo(-shoulderW * 1.1f, shoulderY + r * 0.1f)
                cubicTo(-shoulderW * 1.6f, waistY, -hemW * 0.9f, hemY - 10 * u, -hemW * 0.7f, hemY - 4 * u)
                lineTo(hemW * 0.7f, hemY - 4 * u)
                cubicTo(hemW * 0.9f, hemY - 10 * u, shoulderW * 1.6f, waistY, shoulderW * 1.1f, shoulderY + r * 0.1f)
                close()
            }
            drawPath(p, Brush.verticalGradient(listOf(Fig.Crystal.copy(alpha = 0.55f), Fig.HairMid.copy(alpha = 0.25f)), shoulderY, hemY))
        }

        // 4. 원피스
        val dress = Path().apply {
            moveTo(-shoulderW * 0.75f, shoulderY)
            quadraticTo(-shoulderW * 0.9f, (shoulderY + waistY) / 2, -waistW, waistY)
            cubicTo(-waistW * 1.2f, waistY + (hemY - waistY) * 0.4f, -hemW * 0.95f, hemY - (hemY - waistY) * 0.2f, -hemW, hemY)
            // 물결 치맛단
            val waves = if (stage >= 3) 5 else 4
            for (i in 0 until waves) {
                val x0 = -hemW + 2 * hemW * i / waves
                val x1 = -hemW + 2 * hemW * (i + 1) / waves
                quadraticTo((x0 + x1) / 2, hemY + 3.2f * u, x1, hemY)
            }
            cubicTo(hemW * 0.95f, hemY - (hemY - waistY) * 0.2f, waistW * 1.2f, waistY + (hemY - waistY) * 0.4f, waistW, waistY)
            quadraticTo(shoulderW * 0.9f, (shoulderY + waistY) / 2, shoulderW * 0.75f, shoulderY)
            quadraticTo(0f, shoulderY - r * 0.12f, -shoulderW * 0.75f, shoulderY)
            close()
        }
        drawPath(dress, Brush.verticalGradient(listOf(Fig.DressTop, Fig.DressBottom), shoulderY, hemY))
        // 치마 주름
        for (i in -2..2) {
            if (i == 0) continue
            val x = hemW * 0.38f * i
            drawLine(Fig.Trim.copy(alpha = 0.18f), Offset(x * 0.35f, waistY + 3 * u), Offset(x, hemY - 1 * u), 1.4f * u * 0.4f, StrokeCap.Round)
        }
        // 치맛단 선
        val trim = Path().apply {
            moveTo(-hemW * 0.98f, hemY - 1.6f * u)
            val waves = if (stage >= 3) 5 else 4
            for (i in 0 until waves) {
                val x0 = -hemW + 2 * hemW * i / waves
                val x1 = -hemW + 2 * hemW * (i + 1) / waves
                quadraticTo((x0 + x1) / 2, hemY + 1.6f * u, x1 * 0.98f, hemY - 1.6f * u)
            }
        }
        drawPath(trim, Fig.Trim.copy(alpha = 0.7f), style = Stroke(1.2f * u * 0.5f))
        // 허리 리본
        drawRoundRect(Fig.Sash, Offset(-waistW * 1.02f, waistY - 1.6f * u), Size(waistW * 2.04f, 3.2f * u), CornerRadius(1.6f * u))
        bow(Offset(0f, waistY), r * 0.32f)

        // 5. 팔: 손을 앞에 모은 자세
        val handY = waistY + (hemY - waistY) * 0.18f
        for (side in listOf(-1f, 1f)) {
            val sx = side * shoulderW * 0.8f
            val elbow = Offset(side * (shoulderW * 1.0f), (shoulderY + handY) / 2 + 1 * u)
            val hand = Offset(side * r * 0.14f, handY)
            val arm = Path().apply { moveTo(sx, shoulderY + r * 0.1f); quadraticTo(elbow.x, elbow.y, hand.x, hand.y) }
            drawPath(arm, Fig.Skin, style = Stroke(r * 0.2f, cap = StrokeCap.Round))
            // 볼록한 소매
            drawOval(Brush.verticalGradient(listOf(Fig.DressTop, Fig.DressBottom.copy(alpha = 0.9f)), shoulderY - r * 0.1f, shoulderY + r * 0.5f),
                Offset(sx - r * 0.26f + side * r * 0.06f, shoulderY - r * 0.08f), Size(r * 0.52f, r * 0.5f))
        }
        drawCircle(Fig.Skin, r * 0.15f, Offset(-r * 0.07f, handY))
        drawCircle(Fig.SkinLight, r * 0.14f, Offset(r * 0.07f, handY - r * 0.02f))

        // 6. 목과 옷깃
        drawRoundRect(Fig.SkinShade, Offset(-r * 0.17f, headCy + r * 0.7f), Size(r * 0.34f, shoulderY - headCy - r * 0.6f), CornerRadius(r * 0.15f))
        val collar = Path().apply {
            moveTo(-r * 0.48f, shoulderY - r * 0.05f)
            quadraticTo(-r * 0.25f, shoulderY + r * 0.32f, 0f, shoulderY + r * 0.06f)
            quadraticTo(r * 0.25f, shoulderY + r * 0.32f, r * 0.48f, shoulderY - r * 0.05f)
            quadraticTo(0f, shoulderY + r * 0.12f, -r * 0.48f, shoulderY - r * 0.05f)
        }
        drawPath(collar, Color.White)
        drawPath(collar, Fig.Trim.copy(alpha = 0.5f), style = Stroke(1.2f))
        drawCircle(Fig.CrystalDeep, r * 0.07f, Offset(0f, shoulderY + r * 0.13f))
        drawCircle(Color.White.copy(alpha = 0.8f), r * 0.025f, Offset(-r * 0.02f, shoulderY + r * 0.11f))

        // 7. 얼굴
        drawOval(Brush.radialGradient(listOf(Fig.SkinLight, Fig.Skin), Offset(-r * 0.2f, headCy - r * 0.2f), r * 1.4f),
            Offset(-r * 0.92f, headCy - r * 0.95f), Size(r * 1.84f, r * 1.9f))
        // 볼
        drawOval(Fig.Blush.copy(alpha = 0.32f), Offset(-r * 0.68f, headCy + r * 0.3f), Size(r * 0.34f, r * 0.17f))
        drawOval(Fig.Blush.copy(alpha = 0.32f), Offset(r * 0.34f, headCy + r * 0.3f), Size(r * 0.34f, r * 0.17f))
        eyes(r, headCy, blink, stage)
        // 입
        val mouth = Path().apply {
            moveTo(-r * 0.09f, headCy + r * 0.5f)
            quadraticTo(0f, headCy + r * 0.6f + hop * r * 0.08f, r * 0.09f, headCy + r * 0.5f)
        }
        drawPath(mouth, Color(0xFFC0606A), style = Stroke(r * 0.04f, cap = StrokeCap.Round))

        // 8. 앞머리와 옆머리
        frontHair(r, headCy, stage)

        // 9. 머리 장식
        crystal(Offset(r * 0.62f, headCy - r * 0.78f), r * 0.2f, -0.35f)
        if (s.tiara) tiara(r, headCy)

        // 10. 둘레를 도는 물방울과 수정
        val n = 2 + stage
        for (i in 0 until n) {
            val a = 2 * PI * (turn + i.toFloat() / n)
            val rx = r * (2.2f + 0.2f * stage); val ry = r * 0.5f
            val y0 = waistY - r * 0.2f + (if (i % 2 == 0) -r * 0.6f else r * 0.4f)
            val p = Offset(rx * cos(a).toFloat(), y0 + ry * sin(a).toFloat())
            val front = sin(a) > 0
            val sz = r * (if (front) 0.13f else 0.09f)
            if (stage >= 2 && i % 2 == 1) crystal(p, sz * 1.4f, (a * 0.3).toFloat())
            else {
                drawCircle(Color.White.copy(alpha = if (front) 0.9f else 0.5f), sz * 0.55f, p)
                drawCircle(Fig.CrystalDeep.copy(alpha = if (front) 0.7f else 0.35f), sz * 0.55f, p, style = Stroke(1.5f))
            }
        }
    }
}

private fun DrawScope.hairBrush(top: Float, bottom: Float) =
    Brush.verticalGradient(listOf(Fig.HairTop, Fig.HairMid, Fig.HairDeep), top, bottom)

private fun DrawScope.backHair(r: Float, cy: Float, endY: Float, stage: Int, float: Float) {
    val sway = (float - 0.5f) * r * 0.12f
    val w = r * (1.15f + 0.04f * stage)
    val p = Path().apply {
        moveTo(0f, cy - r * 1.08f)
        cubicTo(w * 1.05f, cy - r * 1.1f, w * 1.15f, cy, w * 1.05f + sway, cy + r * 0.8f)
        cubicTo(w * 1.1f + sway, (cy + endY) / 2, w * 1.0f + sway, endY - r * 0.3f, w * 0.8f + sway, endY)
        // 끝을 물결로
        val tips = 4
        for (i in 0 until tips) {
            val x0 = w * 0.8f - (w * 1.6f) * i / tips + sway
            val x1 = w * 0.8f - (w * 1.6f) * (i + 1) / tips + sway
            quadraticTo((x0 + x1) / 2, endY - r * 0.35f, x1, endY - (if (i % 2 == 0) r * 0.05f else -r * 0.08f))
        }
        cubicTo(-w * 1.0f + sway, endY - r * 0.3f, -w * 1.1f + sway, (cy + endY) / 2, -w * 1.05f + sway, cy + r * 0.8f)
        cubicTo(-w * 1.15f, cy, -w * 1.05f, cy - r * 1.1f, 0f, cy - r * 1.08f)
        close()
    }
    drawPath(p, hairBrush(cy - r, endY))
    // 머릿결
    for (i in -2..2) {
        val x = i * w * 0.32f
        drawLine(Fig.HairLine.copy(alpha = 0.18f), Offset(x * 0.8f, cy + r * 0.6f), Offset(x + sway, endY - r * 0.4f), 1.4f, StrokeCap.Round)
    }
}

private fun DrawScope.frontHair(r: Float, cy: Float, stage: Int) {
    // 정수리와 앞머리
    val p = Path().apply {
        moveTo(-r * 1.0f, cy + r * 0.15f)
        cubicTo(-r * 1.12f, cy - r * 1.05f, -r * 0.4f, cy - r * 1.22f, 0f, cy - r * 1.18f)
        cubicTo(r * 0.45f, cy - r * 1.22f, r * 1.12f, cy - r * 1.05f, r * 1.0f, cy + r * 0.15f)
        // 앞머리 끝: 오른쪽에서 왼쪽으로 뾰족뾰족
        lineTo(r * 0.86f, cy - r * 0.25f)
        quadraticTo(r * 0.7f, cy - r * 0.12f, r * 0.58f, cy - r * 0.1f)
        quadraticTo(r * 0.5f, cy - r * 0.3f, r * 0.38f, cy - r * 0.42f)
        quadraticTo(r * 0.28f, cy - r * 0.2f, r * 0.12f, cy - r * 0.12f)
        quadraticTo(r * 0.02f, cy - r * 0.34f, -r * 0.1f, cy - r * 0.45f)
        quadraticTo(-r * 0.2f, cy - r * 0.2f, -r * 0.36f, cy - r * 0.14f)
        quadraticTo(-r * 0.46f, cy - r * 0.32f, -r * 0.56f, cy - r * 0.42f)
        quadraticTo(-r * 0.66f, cy - r * 0.2f, -r * 0.84f, cy - r * 0.2f)
        close()
    }
    drawPath(p, hairBrush(cy - r * 1.2f, cy + r * 0.2f))
    // 얼굴 옆으로 내려오는 머리
    val len = r * (0.9f + 0.25f * stage)
    for (side in listOf(-1f, 1f)) {
        val lock = Path().apply {
            moveTo(side * r * 0.98f, cy - r * 0.4f)
            cubicTo(side * r * 1.08f, cy + r * 0.2f, side * r * 1.02f, cy + len * 0.8f, side * r * 0.8f, cy + len)
            quadraticTo(side * r * 0.78f, cy + len * 0.6f, side * r * 0.72f, cy + r * 0.1f)
            quadraticTo(side * r * 0.76f, cy - r * 0.2f, side * r * 0.98f, cy - r * 0.4f)
            close()
        }
        drawPath(lock, hairBrush(cy - r * 0.4f, cy + len))
    }
    // 머리 윤기
    val shine = Path().apply {
        moveTo(-r * 0.62f, cy - r * 0.78f)
        quadraticTo(-r * 0.2f, cy - r * 0.98f, r * 0.2f, cy - r * 0.86f)
    }
    drawPath(shine, Color.White.copy(alpha = 0.55f), style = Stroke(r * 0.07f, cap = StrokeCap.Round))
}

private fun DrawScope.eyes(r: Float, cy: Float, blink: Float, stage: Int) {
    val ey = cy + r * 0.12f
    val ew = r * (0.25f - 0.012f * stage)
    val eh = r * (0.33f - 0.015f * stage)
    for (side in listOf(-1f, 1f)) {
        val ex = side * r * 0.38f
        if (blink > 0.5f) {
            val lid = Path().apply { moveTo(ex - ew * 0.6f, ey); quadraticTo(ex, ey + eh * 0.3f, ex + ew * 0.6f, ey) }
            drawPath(lid, Fig.Lash, style = Stroke(r * 0.055f, cap = StrokeCap.Round))
            continue
        }
        drawOval(Color.White, Offset(ex - ew * 0.55f, ey - eh * 0.5f), Size(ew * 1.1f, eh))
        drawOval(Brush.verticalGradient(listOf(Fig.Eye, Fig.EyeLow), ey - eh * 0.45f, ey + eh * 0.5f),
            Offset(ex - ew * 0.45f, ey - eh * 0.45f), Size(ew * 0.9f, eh * 0.92f))
        drawOval(Color(0xFF14204A), Offset(ex - ew * 0.2f, ey - eh * 0.15f), Size(ew * 0.4f, eh * 0.45f))
        drawCircle(Color.White, ew * 0.2f, Offset(ex - side * ew * 0.12f - ew * 0.05f, ey - eh * 0.18f))
        drawCircle(Color.White.copy(alpha = 0.8f), ew * 0.08f, Offset(ex + ew * 0.15f, ey + eh * 0.2f))
        // 윗눈꺼풀과 속눈썹
        val lash = Path().apply {
            moveTo(ex - ew * 0.65f, ey - eh * 0.28f)
            quadraticTo(ex, ey - eh * 0.68f, ex + ew * 0.62f, ey - eh * 0.32f)
        }
        drawPath(lash, Fig.Lash, style = Stroke(r * 0.065f, cap = StrokeCap.Round))
        drawLine(Fig.Lash, Offset(ex + side * ew * 0.6f, ey - eh * 0.32f), Offset(ex + side * ew * 0.82f, ey - eh * 0.45f), r * 0.04f, StrokeCap.Round)
        // 눈썹
        drawLine(Fig.HairLine.copy(alpha = 0.55f), Offset(ex - ew * 0.45f, ey - eh * 0.95f), Offset(ex + ew * 0.45f, ey - eh * 1.0f), r * 0.03f, StrokeCap.Round)
    }
}

private fun DrawScope.bow(c: Offset, w: Float) {
    for (side in listOf(-1f, 1f)) {
        val p = Path().apply {
            moveTo(c.x, c.y)
            quadraticTo(c.x + side * w, c.y - w * 0.7f, c.x + side * w * 1.1f, c.y)
            quadraticTo(c.x + side * w, c.y + w * 0.7f, c.x, c.y)
        }
        drawPath(p, Fig.Sash)
        drawLine(Fig.Sash, c, Offset(c.x + side * w * 0.5f, c.y + w * 1.1f), w * 0.22f, StrokeCap.Round)
    }
    drawCircle(Fig.Crystal, w * 0.22f, c)
}

private fun DrawScope.crystal(c: Offset, s: Float, tilt: Float) {
    val p = Path().apply {
        moveTo(c.x + s * 0.25f * sin(tilt), c.y - s)
        lineTo(c.x + s * 0.6f, c.y)
        lineTo(c.x, c.y + s * 1.1f)
        lineTo(c.x - s * 0.6f, c.y)
        close()
    }
    drawPath(p, Brush.linearGradient(listOf(Color.White, Fig.Crystal, Fig.CrystalDeep), Offset(c.x - s, c.y - s), Offset(c.x + s, c.y + s)))
    drawLine(Color.White.copy(alpha = 0.8f), Offset(c.x - s * 0.2f, c.y - s * 0.4f), Offset(c.x - s * 0.05f, c.y + s * 0.2f), 1.5f)
    drawCircle(Color.White.copy(alpha = 0.25f), s * 1.3f, c)
}

private fun DrawScope.tiara(r: Float, cy: Float) {
    val y = cy - r * 1.02f
    val arc = Path().apply {
        moveTo(-r * 0.6f, y + r * 0.16f)
        quadraticTo(0f, y - r * 0.12f, r * 0.6f, y + r * 0.16f)
    }
    drawPath(arc, Color(0xFFE6F6FF), style = Stroke(r * 0.07f, cap = StrokeCap.Round))
    crystal(Offset(0f, y - r * 0.08f), r * 0.16f, 0f)
    crystal(Offset(-r * 0.34f, y + r * 0.02f), r * 0.09f, 0f)
    crystal(Offset(r * 0.34f, y + r * 0.02f), r * 0.09f, 0f)
}

/** 무대 뒤의 빛 */
fun DrawScope.stageGlow(stage: Int, pulse: Float) {
    val c = Offset(size.width / 2, size.height * 0.55f)
    val rr = size.minDimension * (0.5f + 0.03f * stage)
    drawCircle(Brush.radialGradient(listOf(Fig.HairMid.copy(alpha = 0.32f + 0.06f * stage + 0.08f * pulse), Color.Transparent), c, rr), rr, c)
}
