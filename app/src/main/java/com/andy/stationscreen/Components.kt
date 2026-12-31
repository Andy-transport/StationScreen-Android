package com.andy.stationscreen

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/// 只订阅 `store.nowMs` 的最小日期文字：每秒走时只重组这一行，不再带动整个顶栏 / 列表 / 卡片。
@Composable
fun NowDateText(store: AppStore, style: TextStyle, modifier: Modifier = Modifier) {
    BasicText(text = BoardRules.bjLongDate(store.nowMs), style = style, modifier = modifier)
}

/// 只订阅 `store.nowMs` 的最小走时文字（HH:mm:ss）。
@Composable
fun NowClockText(store: AppStore, style: TextStyle, modifier: Modifier = Modifier) {
    BasicText(text = BoardRules.bjClockText(store.nowMs), style = style, modifier = modifier)
}

// MARK: - 通用面板

/// 统一的自适应面板容器（浅色：白底 + 米金描边 + 轻柔投影；深色：黑曜石底 + 暖金描边；
/// 新年红金：半透深红 / 暗金渐变底 + 1dp 暖金细框 #D8B165）。
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (p.isDark) Modifier
                else Modifier.shadow(5.dp, shape, clip = true, ambientColor = p.shadow, spotColor = p.shadow)
            )
            .clip(shape)
            .background(ThemePalettes.panelFill(p))
            .border(1.dp, p.border, shape)
            .padding(padding),
        content = content
    )
}

// MARK: - 新年红金主题背景与金边祝福横幅（v1.0.14，仅「新年红金」主题生效）

/// 全屏背景：普通主题为 Palette.background 纯色；「新年红金」为 #6B131B → #490A10 竖向渐变
/// + 极淡暖金菱形暗格纹（纯 Compose Canvas 平铺绘制，零图片体积）。
fun Modifier.appBackground(p: Palette): Modifier = drawBehind {
    if (!p.isNewYear) {
        drawRect(p.background)
        return@drawBehind
    }
    drawRect(Brush.verticalGradient(listOf(Color(0xFF6B131B), Color(0xFF490A10))))
    // 顶部柔和暖光，增加酒红漆面层次（对应网页版径向暖光）。
    drawRect(
        Brush.radialGradient(
            colors = listOf(Color(0x38FFCD69), Color.Transparent),
            center = Offset(size.width * 0.06f, -size.height * 0.02f),
            radius = size.width * 1.15f
        )
    )
    drawRect(
        Brush.radialGradient(
            colors = listOf(Color(0x26FF7A5F), Color.Transparent),
            center = Offset(size.width * 0.94f, size.height * 0.04f),
            radius = size.width * 1.05f
        )
    )
    // 极淡暖金菱形暗格纹：45° / -45° 两组斜线平铺，间距 26dp，线宽 0.8dp。
    val step = 26.dp.toPx()
    val lineColor = Color(0xFFD8B165).copy(alpha = 0.055f)
    val strokeW = 0.8.dp.toPx()
    clipRect {
        var c = -size.height
        while (c < size.width) {
            drawLine(lineColor, Offset(c, 0f), Offset(c + size.height, size.height), strokeW)
            c += step
        }
        var d = 0f
        while (d < size.width + size.height) {
            drawLine(lineColor, Offset(d, 0f), Offset(d - size.height, size.height), strokeW)
            d += step
        }
    }
}

/// 「新年红金」专属：金边祝福横幅（圆角细金描边胶囊 · 内部深酒红绸带渐变 · 左侧金色菱形盘扣祥纹
/// + 两侧金色短竖条 · `2027 · 新年快乐 一路平安 · 万事顺遂`）。
@Composable
fun NewYearBanner(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colorStops = arrayOf(
                        0f to Color(0xFF8C121F),
                        0.28f to Color(0xFFC52D35),
                        0.5f to Color(0xFFDD4A43),
                        0.74f to Color(0xFFBD2832),
                        1f to Color(0xFF7D0E1B)
                    )
                )
            )
            .border(1.dp, Color(0xDBFFDD8F), shape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        NewYearFret(mirror = false, modifier = Modifier.width(18.dp).height(8.dp))
        NewYearKnot(size = 17.dp)
        BasicText(
            text = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        color = Color(0xFFFFE6A6),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    )
                ) { append("2027 · 新年快乐") }
                append("  ")
                withStyle(
                    SpanStyle(
                        color = Color(0xFFFFE9C5),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.7.sp
                    )
                ) { append("一路平安 · 万事顺遂") }
            },
            style = TextStyle(textAlign = TextAlign.Center),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.weight(1f)
        )
        NewYearFret(mirror = true, modifier = Modifier.width(18.dp).height(8.dp))
    }
}

/// 横幅两侧金色短竖条（4 根，由外向内渐亮；mirror = true 时镜像）。
@Composable
private fun NewYearFret(mirror: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val bars = 4
        val barW = 1.5.dp.toPx()
        val gap = 2.6.dp.toPx()
        val total = bars * barW + (bars - 1) * gap
        val startX = (size.width - total) / 2f
        val alphas = floatArrayOf(0.30f, 0.52f, 0.76f, 1f)
        for (i in 0 until bars) {
            val a = if (mirror) alphas[bars - 1 - i] else alphas[i]
            val x = startX + i * (barW + gap)
            drawRoundRect(
                color = Color(0xFFE9BA68).copy(alpha = a * 0.9f),
                topLeft = Offset(x, 0f),
                size = Size(barW, size.height),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

/// 金色菱形盘扣祥纹：45° 旋转圆角方框 + 穿过中心的十字细线。
@Composable
private fun NewYearKnot(size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val c = Offset(w / 2f, w / 2f)
        val gold = Color(0xFFF2CC7A)
        val side = w * 0.62f
        rotate(degrees = 45f, pivot = c) {
            drawRoundRect(
                color = gold,
                topLeft = Offset(c.x - side / 2f, c.y - side / 2f),
                size = Size(side, side),
                cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                style = Stroke(width = 1.8.dp.toPx())
            )
            val over = w * 0.50f
            drawLine(gold, Offset(c.x, c.y - over), Offset(c.x, c.y + over), 1.4.dp.toPx(), StrokeCap.Round)
            drawLine(gold, Offset(c.x - over, c.y), Offset(c.x + over, c.y), 1.4.dp.toPx(), StrokeCap.Round)
        }
    }
}

// MARK: - 图标（Canvas 手绘，无第三方图标库）

enum class Glyph { SEARCH, GEAR, REFRESH, CLOSE, CHECK, LIST, SPLIT, CLOCK, PIN, ARROW_RIGHT, ARROW_UP_RIGHT, WARNING, HOURGLASS, CIRCLE }

@Composable
fun GlyphIcon(
    glyph: Glyph,
    tint: Color,
    iconSize: Dp = 16.dp,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.6.dp
) {
    Canvas(modifier.size(iconSize)) {
        val w = size.width
        val sw = strokeWidth.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(x * w, y * w)
        when (glyph) {
            Glyph.SEARCH -> {
                drawCircle(tint, radius = w * 0.26f, center = p(0.42f, 0.42f), style = stroke)
                drawLine(tint, p(0.61f, 0.61f), p(0.86f, 0.86f), sw, StrokeCap.Round)
            }
            Glyph.GEAR -> {
                drawCircle(tint, radius = w * 0.16f, center = p(0.5f, 0.5f), style = stroke)
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4.0
                    val c = cos(a).toFloat()
                    val s = sin(a).toFloat()
                    drawLine(
                        tint,
                        p(0.5f + 0.27f * c, 0.5f + 0.27f * s),
                        p(0.5f + 0.43f * c, 0.5f + 0.43f * s),
                        sw,
                        StrokeCap.Round
                    )
                }
            }
            Glyph.REFRESH -> {
                drawArc(
                    color = tint,
                    startAngle = -60f,
                    sweepAngle = 300f,
                    useCenter = false,
                    topLeft = p(0.18f, 0.18f),
                    size = Size(w * 0.64f, w * 0.64f),
                    style = stroke
                )
                drawLine(tint, p(0.68f, 0.21f), p(0.53f, 0.17f), sw, StrokeCap.Round)
                drawLine(tint, p(0.68f, 0.21f), p(0.66f, 0.37f), sw, StrokeCap.Round)
            }
            Glyph.CLOSE -> {
                drawLine(tint, p(0.26f, 0.26f), p(0.74f, 0.74f), sw, StrokeCap.Round)
                drawLine(tint, p(0.74f, 0.26f), p(0.26f, 0.74f), sw, StrokeCap.Round)
            }
            Glyph.CHECK -> {
                drawLine(tint, p(0.2f, 0.52f), p(0.42f, 0.73f), sw, StrokeCap.Round)
                drawLine(tint, p(0.42f, 0.73f), p(0.8f, 0.28f), sw, StrokeCap.Round)
            }
            Glyph.LIST -> {
                for (y in listOf(0.28f, 0.5f, 0.72f)) {
                    drawCircle(tint, radius = w * 0.045f, center = p(0.18f, y))
                    drawLine(tint, p(0.34f, y), p(0.84f, y), sw, StrokeCap.Round)
                }
            }
            Glyph.SPLIT -> {
                drawRoundRect(
                    color = tint,
                    topLeft = p(0.12f, 0.2f),
                    size = Size(w * 0.76f, w * 0.6f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke
                )
                drawLine(tint, p(0.5f, 0.2f), p(0.5f, 0.8f), sw, StrokeCap.Round)
            }
            Glyph.CLOCK -> {
                drawCircle(tint, radius = w * 0.34f, center = p(0.5f, 0.5f), style = stroke)
                drawLine(tint, p(0.5f, 0.5f), p(0.5f, 0.28f), sw, StrokeCap.Round)
                drawLine(tint, p(0.5f, 0.5f), p(0.66f, 0.6f), sw, StrokeCap.Round)
            }
            Glyph.PIN -> {
                val path = Path().apply {
                    moveTo(p(0.5f, 0.88f).x, p(0.5f, 0.88f).y)
                    cubicTo(p(0.2f, 0.6f).x, p(0.2f, 0.6f).y, p(0.22f, 0.16f).x, p(0.22f, 0.16f).y, p(0.5f, 0.16f).x, p(0.5f, 0.16f).y)
                    cubicTo(p(0.78f, 0.16f).x, p(0.78f, 0.16f).y, p(0.8f, 0.6f).x, p(0.8f, 0.6f).y, p(0.5f, 0.88f).x, p(0.5f, 0.88f).y)
                    close()
                }
                drawPath(path, tint, style = stroke)
                drawCircle(tint, radius = w * 0.085f, center = p(0.5f, 0.4f))
            }
            Glyph.ARROW_RIGHT -> {
                drawLine(tint, p(0.14f, 0.5f), p(0.84f, 0.5f), sw, StrokeCap.Round)
                drawLine(tint, p(0.84f, 0.5f), p(0.62f, 0.3f), sw, StrokeCap.Round)
                drawLine(tint, p(0.84f, 0.5f), p(0.62f, 0.7f), sw, StrokeCap.Round)
            }
            Glyph.ARROW_UP_RIGHT -> {
                drawLine(tint, p(0.24f, 0.76f), p(0.76f, 0.24f), sw, StrokeCap.Round)
                drawLine(tint, p(0.34f, 0.24f), p(0.76f, 0.24f), sw, StrokeCap.Round)
                drawLine(tint, p(0.76f, 0.24f), p(0.76f, 0.66f), sw, StrokeCap.Round)
            }
            Glyph.WARNING -> {
                val path = Path().apply {
                    moveTo(p(0.5f, 0.14f).x, p(0.5f, 0.14f).y)
                    lineTo(p(0.9f, 0.84f).x, p(0.9f, 0.84f).y)
                    lineTo(p(0.1f, 0.84f).x, p(0.1f, 0.84f).y)
                    close()
                }
                drawPath(path, tint, style = stroke)
                drawLine(tint, p(0.5f, 0.38f), p(0.5f, 0.6f), sw, StrokeCap.Round)
                drawCircle(tint, radius = sw * 0.55f, center = p(0.5f, 0.72f))
            }
            Glyph.HOURGLASS -> {
                val top = Path().apply {
                    moveTo(p(0.25f, 0.16f).x, p(0.25f, 0.16f).y)
                    lineTo(p(0.75f, 0.16f).x, p(0.75f, 0.16f).y)
                    lineTo(p(0.5f, 0.5f).x, p(0.5f, 0.5f).y)
                    close()
                }
                val bottom = Path().apply {
                    moveTo(p(0.25f, 0.84f).x, p(0.25f, 0.84f).y)
                    lineTo(p(0.75f, 0.84f).x, p(0.75f, 0.84f).y)
                    lineTo(p(0.5f, 0.5f).x, p(0.5f, 0.5f).y)
                    close()
                }
                drawPath(top, tint, style = stroke)
                drawPath(bottom, tint, style = stroke)
            }
            Glyph.CIRCLE -> {
                drawCircle(tint, radius = w * 0.32f, center = p(0.5f, 0.5f), style = stroke)
            }
        }
    }
}

@Composable
fun RingSpinner(color: Color, iconSize: Dp = 18.dp, strokeWidth: Dp = 2.dp) {
    val transition = rememberInfiniteTransition(label = "ringSpinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "ringSpinnerAngle"
    )
    Canvas(Modifier.size(iconSize).graphicsLayer { rotationZ = angle }) {
        val sw = strokeWidth.toPx()
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(sw / 2f, sw / 2f),
            size = Size(size.width - sw, size.height - sw),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
    }
}

// MARK: - 文本样式辅助

fun textStyle(
    color: Color,
    size: Int,
    weight: FontWeight = FontWeight.Normal,
    mono: Boolean = false,
    letterSpacing: Float = 0f,
    textAlign: TextAlign? = null
): TextStyle = TextStyle(
    color = color,
    fontSize = size.sp,
    fontWeight = weight,
    fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
    letterSpacing = letterSpacing.sp,
    textAlign = textAlign ?: TextAlign.Start
)

// MARK: - 站名首字印章（金边方框）

@Composable
fun SealBox(text: String, size: Dp = 44.dp) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(size * 0.2f)
    val fontSize = with(LocalDensity.current) { (size * 0.46f).toSp() }
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(p.gold.copy(alpha = 0.10f))
            .border(1.2.dp, p.borderStrong, shape),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = TextStyle(color = p.gold, fontSize = fontSize, fontWeight = FontWeight.Bold)
        )
    }
}

// MARK: - 小号徽标

@Composable
fun MicroBadge(text: String, color: Color) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), shape)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        BasicText(text, style = textStyle(color, 10, FontWeight.SemiBold))
    }
}

/// 01 车站信息的状态徽标（已发车 / 即将发车 / 候车 / 即将到达 / 停站中 / 已到达 / —）。
@Composable
fun StatusPill(status: TrainStatus) {
    val p = LocalPalette.current
    val color = when (status.key) {
        "soon" -> p.green
        "waiting" -> p.blue
        "arriving", "stopping" -> p.cyan
        else -> p.gray
    }
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.42f), shape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        BasicText(status.label, style = textStyle(color, 11, FontWeight.SemiBold))
    }
}

/// 02 车站大屏的状态徽标（检票 / 候车 / 后续）。
@Composable
fun BoardStatusPill(status: BoardRules.BoardStatus) {
    val p = LocalPalette.current
    val color = p.statusColor(status.colorKey)
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.42f), shape)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        BasicText(status.label, style = textStyle(color, 11, FontWeight.SemiBold))
    }
}

/// 列车类型小徽标（快速 / 动车 / 高速 …）。
@Composable
fun TypeBadge(text: String) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(p.gold.copy(alpha = 0.12f))
            .border(1.dp, p.gold.copy(alpha = 0.30f), shape)
            .padding(horizontal = 5.dp, vertical = 2.dp)
    ) {
        BasicText(text.ifEmpty { "—" }, style = textStyle(p.goldSoft, 10, FontWeight.SemiBold))
    }
}

/// 始发 / 终到 / 经停 小标签。
@Composable
fun ScopeTag(train: Train) {
    val p = LocalPalette.current
    val label: String
    val color: Color
    when {
        train.originAtStation -> {
            label = "始发"; color = p.gold
        }
        train.terminatesAtStation -> {
            label = "终到"; color = p.blue
        }
        else -> {
            label = "经停"; color = p.gray
        }
    }
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = Modifier
            .border(1.dp, color.copy(alpha = 0.45f), shape)
            .padding(horizontal = 4.dp, vertical = 1.dp)
    ) {
        BasicText(label, style = textStyle(color, 9, FontWeight.SemiBold))
    }
}

/// 「到 03:10 / 开 03:38 次日 / 站台 5 / 检票口 —」小字段。
@Composable
fun LabeledTime(title: String, value: String, nextDay: Boolean = false) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        BasicText(title, style = textStyle(p.textMuted, 10))
        BasicText(value, style = textStyle(p.textSecondary, 12, FontWeight.Medium, mono = true))
        if (nextDay) {
            BasicText("次日", style = textStyle(p.gold, 9, FontWeight.SemiBold))
        }
    }
}

// MARK: - 加载 / 空 / 错误提示卡片

@Composable
fun InfoMessageCard(
    title: String,
    detail: String,
    isError: Boolean = false,
    retry: (() -> Unit)? = null
) {
    val p = LocalPalette.current
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlyphIcon(if (isError) Glyph.WARNING else Glyph.HOURGLASS, if (isError) p.red else p.gold, 15.dp)
                BasicText(title, style = textStyle(if (isError) p.red else p.textPrimary, 14, FontWeight.SemiBold))
            }
            BasicText(detail, style = textStyle(p.textSecondary, 12))
            if (retry != null) {
                GlassButton(
                    onClick = retry,
                    tone = GlassTone.PRIMARY,
                    horizontalPadding = 11.dp,
                    verticalPadding = 6.dp
                ) {
                    BasicText("重新加载", style = textStyle(p.goldSoft, 12, FontWeight.SemiBold))
                }
            }
        }
    }
}

// MARK: - 数据来源卡片（01 / 02 共用）

@Composable
fun SourceCard(store: AppStore, slot: AppStore.StationSlot) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            val payload = slot.payload
            when {
                payload != null -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SourceTag()
                        BasicText(
                            payload.sourceName ?: "12306 车站大屏（微信小程序接口）",
                            style = textStyle(p.textPrimary, 13, FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (payload.stale) {
                            MicroBadge("回退旧缓存", p.gold)
                        } else {
                            MicroBadge("已连接上游", p.green)
                        }
                    }
                    BasicText("非官方授权 · 非官方实时数据", style = textStyle(p.textSecondary, 11))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            MetaItem("车次日期", payload.date.ifEmpty { "—" }, Modifier.weight(1f))
                            FetchedAgeItem(store, payload, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            MetaItem("接口数据时间", payload.upstreamBaseDatetime ?: "—", Modifier.weight(1f))
                            MetaItem(
                                "缓存",
                                if (payload.stale) "已过期，展示上次结果"
                                else "有效（TTL ${payload.cacheTtlSeconds ?: 45} 秒）",
                                Modifier.weight(1f)
                            )
                        }
                    }
                    RefreshRow(store, slot, scope)
                    warningText(payload, slot)?.let { warning ->
                        BasicText(warning, style = textStyle(p.red, 12, FontWeight.Medium))
                    }
                }
                slot.loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RingSpinner(p.gold, 18.dp)
                        BasicText(
                            "正在读取 12306 车站大屏的当天全部车次…",
                            style = textStyle(p.textPrimary, 13, FontWeight.Medium)
                        )
                    }
                }
                slot.error.isNotEmpty() -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SourceTag()
                        BasicText(
                            "12306 车站大屏（微信小程序接口）",
                            style = textStyle(p.textPrimary, 13, FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicText(
                        "车次数据暂时不可用：${slot.error}。将自动重试，也可点击「立即刷新」。",
                        style = textStyle(p.red, 12)
                    )
                    RefreshRow(store, slot, scope)
                }
                else -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SourceTag()
                        BasicText(
                            "12306 车站大屏（微信小程序接口）",
                            style = textStyle(p.textPrimary, 13, FontWeight.SemiBold)
                        )
                    }
                    BasicText("等待加载…", style = textStyle(p.textSecondary, 12))
                }
            }
        }
    }
}

@Composable
private fun SourceTag() {
    val p = LocalPalette.current
    Box(
        modifier = Modifier
            .border(1.dp, p.borderStrong, RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        BasicText("数据来源", style = textStyle(p.gold, 11, FontWeight.SemiBold))
    }
}

@Composable
private fun MetaItem(title: String, value: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Column(modifier) {
        BasicText(title, style = textStyle(p.textMuted, 10))
        BasicText(value, style = textStyle(p.textSecondary, 11, FontWeight.Medium, mono = true))
    }
}

/// 「抓取于」一项：读取 nowMs 计算“xx 秒前”，把每秒重组限制在这张卡片内的一小块。
@Composable
private fun FetchedAgeItem(store: AppStore, payload: TrainsResponse, modifier: Modifier = Modifier) {
    MetaItem(
        "抓取于",
        "${store.fetchedClockText(payload)}（${store.ageText(payload)}）",
        modifier
    )
}

/// 「下次刷新 xx 秒」倒计时：独立最小 Composable，避免 SourceCard 整体每秒重组。
@Composable
private fun NextRefreshText(store: AppStore, slot: AppStore.StationSlot, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    BasicText(
        "下次刷新 ${store.nextRefreshText(slot)} · 约 45 秒自动刷新",
        style = textStyle(p.textSecondary, 11, mono = true),
        modifier = modifier
    )
}

@Composable
private fun RefreshRow(
    store: AppStore,
    slot: AppStore.StationSlot,
    scope: kotlinx.coroutines.CoroutineScope
) {
    val p = LocalPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        NextRefreshText(store, slot, Modifier.weight(1f))
        GlassButton(
            onClick = { scope.launch { store.refreshTrains(force = true) } },
            tone = GlassTone.PRIMARY,
            horizontalPadding = 10.dp,
            verticalPadding = 6.dp
        ) {
            GlyphIcon(Glyph.REFRESH, p.goldSoft, 13.dp)
            BasicText("立即刷新", style = textStyle(p.goldSoft, 12, FontWeight.SemiBold))
        }
    }
}

private fun warningText(payload: TrainsResponse, slot: AppStore.StationSlot): String? {
    if (payload.stale) {
        val reason = (payload.error ?: "").trim()
        return "上游刷新失败：${reason.ifEmpty { "上游暂不可用" }}"
    }
    if (slot.error.isNotEmpty()) {
        return "本次刷新失败：${slot.error}"
    }
    return null
}

// MARK: - 设置页信息行

@Composable
fun InfoRow(title: String, value: String) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText(title, style = textStyle(p.textMuted, 12), modifier = Modifier.width(76.dp))
        BasicText(value, style = textStyle(p.textPrimary, 12), modifier = Modifier.weight(1f))
    }
}

@Composable
fun SectionTitle(text: String) {
    val p = LocalPalette.current
    BasicText(text, style = textStyle(p.gold, 12, FontWeight.SemiBold))
}

// MARK: - 通用开关（磨砂胶囊，不采样 backdrop）

@Composable
fun GlassToggleSwitch(checked: Boolean, modifier: Modifier = Modifier, onCheckedChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val thumbOffset by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "glassToggle"
    )
    Box(
        modifier = modifier
            .width(46.dp)
            .height(26.dp)
            .clip(shape)
            .background(if (checked) p.gold.copy(alpha = 0.55f) else p.border)
            .border(1.dp, if (checked) p.goldSoft.copy(alpha = 0.80f) else p.borderStrong, shape)
            .clickable(
                interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(),
                indication = null,
                role = androidx.compose.ui.semantics.Role.Switch,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer { translationX = thumbOffset * 20.dp.toPx() }
                .size(22.dp)
                .clip(shape)
                .background(if (checked) p.goldSoft else p.textMuted)
        )
    }
}
