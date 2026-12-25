package com.andy.stationscreen

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow

/// 自适应液态玻璃色调（深色暖金 / 浅色铜金）。
enum class GlassTone(val tintOpacity: Float) {
    /// 未选中 / 普通按钮：无色玻璃。
    NEUTRAL(0f),

    /// 选中 / 强调：金色染色玻璃。
    SELECTED(0.30f),

    /// 主要操作（立即刷新 / 重新加载）：更明显的金色染色玻璃。
    PRIMARY(0.46f)
}

/// Android 13+（API 33）启用真实 AGSL 折射 / 高光 / 模糊；API 26–32 自动降级为半透明磨砂 + 暖金描边。
fun isLiquidGlassSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

@Composable
fun rememberPressScale(interactionSource: MutableInteractionSource, pressedScale: Float = 0.96f): Float {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 650f),
        label = "glassPressScale"
    )
    return scale
}

/**
 * 液态玻璃表面：
 * - API 33+：通过 `drawBackdrop` 采样背景层，叠加 vibrancy + blur + lens 折射 + 高光 + 投影，
 *   并按压缩放（弹性按压），在表面层叠加玻璃底色 / 金色染色。
 * - API 26–32：半透明磨砂底 + 渐变描边（白 → 暖金），保持同样的按压形变。
 */
@Composable
fun GlassSurface(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    tone: GlassTone = GlassTone.NEUTRAL,
    onClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = rememberPressScale(interactionSource)
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            role = role,
            onClick = onClick
        )
    } else {
        Modifier
    }
    val base = modifier.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }

    if (isLiquidGlassSupported()) {
        val surfaceColor = palette.glassSurface
        val gold = palette.gold
        val dark = palette.isDark
        Box(
            base
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        vibrancy()
                        blur(6.dp.toPx())
                        lens(14.dp.toPx(), 20.dp.toPx())
                    },
                    highlight = { Highlight.Default.copy(alpha = if (pressed) 0.90f else 0.55f) },
                    shadow = { Shadow(radius = 12.dp, alpha = if (dark) 0.45f else 0.16f) },
                    onDrawSurface = {
                        drawRect(surfaceColor)
                        if (tone.tintOpacity > 0f) {
                            drawRect(
                                gold.copy(
                                    alpha = if (dark) tone.tintOpacity * 0.62f else tone.tintOpacity * 0.50f
                                )
                            )
                        }
                        if (pressed) {
                            drawRect(Color.White.copy(alpha = if (dark) 0.08f else 0.22f))
                        }
                    }
                )
                .then(clickableModifier)
                .padding(contentPadding),
            content = content
        )
    } else {
        val borderBrush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (palette.isDark) 0.30f else 0.85f),
                palette.gold.copy(alpha = if (tone == GlassTone.NEUTRAL) 0.50f else 0.82f)
            )
        )
        val surface = if (tone.tintOpacity > 0f) {
            lerp(palette.fallbackGlass, palette.gold.copy(alpha = 0.45f), tone.tintOpacity * 0.55f)
        } else {
            palette.fallbackGlass
        }
        Box(
            base
                .clip(shape)
                .background(surface, shape)
                .border(1.2.dp, borderBrush, shape)
                .then(clickableModifier)
                .padding(contentPadding),
            content = content
        )
    }
}

/// 胶囊 / 圆形 / 圆角玻璃按钮：内容为一枚横向排列的 Row。
@Composable
fun GlassButton(
    backdrop: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    tone: GlassTone = GlassTone.NEUTRAL,
    horizontalPadding: Dp = 11.dp,
    verticalPadding: Dp = 7.dp,
    rowModifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(4.dp),
    content: @Composable RowScope.() -> Unit
) {
    GlassSurface(
        backdrop = backdrop,
        modifier = modifier,
        shape = shape,
        tone = tone,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding)
    ) {
        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = horizontalArrangement,
            content = content
        )
    }
}
