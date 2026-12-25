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

/// 本次进程是否允许启用 Backdrop 实时采样：
/// - 仅 Android 13+（API 33）启用（Backdrop 2.0.2 的 blur 需要 API 31 的 RenderEffect，
///   lens 需要 API 33 的 AGSL RuntimeShader；库内部也各自按 SDK_INT 判断，这里再兜一层）。
/// - 上次运行发生过未捕获崩溃（[CrashGuard.safeMode]）时自动关闭，退回磨砂材质，优先保证能启动。
fun canSampleBackdrop(): Boolean = isLiquidGlassSupported() && !CrashGuard.safeMode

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
 * 磨砂玻璃表面（默认）：半透明磨砂底 + 渐变描边（白 → 暖金）+ 弹性按压形变。
 * 不做任何 Backdrop 采样，因此可以安全地放在 `Modifier.layerBackdrop(...)` 记录层内部。
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    tone: GlassTone = GlassTone.NEUTRAL,
    onClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    GlassSurfaceImpl(
        backdrop = null,
        modifier = modifier,
        shape = shape,
        tone = tone,
        onClick = onClick,
        role = role,
        contentPadding = contentPadding,
        content = content
    )
}

/**
 * 液态玻璃表面（仅用于记录层**之外**的悬浮控件，例如底部悬浮导航栏）：
 * - Android 13+ 且未处于安全模式：通过 `drawBackdrop` 采样兄弟层 `layerBackdrop`，
 *   叠加 vibrancy + blur + lens 折射 + 高光 + 投影。
 * - 其他情况：自动降级为磨砂材质。
 *
 * ⚠️ 严禁把任何使用 `drawBackdrop` 的节点放进它采样的 `Modifier.layerBackdrop(backdrop)` 子树里：
 * 记录层会采样正在录制的自身图层，形成循环引用并在 RenderThread 触发 SIGSEGV native 崩溃
 * （Java 层 try/catch 抓不到，表现为冷启动闪退）。Backdrop 官方文档 “Glass on glass / 层采样自身” 同样说明这一点。
 */
@Composable
fun LiquidGlassSurface(
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    tone: GlassTone = GlassTone.NEUTRAL,
    onClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    GlassSurfaceImpl(
        backdrop = backdrop,
        modifier = modifier,
        shape = shape,
        tone = tone,
        onClick = onClick,
        role = role,
        contentPadding = contentPadding,
        content = content
    )
}

@Composable
private fun GlassSurfaceImpl(
    backdrop: Backdrop?,
    modifier: Modifier,
    shape: Shape,
    tone: GlassTone,
    onClick: (() -> Unit)?,
    role: Role,
    contentPadding: PaddingValues,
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

    if (backdrop != null && canSampleBackdrop()) {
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

/// 胶囊 / 圆形 / 圆角玻璃按钮：内容为一枚横向排列的 Row（磨砂材质，不采样 backdrop）。
@Composable
fun GlassButton(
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

/// 液态玻璃胶囊按钮（仅限记录层之外的悬浮控件使用）。
@Composable
fun LiquidGlassButton(
    backdrop: Backdrop?,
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
    LiquidGlassSurface(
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
