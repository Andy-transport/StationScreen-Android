package com.andy.stationscreen

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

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
                when (store.mode) {
                    AppStore.Mode.INFO -> StationInfoScreen(store)
                    AppStore.Mode.BOARD -> ShowBoardScreen(store)
                }
            }

            // 底部悬浮液态玻璃导航栏：位于记录层外的兄弟节点，是全应用唯一采样 backdrop 的控件。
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
fun AppTopBar(store: AppStore) {
    val p = LocalPalette.current
    val mode = store.mode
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

@Composable
fun BottomGlassNav(store: AppStore, backdrop: Backdrop?, modifier: Modifier = Modifier) {
    LiquidGlassSurface(
        backdrop = backdrop,
        modifier = modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .height(64.dp),
        shape = RoundedCornerShape(50),
        tone = GlassTone.NEUTRAL,
        contentPadding = PaddingValues(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavTab(store, AppStore.Mode.INFO, Modifier.weight(1f))
            NavTab(store, AppStore.Mode.BOARD, Modifier.weight(1f))
        }
    }
}

@Composable
private fun RowScope.NavTab(store: AppStore, mode: AppStore.Mode, modifier: Modifier) {
    val p = LocalPalette.current
    val selected = store.mode == mode
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 650f),
        label = "navTabScale"
    )
    val shape = RoundedCornerShape(50)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (selected) p.gold.copy(alpha = if (p.isDark) 0.22f else 0.16f) else Color.Transparent)
            .then(
                if (selected) Modifier.border(1.dp, p.gold.copy(alpha = 0.42f), shape)
                else Modifier
            )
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
            tint = if (selected) p.goldSoft else p.textSecondary,
            iconSize = 20.dp
        )
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = mode.tabTitle,
            style = TextStyle(
                color = if (selected) p.goldSoft else p.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        )
    }
}
