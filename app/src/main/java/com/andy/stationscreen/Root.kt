package com.andy.stationscreen

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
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
import kotlinx.coroutines.CoroutineStart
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
                // 01 车站信息 ↔ 02 车站大屏：轻量交叉淡入淡出 + 6% 水平位移（无缩放、无尺寸动画），
                // 缩短到 180/130ms，切换瞬间响应、尽量少拖动整屏 backdrop 重录。
                AnimatedContent(
                    targetState = store.mode,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        val enterFade = tween<Float>(durationMillis = 180, easing = FastOutSlowInEasing)
                        val exitFade = tween<Float>(durationMillis = 130, easing = FastOutSlowInEasing)
                        val slideSpec = tween<IntOffset>(durationMillis = 190, easing = FastOutSlowInEasing)
                        (
                            fadeIn(animationSpec = enterFade, initialAlpha = 0.25f) +
                                slideInHorizontally(animationSpec = slideSpec) { fullWidth -> direction * (fullWidth / 16) }
                            ) togetherWith (
                            fadeOut(animationSpec = exitFade, targetAlpha = 0f) +
                                slideOutHorizontally(animationSpec = slideSpec) { fullWidth -> -direction * (fullWidth / 24) }
                            )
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
                // 时钟读数下沉到独立最小 Composable：每秒走时只重组这一行，不再带动整个顶栏/列表。
                NowDateText(store, style = textStyle(p.textSecondary, 11))
                NowClockText(store, style = textStyle(p.gold, 22, FontWeight.SemiBold, mono = true))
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
/// - 外层胶囊只做 **1 次** 轻量固定折射：vibrancy + blur(6dp) + lens(10dp, 14dp, 单次采样) + 高光 + 双层细描边；
///   半径是固定常量，按压/拖动途中不改任何 RenderEffect 参数，避免逐帧重建模糊核 / AGSL shader；
/// - 选中指示器是 **零采样** 轻玻璃高光胶囊（半透明暖金/白渐变 + 顶部高光细描边 + 轻投影），
///   只走 graphicsLayer 的 translationX / scaleX / scaleY 硬件图层合成，120fps 滑动不产生任何采样开销；
/// - 支持在底栏上水平拖动跟手移动指示器（直接 `snapTo`，无调度延迟），松手按位置 + 速度投影吸附到最近 tab，
///   弹簧干脆利落（高刚度、较高阻尼、几乎不过冲）。
///
/// ⚠️ 层级红线：底栏整体位于内容层 `layerBackdrop` 记录层**之外**（兄弟节点）；指示器已不再采样 backdrop。
/// 内容层子树内没有任何 drawBackdrop，因此不会出现「记录层采样自身」的循环（该循环是 v1.0.0 冷启动 SIGSEGV 的根因）。
@Composable
fun BottomGlassNav(store: AppStore, backdrop: Backdrop?, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val modes = remember { listOf(AppStore.Mode.INFO, AppStore.Mode.BOARD) }
    val lastIndex = (modes.size - 1).toFloat()

    // 指示器位置（tab 索引单位 0f..1f）与按压强度（0f..1f）。
    val indicator = remember {
        Animatable(store.mode.ordinal.toFloat().coerceIn(0f, lastIndex))
    }
    val press = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    // 干脆利落的跟手弹簧：高刚度 + 较高阻尼，几乎不过冲，松手立刻到位。
    val indicatorSpring = remember {
        spring<Float>(dampingRatio = 0.88f, stiffness = 620f, visibilityThreshold = 0.002f)
    }
    val pressSpring = remember {
        spring<Float>(dampingRatio = 0.70f, stiffness = 640f, visibilityThreshold = 0.001f)
    }

    // 外部切换（点击 tab / 程序调用）：指示器连续滑向目标 tab。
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

        LiquidGlassSurface(
            backdrop = backdrop,
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(50),
            tone = GlassTone.NEUTRAL,
            contentPadding = PaddingValues(4.dp),
            pressScale = 1f,
            boost = { press.value },
            lensHeight = 10.dp,
            lensAmount = 14.dp,
            blurRadius = 6.dp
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
                                        // 直接挂起 snapTo：不经 Coroutine 调度，跟手无额外一帧延迟。
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) { indicator.snapTo(next) }
                                        if (dt > 0L) {
                                            val rawVelocity = (dx / dt) * 1000f / tabWidthPx
                                            if (rawVelocity.isFinite()) {
                                                dragVelocity += (rawVelocity - dragVelocity) * 0.45f
                                            } else {
                                                dragVelocity = 0f
                                            }
                                        }
                                    }
                                }
                            } finally {
                                val releaseVelocity = dragVelocity
                                dragVelocity = 0f
                                scope.launch { press.animateTo(0f, pressSpring) }
                                if (dragging) {
                                    // 位置 + 速度投影后取最近 tab，松手吸附切换。
                                    val projected = indicator.value +
                                        (releaseVelocity * 0.04f).coerceIn(-0.30f, 0.30f)
                                    val target = projected.roundToInt().coerceIn(0, modes.size - 1)
                                    val targetMode = modes[target]
                                    isDragging = false
                                    scope.launch {
                                        indicator.animateTo(
                                            targetValue = target.toFloat(),
                                            animationSpec = indicatorSpring,
                                            initialVelocity = (releaseVelocity * 0.45f).coerceIn(-10f, 10f)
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
                    width = tabWidth,
                    indicator = indicator,
                    press = press,
                    isDragging = { isDragging },
                    dragVelocity = { dragVelocity },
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

/// 零采样滑动指示器：纯半透明暖金 / 白渐变胶囊 + 顶部高光细描边 + 轻投影。
/// 只用 graphicsLayer 的 translationX / scaleX / scaleY 做硬件合成动画，不对 backdrop 做任何 blur / lens 采样。
@Composable
private fun NavIndicator(
    width: Dp,
    indicator: Animatable<Float, AnimationVector1D>,
    press: Animatable<Float, AnimationVector1D>,
    isDragging: () -> Boolean,
    dragVelocity: () -> Float,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val widthPx = with(density) { width.toPx() }.coerceAtLeast(1f)
    val shape = RoundedCornerShape(50)
    val dark = p.isDark

    val fillBrush = remember(dark, p.gold) {
        if (dark) {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.14f),
                    p.gold.copy(alpha = 0.26f)
                )
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.86f),
                    p.gold.copy(alpha = 0.30f)
                )
            )
        }
    }
    val rimBrush = remember(dark, p.gold) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (dark) 0.46f else 0.95f),
                p.gold.copy(alpha = if (dark) 0.42f else 0.60f)
            )
        )
    }

    // 位移 + 速度果冻拉伸全部写在图层块里（只读状态，不触发重组）。
    val layerBlock: GraphicsLayerScope.() -> Unit = {
        val value = indicator.value
        translationX = (if (value.isFinite()) value.coerceIn(0f, 1f) else 0f) * widthPx
        val progress = sanitizeProgress(press.value)
        val rawVelocity = if (isDragging()) dragVelocity() else indicator.velocity
        val v = if (rawVelocity.isFinite()) (rawVelocity / 14f).coerceIn(-1f, 1f) else 0f
        val stretch = (v * 0.12f).coerceIn(-0.05f, 0.05f)
        val squash = (v * 0.18f).coerceIn(-0.04f, 0.04f)
        val base = 1f + 0.03f * progress
        transformOrigin = TransformOrigin(0.5f, 0.5f)
        scaleX = base * (1f + stretch)
        scaleY = base * (1f - squash)
    }

    Box(
        modifier = modifier
            .width(width)
            .graphicsLayer(layerBlock)
            .shadow(
                elevation = 5.dp,
                shape = shape,
                clip = false,
                ambientColor = if (dark) Color.Black else p.shadow,
                spotColor = if (dark) Color.Black else p.shadow
            )
            .clip(shape)
            .drawBehind {
                drawRect(fillBrush)
                val progress = sanitizeProgress(press.value)
                val overlay = (if (dark) 0.07f else 0.18f) * progress
                if (overlay > 0.001f) drawRect(Color.White.copy(alpha = overlay))
                // 顶部高光细描边 + 内圈柔光：轻玻璃质感，无需采样。
                strokeGlassShape(shape = shape, brush = rimBrush, width = 1.1.dp.toPx())
                strokeGlassShape(
                    shape = shape,
                    brush = SolidColor(Color.White.copy(alpha = if (dark) 0.10f else 0.55f)),
                    width = 0.6.dp.toPx(),
                    inset = 1.6.dp.toPx()
                )
            }
    )
}

@Composable
private fun RowScope.NavTab(store: AppStore, mode: AppStore.Mode, modifier: Modifier) {
    val p = LocalPalette.current
    val selected = store.mode == mode
    val interaction = remember { MutableInteractionSource() }
    val tabPressScale = rememberPressScale(interaction, pressedScale = 0.92f)
    val active = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 480f),
        label = "navTabActive"
    )
    val tint by animateColorAsState(
        targetValue = if (selected) p.goldSoft else p.textSecondary,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
        label = "navTabTint"
    )
    val shape = RoundedCornerShape(50)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                // 只在图层里读弹簧状态：按压缩放 / 选中微放大逐帧变化不触发重组。
                val press = tabPressScale.value
                val a = active.value
                val s = press * (0.97f + 0.03f * a)
                val safe = if (s.isFinite()) s else 1f
                scaleX = safe
                scaleY = safe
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
