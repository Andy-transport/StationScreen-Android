package com.andy.stationscreen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.delay

/// 全国车站搜索选择器：支持站名、拼音、缩写、电报码与车站 id。
@Composable
fun StationPickerScreen(store: AppStore) {
    BackHandler { store.showPicker = false }
    val p = LocalPalette.current
    var query by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val backdrop = rememberLayerBackdrop()

    LaunchedEffect(Unit) {
        delay(150)
        runCatching { focusRequester.requestFocus() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .layerBackdrop(backdrop)
            .background(p.background)
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText(
                    "全国车站",
                    style = textStyle(p.textPrimary, 18, FontWeight.Bold),
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    backdrop = backdrop,
                    onClick = { store.showPicker = false },
                    tone = GlassTone.SELECTED
                ) {
                    BasicText("关闭", style = textStyle(p.goldSoft, 13, FontWeight.SemiBold))
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassSurface(
                    backdrop = backdrop,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    tone = GlassTone.NEUTRAL,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlyphIcon(Glyph.SEARCH, p.textMuted, 15.dp)
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.weight(1f).focusRequester(focusRequester),
                            textStyle = TextStyle(color = p.textPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(p.gold),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (query.isEmpty()) {
                                        BasicText(
                                            "搜索站名 / 拼音 / 缩写 / 电报码 / 车站 id",
                                            style = TextStyle(color = p.textMuted, fontSize = 14.sp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                        if (query.isNotEmpty()) {
                            GlassSurface(
                                backdrop = backdrop,
                                modifier = Modifier.size(26.dp),
                                shape = RoundedCornerShape(50),
                                tone = GlassTone.NEUTRAL,
                                onClick = { query = "" }
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    GlyphIcon(Glyph.CLOSE, p.goldSoft, 12.dp)
                                }
                            }
                        }
                    }
                }
                BasicText(directorySummary(store), style = textStyle(p.textMuted, 11))
            }

            Spacer(Modifier.height(8.dp))

            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                QuickArea(store, backdrop)
            } else {
                ResultsArea(store, backdrop, store.searchStations(trimmed))
            }
        }
    }
}

private fun directorySummary(store: AppStore): String {
    if (store.directory.loading) return "正在读取全国车站目录…"
    val parts = mutableListOf<String>()
    parts.add("全国车站目录 ${store.directory.count} 站")
    parts.add(store.directory.sourceName)
    if (store.directory.fetchedAt.isNotEmpty()) {
        parts.add("快照 ${store.directory.fetchedAt.take(10)}")
    }
    parts.add("非官方站名快照")
    return parts.joinToString(" · ")
}

@Composable
private fun QuickArea(store: AppStore, backdrop: Backdrop) {
    val p = LocalPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionTitle("快捷车站")
        for (station in store.quickStations) {
            StationRow(store, station, backdrop)
        }
        BasicText(
            "输入站名、拼音、缩写（如 bjb）、电报码（如 VNP）或车站 id，搜索全国 ${store.directory.count} 站。列表最多显示 ${AppStore.STATION_SEARCH_LIMIT} 条结果。",
            style = textStyle(p.textMuted, 12),
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun ResultsArea(store: AppStore, backdrop: Backdrop, results: List<Station>) {
    val p = LocalPalette.current
    if (results.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GlyphIcon(Glyph.SEARCH, p.textMuted, 26.dp)
                BasicText("没有找到匹配的车站", style = textStyle(p.textSecondary, 14, FontWeight.SemiBold))
                BasicText("可试试站名汉字、全拼或电报码。", style = textStyle(p.textMuted, 12))
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(results) { station ->
                StationRow(store, station, backdrop)
            }
        }
    }
}

@Composable
private fun StationRow(store: AppStore, station: Station, backdrop: Backdrop) {
    val p = LocalPalette.current
    val current = station.id == store.selectedStationId
    GlassSurface(
        backdrop = backdrop,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        tone = if (current) GlassTone.SELECTED else GlassTone.NEUTRAL,
        onClick = {
            store.selectStation(station.id)
            store.showPicker = false
        },
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SealBox(
                text = (if (station.city.isEmpty()) station.name else station.city).take(1),
                size = 34.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(station.name, style = textStyle(p.textPrimary, 15, FontWeight.SemiBold))
                BasicText(
                    "${station.city} · ${station.code} · ${station.pinyin} · ${station.id}",
                    style = textStyle(p.textSecondary, 11, mono = true),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (current) {
                GlyphIcon(Glyph.CHECK, p.gold, 18.dp)
            }
        }
    }
}
