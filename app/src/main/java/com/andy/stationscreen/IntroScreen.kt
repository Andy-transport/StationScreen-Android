package com.andy.stationscreen

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

private val IntroGold = Color(0xFFD8B36A)
private val IntroGoldBright = Color(0xFFF0D3A0)
private val IntroWarmWhite = Color(0xFFF5ECDD)
private val IntroRed = Color(0xFFE2542F)
private val IntroRedDeep = Color(0xFFC93C25)

/// 冷启动片头：RAIL // 550W · 中国铁路 · 站务推演。
/// 多层旋转雷达刻度环 + 暖金核心铁轨徽标 + 金属渐变「550W」+ 红→暖金进度条，
/// 约 3.6 秒自动完成并淡出；点击「跳过片头 ↗」立即淡出。
@Composable
fun IntroScreen(onFinished: () -> Unit, reduceMotion: Boolean = false, modifier: Modifier = Modifier) {
    val durationMs = if (reduceMotion) 1400 else 3600
    val progress = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val skipSignal = remember { CompletableDeferred<Boolean>() }

    LaunchedEffect(Unit) {
        val job = launch {
            progress.animateTo(1f, tween(durationMillis = durationMs, easing = LinearEasing))
            skipSignal.complete(false)
        }
        val skipped = skipSignal.await()
        if (skipped) job.cancel()
        fade.animateTo(0f, tween(durationMillis = if (skipped) 220 else 520, easing = LinearEasing))
        onFinished()
    }

    val p = progress.value
    // 文案在雷达出现之后渐显。
    val textAlpha = ((p - 0.06f) / 0.18f).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(Brush.verticalGradient(listOf(Color(0xFF150D0A), Color(0xFF090605))))
    ) {
        // 深黑棕径向光晕背景
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF5A2419).copy(alpha = 0.70f),
                        Color(0xFF331812).copy(alpha = 0.45f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.62f, size.height * 0.28f),
                    radius = size.maxDimension * 0.72f
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF3D2414).copy(alpha = 0.60f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.40f, size.height * 0.42f),
                    radius = size.maxDimension * 0.52f
                )
            )
            // 远景微尘：金色小点缓慢漂移闪烁
            val dust = listOf(
                Triple(0.13f, 0.15f, 0.9f), Triple(0.83f, 0.35f, 0.7f), Triple(0.07f, 0.55f, 0.6f),
                Triple(0.92f, 0.77f, 0.8f), Triple(0.16f, 0.87f, 0.5f), Triple(0.31f, 0.09f, 0.7f),
                Triple(0.70f, 0.11f, 0.6f), Triple(0.88f, 0.62f, 0.45f), Triple(0.24f, 0.68f, 0.4f)
            )
            for ((fx, fy, a) in dust) {
                val twinkle = 0.35f + 0.65f * ((sin((p * 6f + fx * 9f).toDouble()).toFloat() + 1f) / 2f)
                drawCircle(
                    color = IntroGold.copy(alpha = 0.22f * a * twinkle),
                    radius = 4.5.dp.toPx(),
                    center = Offset(size.width * fx, size.height * fy)
                )
                drawCircle(
                    color = IntroGoldBright.copy(alpha = 0.42f * a * twinkle),
                    radius = 1.3.dp.toPx(),
                    center = Offset(size.width * fx, size.height * fy)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            // 顶部栏：菱形徽标 + RAIL // 550W + 跳过片头
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DiamondBadge()
                Spacer(Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(
                        "RAIL // 550W",
                        style = TextStyle(
                            color = IntroWarmWhite,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.4.sp
                        )
                    )
                    BasicText(
                        "中国铁路 · 站务推演",
                        style = TextStyle(
                            color = Color(0xFFB79C7E),
                            fontSize = 10.sp,
                            letterSpacing = 1.0.sp
                        )
                    )
                }
                Spacer(Modifier.weight(1f))
                SkipButton(onClick = { skipSignal.complete(true) })
            }

            // 中央：雷达 + 标题文案
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Radar(
                    progress = p,
                    modifier = Modifier
                        .widthIn(max = 330.dp)
                        .fillMaxWidth(0.66f)
                        .aspectRatio(1f)
                        .graphicsLayer {
                            val scale = 0.92f + 0.08f * EaseOut.transform((p / 0.22f).coerceIn(0f, 1f))
                            scaleX = scale
                            scaleY = scale
                        }
                )
                Spacer(Modifier.height(14.dp))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.graphicsLayer { alpha = textAlpha }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BasicText(
                            "550W",
                            style = TextStyle(
                                color = Color(0xFFD9B57E),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.2.sp
                            )
                        )
                        Box(Modifier.width(26.dp).height(1.dp).background(Color(0xFFD9B57E).copy(alpha = 0.8f)))
                        BasicText(
                            "站务推演中枢",
                            style = TextStyle(
                                color = Color(0xFFD9B57E),
                                fontSize = 12.sp,
                                letterSpacing = 1.6.sp
                            )
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        BasicText(
                            "550",
                            style = TextStyle(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color(0xFFFBEED8), Color(0xFFE7BC84), Color(0xFFC98E58))
                                ),
                                fontSize = 96.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = (-3).sp
                            )
                        )
                        BasicText(
                            "W",
                            style = TextStyle(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color(0xFFFBEED8), Color(0xFFE7BC84), Color(0xFFC98E58))
                                ),
                                fontSize = 64.sp,
                                fontWeight = FontWeight.Black
                            ),
                            modifier = Modifier.padding(bottom = 9.dp, start = 2.dp)
                        )
                    }
                    BasicText(
                        "站务推演",
                        style = TextStyle(
                            color = IntroWarmWhite,
                            fontSize = 40.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 7.sp
                        )
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Box(Modifier.width(22.dp).height(1.dp).background(IntroGold.copy(alpha = 0.85f)))
                        Spacer(Modifier.width(8.dp))
                        BasicText(
                            "中国铁路 · 车站信息屏",
                            style = TextStyle(
                                color = Color(0xFFE4C692),
                                fontSize = 13.sp,
                                letterSpacing = 1.8.sp
                            )
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.width(22.dp).height(1.dp).background(IntroGold.copy(alpha = 0.85f)))
                    }
                }
            }

            // 底部：红→暖金进度条 + 免责声明
            Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                val h = size.height
                drawLine(
                    color = Color(0xFF3C2B1F),
                    start = Offset(0f, h / 2f),
                    end = Offset(size.width, h / 2f),
                    strokeWidth = 1.2.dp.toPx()
                )
                val fraction = p.coerceIn(0f, 1f)
                if (fraction > 0.002f) {
                    val fillWidth = size.width * fraction
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color(0xFFE0462B), Color(0xFFEF9C52), Color(0xFFF2D9A8)),
                            startX = 0f,
                            endX = fillWidth
                        ),
                        topLeft = Offset(0f, h * 0.22f),
                        size = Size(fillWidth, h * 0.56f),
                        cornerRadius = CornerRadius(h * 0.28f, h * 0.28f)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            BasicText(
                "非官方原创概念片头 · 与影片出品方及铁路部门无关",
                style = TextStyle(
                    color = Color(0xFF9C7F68),
                    fontSize = 11.sp,
                    letterSpacing = 0.9.sp,
                    textAlign = TextAlign.Center
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun DiamondBadge() {
    Canvas(Modifier.size(24.dp)) {
        val w = size.width
        val stroke = Stroke(width = 1.3.dp.toPx())
        rotate(45f, pivot = center) {
            drawRect(
                color = Color(0xFFC9A265),
                topLeft = Offset(w * 0.22f, w * 0.22f),
                size = Size(w * 0.56f, w * 0.56f),
                style = stroke
            )
            drawRect(
                color = Color(0xFFC9A265).copy(alpha = 0.75f),
                topLeft = Offset(w * 0.37f, w * 0.37f),
                size = Size(w * 0.26f, w * 0.26f),
                style = Stroke(width = 0.9.dp.toPx())
            )
        }
    }
}

@Composable
private fun SkipButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(Color(0xFF1B100C).copy(alpha = 0.55f))
            .border(1.dp, Color(0xFFB9935C).copy(alpha = 0.78f), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            BasicText(
                "跳过片头",
                style = TextStyle(color = Color(0xFFF0E2CB), fontSize = 12.sp, letterSpacing = 0.5.sp)
            )
            GlyphIcon(Glyph.ARROW_UP_RIGHT, Color(0xFFE8C992), 11.dp)
        }
    }
}

/// 中央多层旋转雷达刻度环 + 核心暖金圆环与铁轨 / 信号灯几何徽标（全部 Canvas 绘制）。
@Composable
private fun Radar(progress: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val c = Offset(w / 2f, w / 2f)
        val strokeThin = 1.dp.toPx()
        val strokeMed = 1.6.dp.toPx()
        val rotOuter = progress * 130f
        val rotInner = -progress * 210f
        val rotCore = progress * 300f

        // 外圈淡金虚线环与细环
        drawCircle(
            color = IntroGold.copy(alpha = 0.16f),
            radius = w * 0.478f,
            center = c,
            style = Stroke(strokeThin)
        )
        drawCircle(
            color = IntroGold.copy(alpha = 0.10f),
            radius = w * 0.43f,
            center = c,
            style = Stroke(0.8.dp.toPx())
        )

        // 外圈精密刻度（金色，5 格一长）
        drawTickRing(
            center = c,
            radius = 0.408f,
            count = 100,
            shortLen = 0.011f,
            longLen = 0.026f,
            color = IntroGold.copy(alpha = 0.48f),
            rotation = rotOuter,
            longEvery = 5
        )
        // 外圈红橙点缀刻度
        drawTickRing(
            center = c,
            radius = 0.402f,
            count = 36,
            shortLen = 0.016f,
            longLen = 0.020f,
            color = IntroRed.copy(alpha = 0.62f),
            rotation = rotInner * 0.6f,
            longEvery = 6
        )
        // 内圈短刻度（铜橙）
        drawTickRing(
            center = c,
            radius = 0.345f,
            count = 60,
            shortLen = 0.009f,
            longLen = 0.020f,
            color = Color(0xFFD9915C).copy(alpha = 0.55f),
            rotation = rotInner,
            longEvery = 5
        )

        // 虚线环
        drawCircle(
            color = IntroGold.copy(alpha = 0.30f),
            radius = w * 0.30f,
            center = c,
            style = Stroke(
                width = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 8.dp.toPx()), rotCore % 360f)
            )
        )

        // 红橙弧段（旋转）
        drawArc(
            color = IntroRed.copy(alpha = 0.85f),
            startAngle = 192f + rotInner,
            sweepAngle = 54f,
            useCenter = false,
            topLeft = Offset(c.x - w * 0.398f, c.y - w * 0.398f),
            size = Size(w * 0.796f, w * 0.796f),
            style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
        )
        drawArc(
            color = IntroRedDeep.copy(alpha = 0.82f),
            startAngle = 16f + rotInner,
            sweepAngle = 42f,
            useCenter = false,
            topLeft = Offset(c.x - w * 0.382f, c.y - w * 0.382f),
            size = Size(w * 0.764f, w * 0.764f),
            style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
        )
        // 暖金高亮弧
        drawArc(
            color = IntroGoldBright.copy(alpha = 0.90f),
            startAngle = -58f + rotOuter,
            sweepAngle = 30f,
            useCenter = false,
            topLeft = Offset(c.x - w * 0.466f, c.y - w * 0.466f),
            size = Size(w * 0.932f, w * 0.932f),
            style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round)
        )
        drawArc(
            color = IntroGold.copy(alpha = 0.55f),
            startAngle = 200f + rotInner,
            sweepAngle = 34f,
            useCenter = false,
            topLeft = Offset(c.x - w * 0.312f, c.y - w * 0.312f),
            size = Size(w * 0.624f, w * 0.624f),
            style = Stroke(1.3.dp.toPx(), cap = StrokeCap.Round)
        )
        drawArc(
            color = IntroRed.copy(alpha = 0.70f),
            startAngle = 246f - rotCore,
            sweepAngle = 28f,
            useCenter = false,
            topLeft = Offset(c.x - w * 0.268f, c.y - w * 0.268f),
            size = Size(w * 0.536f, w * 0.536f),
            style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round)
        )

        // 轨道圆点（红橙点缀 + 暖金小点）
        orbitDot(c, 0.342f, -34f + rotInner * 1.15f, 0.010f, IntroRed, glow = true)
        orbitDot(c, 0.300f, 148f + rotCore * 0.5f, 0.0055f, IntroGoldBright, glow = true)
        orbitDot(c, 0.446f, 68f - rotOuter * 0.8f, 0.006f, IntroGold, glow = false)
        orbitDot(c, 0.236f, 24f + rotCore, 0.006f, IntroRed, glow = true)

        // 上 / 下指针三角
        drawTriangle(c, 0.432f, -90f, 0.017f, IntroGold.copy(alpha = 0.95f), pointingOut = true)
        drawTriangle(c, 0.432f, 90f, 0.012f, IntroGold.copy(alpha = 0.75f), pointingOut = true)

        // 核心暖金圆环
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFD69A58).copy(alpha = 0.34f),
                    Color(0xFF4A2716).copy(alpha = 0.16f),
                    Color.Transparent
                ),
                center = c,
                radius = w * 0.20f
            ),
            radius = w * 0.20f,
            center = c
        )
        drawCircle(
            color = IntroGold.copy(alpha = 0.52f),
            radius = w * 0.206f,
            center = c,
            style = Stroke(strokeMed)
        )
        drawCircle(
            color = IntroGoldBright.copy(alpha = 0.80f),
            radius = w * 0.174f,
            center = c,
            style = Stroke(1.dp.toPx())
        )

        // 核心内点阵环
        for (i in 0 until 36) {
            val deg = i * 10f + rotCore * 0.4f
            val rad = Math.toRadians(deg.toDouble())
            val point = Offset(
                c.x + cos(rad).toFloat() * w * 0.124f,
                c.y + sin(rad).toFloat() * w * 0.124f
            )
            drawCircle(IntroGold.copy(alpha = 0.42f), radius = 0.9.dp.toPx(), center = point)
        }

        // 左右暖金弧形括号
        drawArc(
            color = IntroGold,
            startAngle = 132f,
            sweepAngle = 96f,
            useCenter = false,
            topLeft = Offset(c.x - w * 0.140f, c.y - w * 0.140f),
            size = Size(w * 0.280f, w * 0.280f),
            style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round)
        )
        drawArc(
            color = IntroGold,
            startAngle = -48f,
            sweepAngle = 96f,
            useCenter = false,
            topLeft = Offset(c.x - w * 0.140f, c.y - w * 0.140f),
            size = Size(w * 0.280f, w * 0.280f),
            style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round)
        )
        orbitDot(c, 0.140f, -32f, 0.016f, IntroRed, glow = true)

        // 中央铁轨 / 信号灯几何徽标
        drawRailEmblem(center = c, w = w)
    }
}

private fun DrawScope.drawTickRing(
    center: Offset,
    radius: Float,
    count: Int,
    shortLen: Float,
    longLen: Float,
    color: Color,
    rotation: Float,
    longEvery: Int
) {
    val w = size.width
    val r = radius * w
    val shortPx = shortLen * w
    val longPx = longLen * w
    rotate(rotation, pivot = center) {
        for (i in 0 until count) {
            val deg = i * 360f / count
            val rad = Math.toRadians(deg.toDouble())
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            val long = i % longEvery == 0
            val len = if (long) longPx else shortPx
            drawLine(
                color = color,
                start = Offset(center.x + dx * r, center.y + dy * r),
                end = Offset(center.x + dx * (r - len), center.y + dy * (r - len)),
                strokeWidth = if (long) 1.1.dp.toPx() else 0.7.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

private fun DrawScope.orbitDot(
    center: Offset,
    radius: Float,
    angleDeg: Float,
    dotRadius: Float,
    color: Color,
    glow: Boolean
) {
    val w = size.width
    val rad = Math.toRadians(angleDeg.toDouble())
    val point = Offset(
        center.x + cos(rad).toFloat() * radius * w,
        center.y + sin(rad).toFloat() * radius * w
    )
    if (glow) {
        drawCircle(color.copy(alpha = 0.22f), radius = dotRadius * w * 2.6f, center = point)
    }
    drawCircle(color, radius = dotRadius * w, center = point)
}

private fun DrawScope.drawTriangle(
    center: Offset,
    radius: Float,
    angleDeg: Float,
    halfWidth: Float,
    color: Color,
    pointingOut: Boolean
) {
    val w = size.width
    val rad = Math.toRadians(angleDeg.toDouble())
    val dx = cos(rad).toFloat()
    val dy = sin(rad).toFloat()
    val tipR = radius * w + (if (pointingOut) 0.016f * w else 0f)
    val baseR = radius * w - (if (pointingOut) 0.010f * w else 0f)
    val tip = Offset(center.x + dx * tipR, center.y + dy * tipR)
    val base = Offset(center.x + dx * baseR, center.y + dy * baseR)
    val px = -dy * halfWidth * w
    val py = dx * halfWidth * w
    val path = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(base.x + px, base.y + py)
        lineTo(base.x - px, base.y - py)
        close()
    }
    drawPath(path, color)
}

/// 暖白双轨 + 暖金轨枕 + 顶部信号灯。
private fun DrawScope.drawRailEmblem(center: Offset, w: Float) {
    val cx = center.x
    val cy = center.y
    val topY = cy - 0.075f * w
    val botY = cy + 0.108f * w
    val halfBottom = 0.050f * w
    val halfTop = 0.013f * w
    val railStroke = 0.017f * w

    fun railHalf(y: Float): Float {
        val t = ((y - topY) / (botY - topY)).coerceIn(0f, 1f)
        return halfTop + (halfBottom - halfTop) * t
    }

    // 轨枕（暖金横杠）
    for (f in listOf(0.10f, 0.36f, 0.62f, 0.88f)) {
        val y = topY + (botY - topY) * f
        val half = railHalf(y)
        drawLine(
            color = Color(0xFFE3B577).copy(alpha = 0.95f),
            start = Offset(cx - half, y),
            end = Offset(cx + half, y),
            strokeWidth = 0.013f * w,
            cap = StrokeCap.Round
        )
    }

    // 双轨（暖白）
    drawLine(
        color = IntroWarmWhite,
        start = Offset(cx - halfTop, topY),
        end = Offset(cx - halfBottom, botY),
        strokeWidth = railStroke,
        cap = StrokeCap.Round
    )
    drawLine(
        color = IntroWarmWhite,
        start = Offset(cx + halfTop, topY),
        end = Offset(cx + halfBottom, botY),
        strokeWidth = railStroke,
        cap = StrokeCap.Round
    )

    // 顶部信号灯（暖金发光圆点）
    val lamp = Offset(cx, topY - 0.022f * w)
    drawCircle(Color(0xFFF7C98C).copy(alpha = 0.28f), radius = 0.050f * w, center = lamp)
    drawCircle(Color(0xFFF7C98C).copy(alpha = 0.55f), radius = 0.030f * w, center = lamp)
    drawCircle(Color(0xFFFFDA9E), radius = 0.020f * w, center = lamp)
}
