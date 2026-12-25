package com.andy.stationscreen

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun StationScreenApp(store: AppStore) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (store.appearance) {
        AppearanceMode.SYSTEM -> systemDark
        AppearanceMode.DARK -> true
        AppearanceMode.LIGHT -> false
    }
    val palette = if (isDark) DarkPalette else LightPalette

    // 仅冷启动时播放一次 550W 片头；播放期间主界面已在后台加载数据。
    // 上次运行崩溃过时（CrashGuard 有记录）不播片头，直接露出主界面（崩溃日志由 MainActivity 的原生对话框展示）。
    var showIntro by remember { mutableStateOf(store.introEnabled && CrashGuard.pendingReport == null) }

    val view = LocalView.current
    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !isDark && !showIntro
        controller.isAppearanceLightNavigationBars = !isDark && !showIntro
    }

    // 每秒驱动界面时钟：更新时间、45 秒自动刷新 / 12 秒失败重试 / 20 秒翻页。
    LaunchedEffect(Unit) {
        store.start()
        while (isActive) {
            val now = System.currentTimeMillis()
            store.tick(now)
            delay(1000L - (now % 1000L))
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                store.onResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    CompositionLocalProvider(LocalPalette provides palette) {
        Box(Modifier.fillMaxSize().background(palette.background)) {
            // 内容层：整屏滚动内容录进 backdrop 图层，仅供记录层**之外**的底部悬浮玻璃导航栏采样。
            // ⚠️ 记录层子树内部不得再有任何 drawBackdrop（GlassSurface / GlassButton 都是不采样的磨砂材质），
            // 否则记录层会采样正在录制的自身图层，形成循环并在 RenderThread 触发 SIGSEGV 冷启动闪退。
            val backdrop = rememberLayerBackdrop()
            val sampleBackdrop = canSampleBackdrop()
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (sampleBackdrop) Modifier.layerBackdrop(backdrop) else Modifier)
                    .background(palette.background)
            ) {
                // 01 车站信息 ↔ 02 车站大屏：交叉淡入淡出 + 与底栏指示器滑动方向一致的轻微水平位移 / 缩放。
                AnimatedContent(
                    targetState = store.mode,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        val slideSpec = spring<IntOffset>(
                            dampingRatio = 0.84f,
                            stiffness = 380f,
                            visibilityThreshold = IntOffset.VisibilityThreshold
                        )
                        val scaleSpec = spring<Float>(
                            dampingRatio = 0.82f,
                            stiffness = 360f,
                            visibilityThreshold = 0.001f
                        )
                        val fadeSpec = tween<Float>(durationMillis = 260, easing = FastOutSlowInEasing)
                        val exitFadeSpec = tween<Float>(durationMillis = 190, easing = FastOutSlowInEasing)
                        (
                            fadeIn(animationSpec = fadeSpec, initialAlpha = 0f) +
                                slideInHorizontally(animationSpec = slideSpec) { fullWidth -> direction * (fullWidth / 9) } +
                                scaleIn(
                                    animationSpec = scaleSpec,
                                    initialScale = 0.975f,
                                    transformOrigin = TransformOrigin(0.5f, 0.35f)
                                )
                            ) togetherWith (
                            fadeOut(animationSpec = exitFadeSpec, targetAlpha = 0f) +
                                slideOutHorizontally(animationSpec = slideSpec) { fullWidth -> -direction * (fullWidth / 11) } +
                                scaleOut(
                                    animationSpec = scaleSpec,
                                    targetScale = 0.985f,
                                    transformOrigin = TransformOrigin(0.5f, 0.35f)
                                )
                            ) using SizeTransform(clip = false)
                    },
                    label = "tabContent"
                ) { mode ->
                    when (mode) {
                        AppStore.Mode.INFO -> StationInfoScreen(store)
                        AppStore.Mode.BOARD -> ShowBoardScreen(store)
                    }
                }
            }

            // 底部悬浮液态玻璃导航栏：位于记录层外的兄弟节点，采样内容层 backdrop 绘制毛玻璃 + 折射。
            BottomGlassNav(
                store = store,
                backdrop = if (sampleBackdrop) backdrop else null,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp, vertical = 10.dp)
            )

            if (store.showPicker) {
                StationPickerScreen(store)
            }
            if (store.showSettings) {
                SettingsScreen(store)
            }

            // 片头永远在最上层，淡出后露出已在后台加载好的主界面。
            if (showIntro) {
                IntroScreen(
                    onFinished = { showIntro = false },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

// MARK: - 顶部栏

@Composable
fun AppTopBar(store: AppStore, modeOverride: AppStore.Mode? = null) {
    val p = LocalPalette.current
    // 页面切换动画期间旧页面仍在绘制，显式传入所属 mode，避免旧页面标题被 store.mode 瞬间改写。
    val mode = modeOverride ?: store.mode
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 10.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                BasicText(
                    mode.eyebrow,
                    style = textStyle(p.gold, 11, FontWeight.SemiBold, mono = true, letterSpacing = 1.6f)
                )
                BasicText(mode.title, style = textStyle(p.textPrimary, 26, FontWeight.Bold))
                BasicText(mode.subtitle, style = textStyle(p.textSecondary, 12))
            }
            Column(horizontalAlignment = Alignment.End) {
                BasicText(BoardRules.bjLongDate(store.nowMs), style = textStyle(p.textSecondary, 11))
                BasicText(
                    BoardRules.bjClockText(store.nowMs),
                    style = textStyle(p.gold, 22, FontWeight.SemiBold, mono = true)
                )
                BasicText("北京时间 · 真实走时", style = textStyle(p.textMuted, 9))
            }
            GlassSurface(
                modifier = Modifier.size(38.dp),
                shape = CircleShape,
                tone = GlassTone.NEUTRAL,
                onClick = { store.showSettings = true }
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    GlyphIcon(Glyph.GEAR, p.goldSoft, 18.dp)
                }
            }
        }
        StationSwitchBar(store)
    }
}

@Composable
fun StationSwitchBar(store: AppStore) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (station in store.quickStations) {
            val active = store.selectedStationId == station.id
            GlassButton(
                onClick = { store.selectStation(station.id) },
                tone = if (active) GlassTone.SELECTED else GlassTone.NEUTRAL
            ) {
                BasicText(
                    station.name,
                    style = textStyle(if (active) p.goldSoft else p.textSecondary, 12, FontWeight.SemiBold)
                )
            }
        }
        GlassButton(onClick = { store.showPicker = true }) {
            GlyphIcon(Glyph.SEARCH, p.textSecondary, 12.dp)
            BasicText("全国车站", style = textStyle(p.textSecondary, 12, FontWeight.SemiBold))
        }
        if (!store.isCurrentStationQuick) {
            GlassSurface(
                shape = RoundedCornerShape(50),
                tone = GlassTone.SELECTED,
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp)
            ) {
                BasicText(
                    store.currentStation.name,
                    style = textStyle(p.goldSoft, 12, FontWeight.SemiBold)
                )
            }
        }
    }
}

// MARK: - 底部悬浮液态玻璃导航栏

/// 底部悬浮液态玻璃导航栏（全应用唯一采样内容层 backdrop 的容器）：
/// - 选中指示器由独立的「液态玻璃胶囊」绘制，点击 tab 用低阻尼弹簧（dampingRatio 0.72 / stiffness 380）
///   连续滑向目标，并带速度驱动的果冻拉伸（水平拉长、垂直压扁）；
/// - 支持在底栏上水平拖动跟手移动指示器，松手按位置 + 速度投影吸附到最近 tab；
/// - 按压 / 拖动 / 切换途中，底栏与指示器的折射（lens）、模糊、高光角度/透明度、缩放都随进度平滑插值。
///
/// ⚠️ 层级红线：底栏整体与指示器都位于内容层 `layerBackdrop` 记录层**之外**（兄弟节点）。
/// 指示器虽然是底栏的子节点，但只采样「内容记录层」这同一个已录制完成的兄弟层；内容层子树内没有任何
/// drawBackdrop，因此不会出现「记录层采样自身」的循环（该循环是 v1.0.0 冷启动 SIGSEGV 的根因）。
@Composable
fun BottomGlassNav(store: AppStore, backdrop: Backdrop?, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val modes = remember { listOf(AppStore.Mode.INFO, AppStore.Mode.BOARD) }
    val lastIndex = (modes.size - 1).toFloat()

    // 指示器位置（tab 索引单位 0f..1f）与按压/拖拽强度（0f..1f）。
    val indicator = remember {
        Animatable(store.mode.ordinal.toFloat().coerceIn(0f, lastIndex))
    }
    val press = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    val indicatorSpring = remember {
        spring<Float>(dampingRatio = 0.72f, stiffness = 380f, visibilityThreshold = 0.001f)
    }
    val pressSpring = remember {
        spring<Float>(dampingRatio = 0.62f, stiffness = 520f, visibilityThreshold = 0.001f)
    }

    // 外部切换（点击 tab / 程序调用）：指示器用弹簧连续滑向目标 tab（连续值，不硬切）。
    // 若松手时已经启动了带初速度的吸附动画（targetValue 已指向同一目标），就不再重复启动。
    LaunchedEffect(store.mode) {
        val target = store.mode.ordinal.toFloat().coerceIn(0f, lastIndex)
        if (!isDragging && indicator.targetValue != target) {
            indicator.animateTo(target, indicatorSpring)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .height(64.dp)
    ) {
        val tabWidth = ((maxWidth - 8.dp) / 2).coerceAtLeast(1.dp)
        val tabWidthPx = with(density) { tabWidth.toPx() }.coerceAtLeast(1f)

        // 高光角度随移动速度/方向偏转（绘制阶段读取，不触发重组）。
        val highlightAngleOffset: () -> Float = {
            val velocity = if (isDragging) dragVelocity else indicator.velocity
            val normalized = if (velocity.isFinite()) (velocity / 10f).coerceIn(-1f, 1f) else 0f
            18f * normalized
        }

        LiquidGlassSurface(
            backdrop = backdrop,
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(50),
            tone = GlassTone.NEUTRAL,
            contentPadding = PaddingValues(4.dp),
            boost = { press.value },
            highlightAngleOffset = highlightAngleOffset
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(tabWidthPx, modes.size) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startX = down.position.x
                            var dragging = false
                            var lastX = startX
                            var lastUptime = down.uptimeMillis
                            dragVelocity = 0f
                            scope.launch { press.animateTo(1f, pressSpring) }
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    val dx = change.position.x - lastX
                                    val dt = change.uptimeMillis - lastUptime
                                    lastX = change.position.x
                                    lastUptime = change.uptimeMillis
                                    if (!dragging && abs(change.position.x - startX) > viewConfiguration.touchSlop) {
                                        dragging = true
                                        isDragging = true
                                    }
                                    if (dragging) {
                                        change.consume()
                                        val next = (indicator.value + dx / tabWidthPx).coerceIn(0f, lastIndex)
                                        scope.launch { indicator.snapTo(next) }
                                        if (dt > 0L) {
                                            val rawVelocity = (dx / dt) * 1000f / tabWidthPx
                                            if (rawVelocity.isFinite()) {
                                                // 简单指数平滑，避免单帧抖动导致果冻形变抖动。
                                                dragVelocity += (rawVelocity - dragVelocity) * 0.35f
                                            }
                                        }
                                    }
                                }
                            } finally {
                                val releaseVelocity = dragVelocity
                                dragVelocity = 0f
                                scope.launch { press.animateTo(0f, pressSpring) }
                                if (dragging) {
                                    // 位置 + 速度投影后取最近 tab，松手吸附切换；把手势末速度交给弹簧以延续果冻形变。
                                    val projected = indicator.value +
                                        (releaseVelocity * 0.05f).coerceIn(-0.35f, 0.35f)
                                    val target = projected.roundToInt().coerceIn(0, modes.size - 1)
                                    val targetMode = modes[target]
                                    isDragging = false
                                    scope.launch {
                                        indicator.animateTo(
                                            targetValue = target.toFloat(),
                                            animationSpec = indicatorSpring,
                                            initialVelocity = (releaseVelocity * 0.5f).coerceIn(-12f, 12f)
                                        )
                                    }
                                    if (targetMode != store.mode) {
                                        store.switchMode(targetMode)
                                    }
                                }
                            }
                        }
                    }
            ) {
                NavIndicator(
                    backdrop = backdrop,
                    width = tabWidth,
                    indicator = indicator,
                    press = press,
                    isDragging = { isDragging },
                    dragVelocity = { dragVelocity },
                    highlightAngleOffset = highlightAngleOffset,
                    modifier = Modifier.fillMaxHeight()
                )
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NavTab(store, AppStore.Mode.INFO, Modifier.weight(1f))
                    NavTab(store, AppStore.Mode.BOARD, Modifier.weight(1f))
                }
            }
        }
    }
}

/// 悬浮液态玻璃指示器：连续位移 + 果冻拉伸形变 + 动态折射/高光/阴影/色散。
/// 仅在内容层 `layerBackdrop` 记录层之外绘制（它是底部导航栏的子节点，但不在记录层子树里）。
@Composable
private fun NavIndicator(
    backdrop: Backdrop?,
    width: androidx.compose.ui.unit.Dp,
    indicator: Animatable<Float, AnimationVector1D>,
    press: Animatable<Float, AnimationVector1D>,
    isDragging: () -> Boolean,
    dragVelocity: () -> Float,
    highlightAngleOffset: () -> Float,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val widthPx = with(density) { width.toPx() }.coerceAtLeast(1f)
    val shape = RoundedCornerShape(50)
    val dark = p.isDark
    val sample = backdrop != null && canSampleBackdrop()

    // 位移放在外层 graphicsLayer（Backdrop 用节点坐标对齐采样内容），缩放/果冻放在 drawBackdrop 的 layerBlock 中，
    // 与官方 LiquidBottomTabs 指示器的做法一致，保证折射内容在移动/形变时仍正确对齐屏幕坐标。
    val translationBlock: GraphicsLayerScope.() -> Unit = {
        val value = indicator.value
        translationX = (if (value.isFinite()) value.coerceIn(0f, 1f) else 0f) * widthPx
    }
    val deformBlock: GraphicsLayerScope.() -> Unit = {
        val progress = sanitizeProgress(press.value)
        val velocity = if (isDragging()) dragVelocity() else indicator.velocity
        val v = if (velocity.isFinite()) (velocity / 10f).coerceIn(-1f, 1f) else 0f
        val stretch = (v * 0.60f).coerceIn(-0.14f, 0.14f)
        val squash = (v * 0.22f).coerceIn(-0.06f, 0.06f)
        val baseScale = 1f + 0.05f * progress
        transformOrigin = TransformOrigin(0.5f, 0.5f)
        scaleX = if (stretch.isFinite()) baseScale / (1f - stretch) else baseScale
        scaleY = if (squash.isFinite()) baseScale * (1f - squash) else baseScale
    }

    val samplingBackdrop = if (sample) backdrop else null
    val indicatorModifier = if (samplingBackdrop != null) {
        Modifier
            .graphicsLayer(translationBlock)
            .drawBackdrop(
                backdrop = samplingBackdrop,
                shape = { shape },
                effects = {
                    val progress = sanitizeProgress(press.value)
                    val heightPx = safeDpPx(10f + 6f * progress, this, fallbackDp = 10f, maxDp = 32f)
                    val amountPx = safeDpPx(14f + 10f * progress, this, fallbackDp = 14f, maxDp = 40f)
                    val blurPx = safeDpPx(4f + 4f * progress, this, fallbackDp = 4f, maxDp = 24f)
                    vibrancy()
                    blur(blurPx)
                    lens(heightPx, amountPx, chromaticAberration = true)
                },
                highlight = {
                    val progress = sanitizeProgress(press.value)
                    val angle = (45f + highlightAngleOffset()).let { if (it.isFinite()) it.coerceIn(0f, 360f) else 45f }
                    Highlight(
                        width = 0.9.dp,
                        blurRadius = 0.45.dp,
                        alpha = (0.58f + 0.38f * progress).coerceIn(0f, 1f),
                        style = HighlightStyle.Default(angle = angle, falloff = 1f)
                    )
                },
                shadow = {
                    val progress = sanitizeProgress(press.value)
                    Shadow(
                        radius = (6f + 6f * progress).dp,
                        alpha = ((if (dark) 0.34f else 0.12f) + (if (dark) 0.24f else 0.10f) * progress)
                            .coerceIn(0f, 1f)
                    )
                },
                innerShadow = {
                    val progress = sanitizeProgress(press.value)
                    InnerShadow(radius = 8.dp * progress, alpha = 0.30f * progress)
                },
                layerBlock = deformBlock,
                onDrawSurface = {
                    val progress = sanitizeProgress(press.value)
                    drawRect(if (dark) p.glassSurface.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.36f))
                    drawRect(
                        p.gold.copy(
                            alpha = if (dark) 0.22f + 0.12f * progress else 0.15f + 0.09f * progress
                        )
                    )
                    drawRect(Color.White.copy(alpha = (if (dark) 0.05f else 0.18f) * (0.25f + 0.75f * progress)))
                }
            )
    } else {
        // API 26–32 / 安全模式：磨砂指示器，保留位移、果冻形变与按压高光。
        Modifier
            .graphicsLayer {
                translationBlock()
                deformBlock()
            }
            .clip(shape)
            .background(
                if (dark) p.gold.copy(alpha = 0.20f) else p.gold.copy(alpha = 0.14f),
                shape
            )
            .drawBehind {
                val progress = sanitizeProgress(press.value)
                val overlay = (if (dark) 0.06f else 0.20f) * progress
                if (overlay > 0.001f) drawRect(Color.White.copy(alpha = overlay))
            }
            .border(
                1.2.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) 0.32f else 0.85f),
                        p.gold.copy(alpha = 0.72f)
                    )
                ),
                shape
            )
    }

    Box(
        modifier = modifier
            .width(width)
            .then(indicatorModifier)
    )
}

@Composable
private fun RowScope.NavTab(store: AppStore, mode: AppStore.Mode, modifier: Modifier) {
    val p = LocalPalette.current
    val selected = store.mode == mode
    val interaction = remember { MutableInteractionSource() }
    val tabPressScale = rememberPressScale(interaction, pressedScale = 0.92f)
    val active by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "navTabActive"
    )
    val tint by animateColorAsState(
        targetValue = if (selected) p.goldSoft else p.textSecondary,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 320f),
        label = "navTabTint"
    )
    val shape = RoundedCornerShape(50)
    val tabScale = tabPressScale * (0.96f + 0.04f * active)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = tabScale
                scaleY = tabScale
            }
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = { store.switchMode(mode) }
            )
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GlyphIcon(
            glyph = if (mode == AppStore.Mode.INFO) Glyph.LIST else Glyph.SPLIT,
            tint = tint,
            iconSize = 20.dp
        )
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = mode.tabTitle,
            style = TextStyle(
                color = tint,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        )
    }
}
