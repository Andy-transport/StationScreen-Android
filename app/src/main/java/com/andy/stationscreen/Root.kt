package com.andy.stationscreen

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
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
    val palette = ThemePalettes.resolve(store.theme, systemDark, store.selectedStationId)
    val isDark = palette.isDark
    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, store.fontScale) {
        Density(baseDensity.density, baseDensity.fontScale * store.fontScale)
    }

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

    // 离开组合时释放语音播放器与临时音频文件。
    DisposableEffect(Unit) {
        onDispose { store.voice.dispose() }
    }

    // 页面和玻璃胶囊共享同一个位置；只在完整吸附后更新业务模式（包括大屏翻页计时）。
    // 六个板块共享同一个 Pager：01 信息 / 02 大屏 / 03 时刻 / 04 位置 / 05 预警 / 设置。
    val modes = remember { AppStore.Mode.entries.toList() }
    val pager = rememberPagerState(initialPage = store.mode.ordinal) { modes.size }
    LaunchedEffect(pager) {
        snapshotFlow {
            if (!pager.isScrollInProgress && abs(pager.currentPageOffsetFraction) < 0.001f) {
                pager.settledPage
            } else null
        }.collect { page ->
            if (page != null && store.mode != modes[page]) store.switchMode(modes[page])
        }
    }
    // 设置页里点「前往 05 列车预警」等快捷跳转：由 Pager 消费待切页请求。
    LaunchedEffect(store.pendingTab) {
        val target = store.pendingTab ?: return@LaunchedEffect
        val idx = modes.indexOf(target)
        if (idx >= 0) {
            if (store.reduceMotion) pager.scrollToPage(idx) else pager.animateScrollToPage(idx)
        }
        store.clearPendingTab()
    }

    CompositionLocalProvider(LocalPalette provides palette, LocalDensity provides scaledDensity) {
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
                // 原生水平 Pager：手势中两页直接跟手，不再等松手后另播一次整屏动画。
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1,
                    userScrollEnabled = !showIntro && !store.showPicker,
                    flingBehavior = PagerDefaults.flingBehavior(
                        state = pager,
                        snapPositionalThreshold = 0.42f,
                        snapAnimationSpec = if (store.reduceMotion) snap() else spring(dampingRatio = 0.92f, stiffness = 420f)
                    ),
                    key = { modes[it] }
                ) { page ->
                    when (modes[page]) {
                        AppStore.Mode.INFO -> StationInfoScreen(store)
                        AppStore.Mode.BOARD -> ShowBoardScreen(store)
                        AppStore.Mode.TIMETABLE -> TimetableScreen(store)
                        AppStore.Mode.POSITION -> PositionScreen(store)
                        AppStore.Mode.ALERTS -> AlertScreen(store)
                        AppStore.Mode.SETTINGS -> SettingsScreen(store, overlay = false)
                    }
                }
            }

            // 底部悬浮液态玻璃导航栏：位于记录层外的兄弟节点，采样内容层 backdrop 绘制毛玻璃 + 折射。
            BottomGlassNav(
                pager = pager,
                backdrop = if (sampleBackdrop) backdrop else null,
                reduceMotion = store.reduceMotion,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            )

            if (store.showPicker) {
                StationPickerScreen(store)
            }

            // 01 车站信息：点车次打开「播报试听」底部弹窗。
            VoiceDialogHost(store)

            // 片头永远在最上层，淡出后露出已在后台加载好的主界面。
            if (showIntro) {
                IntroScreen(
                    onFinished = { showIntro = false },
                    reduceMotion = store.reduceMotion,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

// MARK: - 顶部栏

@Composable
fun AppTopBar(
    store: AppStore,
    modeOverride: AppStore.Mode? = null,
    showStationSwitch: Boolean = true,
    showClock: Boolean = true
) {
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
        if (store.theme == ThemeOption.NEWYEAR && store.newYearBarEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(7.dp))
                    .background(ThemePalettes.newYearBarBrush())
                    .padding(vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    "新年快乐 · 2027 万事顺遂 · 一路平安",
                    style = textStyle(Color(0xFFFFF3D6), 10, FontWeight.SemiBold, letterSpacing = 1.2f)
                )
            }
        }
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
            if (showClock) {
                Column(horizontalAlignment = Alignment.End) {
                    // 时钟读数下沉到独立最小 Composable：每秒走时只重组这一行，不再带动整个顶栏/列表。
                    NowDateText(store, style = textStyle(p.textSecondary, 11))
                    NowClockText(store, style = textStyle(p.gold, 22, FontWeight.SemiBold, mono = true))
                    BasicText("北京时间 · 真实走时", style = textStyle(p.textMuted, 9))
                }
            }
            GlassSurface(
                modifier = Modifier.size(38.dp),
                shape = CircleShape,
                tone = GlassTone.NEUTRAL,
                onClick = { store.requestTab(AppStore.Mode.SETTINGS) }
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    GlyphIcon(Glyph.GEAR, p.goldSoft, 18.dp)
                }
            }
        }
        if (showStationSwitch) StationSwitchBar(store)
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

/// 底栏与原生 Pager 同源：页面滑动、点击 Tab、拖动胶囊都驱动同一个位置。
/// 仍只对内容层做一次固定折射采样；记录层内不允许 drawBackdrop。
private data class NavPagerDrag(val deltas: Channel<Float>, val job: Job)

private fun pagerProgress(pager: PagerState): Float =
    (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, (pager.pageCount - 1).toFloat())

@Composable
private fun BottomGlassNav(pager: PagerState, backdrop: Backdrop?, reduceMotion: Boolean, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val modes = remember { AppStore.Mode.entries.toList() }
    val press = remember { Animatable(0f) }
    var dragSession by remember { mutableStateOf<NavPagerDrag?>(null) }
    val pressSpring = remember {
        spring<Float>(dampingRatio = 0.82f, stiffness = 560f, visibilityThreshold = 0.001f)
    }
    val settleSpring = remember { spring<Float>(dampingRatio = 0.92f, stiffness = 420f) }

    // 拖动中途离开组合（进设置/片头覆盖等）时关闭通道并取消滚动协程，避免悬空协程泄漏。
    DisposableEffect(Unit) {
        onDispose {
            dragSession?.deltas?.close()
            dragSession?.job?.cancel()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .height(64.dp)
    ) {
        val tabWidth = ((maxWidth - 8.dp) / modes.size).coerceAtLeast(1.dp)
        val tabWidthPx = with(density) { tabWidth.toPx() }.coerceAtLeast(1f)
        val dragState = rememberDraggableState { delta ->
            if (delta.isFinite()) dragSession?.deltas?.trySend(delta)
        }

        LiquidGlassSurface(
            backdrop = backdrop,
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(50),
            tone = GlassTone.NEUTRAL,
            contentPadding = PaddingValues(4.dp),
            pressScale = 1f,
            boost = { press.value },
            lensHeight = 14.dp,
            lensAmount = 22.dp,
            blurRadius = 3.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Horizontal,
                        onDragStarted = {
                            dragSession?.let { old ->
                                old.deltas.close()
                                old.job.cancel()
                            }
                            val deltas = Channel<Float>(Channel.UNLIMITED)
                            // 整个手势共用一个受 Pager 滚动互斥锁保护的协程；
                            // 不为每个触摸事件启动协程或重建 RenderEffect。
                            val job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                pager.scroll(MutatePriority.UserInput) {
                                    for (delta in deltas) {
                                        val pagePx = pager.layoutInfo.pageSize.coerceAtLeast(1)
                                        scrollBy(delta / tabWidthPx * pagePx)
                                    }
                                }
                            }
                            dragSession = NavPagerDrag(deltas, job)
                            scope.launch { press.animateTo(1f, pressSpring) }
                        },
                        onDragStopped = { velocity ->
                            val session = dragSession
                            if (session != null) {
                                session.deltas.close()
                                session.job.join()
                                if (dragSession === session) {
                                    dragSession = null
                                    scope.launch { press.animateTo(0f, pressSpring) }
                                    val v = if (velocity.isFinite()) velocity / tabWidthPx else 0f
                                    val target = (pagerProgress(pager) + (v * 0.075f).coerceIn(-0.28f, 0.28f))
                                        .roundToInt().coerceIn(0, modes.lastIndex)
                                    // 从当前实际位置连续吸附，不重新启动独立的指示器动画。
                                    pager.animateScrollToPage(target, animationSpec = settleSpring)
                                }
                            }
                        }
                    )
            ) {
                NavIndicator(
                    width = tabWidth,
                    pageCount = modes.size,
                    progress = { pagerProgress(pager) },
                    pressProgress = { press.value },
                    modifier = Modifier.fillMaxHeight()
                )
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    modes.forEachIndexed { page, mode ->
                        NavTab(
                            mode = mode,
                            selected = pager.currentPage == page,
                            reduceMotion = reduceMotion,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                scope.launch {
                                    if (reduceMotion) pager.scrollToPage(page)
                                    else pager.animateScrollToPage(
                                        page,
                                        animationSpec = tween(280, easing = FastOutSlowInEasing)
                                    )
                                }
                            }
                        )
                    }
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
    pageCount: Int,
    progress: () -> Float,
    pressProgress: () -> Float,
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
                Color.White.copy(alpha = if (dark) 0.58f else 0.98f),
                p.gold.copy(alpha = if (dark) 0.42f else 0.60f)
            )
        )
    }
    // 顶部白亮内高光：从顶边亮白向下柔和淡出，纯零采样（只在 drawBehind 硬件层描边）。
    val topSheenBrush = remember(dark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (dark) 0.62f else 0.96f),
            0.42f to Color.White.copy(alpha = if (dark) 0.12f else 0.28f),
            1f to Color.Transparent
        )
    }

    // 位置直接来自 Pager；仅在图层读取连续状态，避免每帧重组。
    val maxPos = (pageCount - 1).coerceAtLeast(1).toFloat()
    val layerBlock: GraphicsLayerScope.() -> Unit = {
        val position = progress().let { if (it.isFinite()) it.coerceIn(0f, maxPos) else 0f }
        translationX = position * widthPx
        val pressed = sanitizeProgress(pressProgress())
        val frac = position - kotlin.math.floor(position)
        val between = 4f * frac * (1f - frac)
        transformOrigin = TransformOrigin(0.5f, 0.5f)
        scaleX = 1f + 0.045f * between + 0.02f * pressed
        scaleY = 1f - 0.035f * between + 0.02f * pressed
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
                val progress = sanitizeProgress(pressProgress())
                val overlay = (if (dark) 0.07f else 0.18f) * progress
                if (overlay > 0.001f) drawRect(Color.White.copy(alpha = overlay))
                // 顶部高光细描边 + 顶部白亮内高光 + 内圈柔光：轻玻璃质感，无需采样。
                strokeGlassShape(shape = shape, brush = rimBrush, width = 1.1.dp.toPx())
                strokeGlassShape(
                    shape = shape,
                    brush = topSheenBrush,
                    width = 1.0.dp.toPx(),
                    inset = 1.0.dp.toPx()
                )
                strokeGlassShape(
                    shape = shape,
                    brush = SolidColor(Color.White.copy(alpha = if (dark) 0.14f else 0.60f)),
                    width = 0.6.dp.toPx(),
                    inset = 2.0.dp.toPx()
                )
            }
    )
}

@Composable
private fun RowScope.NavTab(mode: AppStore.Mode, selected: Boolean, reduceMotion: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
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
                onClick = onClick
            )
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GlyphIcon(
            glyph = when (mode) {
                AppStore.Mode.INFO -> Glyph.LIST
                AppStore.Mode.BOARD -> Glyph.SPLIT
                AppStore.Mode.TIMETABLE -> Glyph.CLOCK
                AppStore.Mode.POSITION -> Glyph.PIN
                AppStore.Mode.ALERTS -> Glyph.WARNING
                AppStore.Mode.SETTINGS -> Glyph.GEAR
            },
            tint = tint,
            iconSize = 18.dp
        )
        Spacer(Modifier.height(1.dp))
        BasicText(
            text = mode.tabTitle,
            style = TextStyle(
                color = tint,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
    }
}
