package com.andy.stationscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/// 03 运行时刻：全国铁路运行图（v1.0.7 起）。
/// - 数据就绪：原生 Canvas 画全国运行图（路路通离线包 rail_data.js，原生 HTTP 下载 + 本地缓存）。
/// - 未就绪 / 加载失败：上方显示加载或错误提示，下方优雅回退到 v1.0.6 的本地演示运行图（LocalDemo）。
/// 本板块自带独立虚拟时钟，不关联 01/02/04。
@Composable
fun TimetableScreen(store: AppStore) {
    val p = LocalPalette.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val railData = store.railData

    LaunchedEffect(Unit) { store.railEnsureLoaded() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = BottomNavContentClearance + navBottom),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            AppTopBar(store, AppStore.Mode.TIMETABLE, showStationSwitch = false, showClock = false)
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
        }

        TimetableClockBar(store)

        if (railData != null) {
            RailTimetableBody(store, railData)
        } else {
            RailUnavailableNotice(store)
            LegacyDemoTimetableBody(store)
        }
    }
}

/// 只订阅 `store.timetableNowMs` 的虚拟时钟控制条宿主：每秒走时仅重组这一小块。
@Composable
private fun TimetableClockBar(store: AppStore) {
    DemoClockBar(AppStore.DemoKind.TIMETABLE, store, store.timetable, store.timetableNowMs)
}

@Composable
private fun RailUnavailableNotice(store: AppStore) {
    val p = LocalPalette.current
    val loading = store.railLoading
    val error = store.railError
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (loading) {
                    RingSpinner(p.gold, 18.dp, 2.dp)
                } else {
                    GlyphIcon(Glyph.WARNING, p.demoOrange(), 18.dp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(
                        if (loading) "正在加载全国运行图…" else "运行图数据加载失败",
                        style = textStyle(p.textPrimary, 14, FontWeight.SemiBold)
                    )
                    BasicText(
                        if (loading) "首次进入时载入离线线路包（约 3.4 MB），之后按线路切换。加载完成前先显示本地演示数据。"
                        else "离线包 site/rail_data.js 未能载入（$error）；不影响其它板块。下方暂用本地演示数据。",
                        style = textStyle(p.textSecondary, 11)
                    )
                }
                if (!loading) {
                    GlassButton(onClick = { store.railRefresh() }, tone = GlassTone.SELECTED) {
                        BasicText("重试加载", style = textStyle(p.goldSoft, 12, FontWeight.SemiBold))
                    }
                }
            }
            if (loading) {
                val bytes = store.railProgressBytes
                val total = store.railProgressTotal
                if (bytes > 0L) {
                    val text = if (total > 0L) {
                        val pct = (bytes * 100 / total).coerceIn(0, 100)
                        "下载中 $pct% · ${RailDataFormat.sizeText(bytes)} / ${RailDataFormat.sizeText(total)}"
                    } else {
                        "下载中 · ${RailDataFormat.sizeText(bytes)}"
                    }
                    BasicText(text, style = textStyle(p.gold, 11, FontWeight.Medium, mono = true))
                }
            }
        }
    }
}
