package com.andy.stationscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/// 01 车站信息：实时车次列表 + 搜索 + 筛选。
@Composable
fun StationInfoScreen(store: AppStore) {
    val p = LocalPalette.current
    val slot = store.currentSlot
    val payload = slot.payload
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 筛选结果放进 derivedStateOf：按分钟变化的“隐藏已发/已到”状态或筛选结果未变时，
    // 每秒走时不会重组整个列表；只有结果列表真的变了才刷新。
    val rows by remember(payload) {
        derivedStateOf {
            if (payload == null) emptyList() else store.filteredTrains(payload)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = BottomNavContentClearance + navBottom),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header") {
            Column {
                AppTopBar(store, AppStore.Mode.INFO)
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
            }
        }
        item(key = "bureau") { BureauPickerCard(store) }
        item(key = "source") {
            SourceCard(store, slot)
        }
        item(key = "identity") { StationIdentityCard(store) }
        item(key = "voice") { VoicePanelCard(store) }

        if (payload != null) {
            item(key = "stats") { StatsStrip(store, payload, rows.size) }
            item(key = "filters") { InfoFilterBar(store) }
            if (rows.isEmpty()) {
                item(key = "empty") {
                    val total = payload.counts?.total ?: payload.trains.size
                    InfoMessageCard(
                        title = if (total > 0) "没有符合当前筛选条件的车次。" else "接口当天返回 0 趟车次。",
                        detail = if (total > 0) "试试清空搜索词，或切回「全部」。" else "请稍后刷新，或切换其他车站查看。"
                    )
                }
            } else {
                items(rows) { train ->
                    TrainRowView(train = train, boardDate = payload.date, store = store)
                }
            }
        } else if (slot.loading) {
            item(key = "loading") {
                InfoMessageCard(
                    title = "正在读取 12306 车站大屏的当天全部车次…",
                    detail = "首次加载通常需要几秒钟，请稍候。"
                )
            }
        } else {
            item(key = "error") {
                InfoMessageCard(
                    title = "车次数据暂时不可用",
                    detail = if (slot.error.isEmpty()) "将自动重试，也可点击「立即刷新」。"
                    else "${slot.error}。将自动重试，也可点击「立即刷新」。",
                    isError = true,
                    retry = { store.refreshAction() }
                )
            }
        }

        item(key = "footnote") {
            BasicText(
                "车次来自 12306 微信小程序「车站大屏」接口的非官方代理；状态仅按计划时刻与北京时间本地推断，不代表官方检票、正晚点或实时运行状态；接口缺失字段显示「—」。",
                style = textStyle(p.textMuted, 11),
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
fun StationIdentityCard(store: AppStore) {
    val p = LocalPalette.current
    val station = store.currentStation
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SealBox(text = (if (station.city.isEmpty()) station.name else station.city).take(1))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText(station.full, style = textStyle(p.textPrimary, 21, FontWeight.Bold))
                BasicText(
                    "${station.en} · ${station.code} · ${station.bureau}",
                    style = textStyle(p.textSecondary, 11, FontWeight.Medium, mono = true),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                NowDateText(store, style = textStyle(p.textSecondary, 11))
                BasicText(station.id, style = textStyle(p.textMuted, 10, mono = true))
            }
        }
    }
}

@Composable
fun StatsStrip(store: AppStore, payload: TrainsResponse, shownCount: Int) {
    val p = LocalPalette.current
    val counts = store.resolvedCounts(payload)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatChip("全部", counts.total, strong = true)
        StatChip("始发", counts.originating)
        StatChip("终到", counts.terminating)
        StatChip("经停", counts.through)
        StatChip("有站台", counts.withPlatform)
        StatChip("缺站台", counts.missingPlatform, muted = true)
        StatChip("筛选后显示", shownCount, muted = true)
    }
}

@Composable
private fun StatChip(title: String, value: Int, strong: Boolean = false, muted: Boolean = false) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .then(
                if (p.isDark) Modifier
                else Modifier.shadow(4.dp, shape, clip = true, ambientColor = p.shadow, spotColor = p.shadow)
            )
            .clip(shape)
            .background(p.panel)
            .border(1.dp, if (strong) p.borderStrong else p.border, shape)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        BasicText(title, style = textStyle(if (muted) p.textMuted else p.textSecondary, 11))
        BasicText(
            value.toString(),
            style = textStyle(if (strong) p.gold else p.textPrimary, 13, FontWeight.SemiBold, mono = true)
        )
    }
}

@Composable
fun InfoFilterBar(store: AppStore) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassSurface(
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
                    value = store.infoQuery,
                    onValueChange = { store.infoQuery = it },
                    modifier = Modifier.weight(1f),
                    textStyle = TextStyle(color = p.textPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(p.gold),
                    singleLine = true,
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (store.infoQuery.isEmpty()) {
                                BasicText(
                                    "搜索车次 / 始发 / 终到 / 类型 / 站台",
                                    style = TextStyle(color = p.textMuted, fontSize = 14.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            inner()
                        }
                    }
                )
                if (store.infoQuery.isNotEmpty()) {
                    GlassSurface(
                        modifier = Modifier.widthIn(min = 26.dp).height(26.dp),
                        shape = RoundedCornerShape(50),
                        tone = GlassTone.NEUTRAL,
                        onClick = { store.infoQuery = "" }
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            GlyphIcon(Glyph.CLOSE, p.goldSoft, 12.dp)
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (scope in AppStore.Scope.entries) {
                FilterChip(
                    title = scope.title,
                    selected = store.infoScope == scope,
                    glyph = null,
                    onClick = { store.infoScope = scope }
                )
            }
            FilterChip(
                title = "隐藏已发 / 已到",
                selected = store.infoHidePast,
                glyph = if (store.infoHidePast) Glyph.CHECK else Glyph.CIRCLE,
                onClick = { store.infoHidePast = !store.infoHidePast }
            )
        }
    }
}

@Composable
fun FilterChip(
    title: String,
    selected: Boolean,
    glyph: Glyph?,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    GlassButton(
        onClick = onClick,
        tone = if (selected) GlassTone.SELECTED else GlassTone.NEUTRAL
    ) {
        if (glyph != null) {
            GlyphIcon(glyph, if (selected) p.goldSoft else p.textSecondary, 12.dp)
        }
        BasicText(
            title,
            style = textStyle(if (selected) p.goldSoft else p.textSecondary, 12, FontWeight.SemiBold)
        )
    }
}

private fun String.ifEmptyOrDash(): String = if (isEmpty()) "—" else this

/// 单条车次卡片：车次 + 类型 + 始发终到 + 到 / 开 / 站台 / 检票口 + 状态。
@Composable
fun TrainRowView(train: Train, boardDate: String, store: AppStore) {
    val p = LocalPalette.current
    val originText = (train.origin ?: "").ifEmptyOrDash()
    val destinationText = (train.destination ?: "").ifEmptyOrDash()
    val platformText = (train.platform ?: "").ifEmptyOrDash()
    val arriveText = (train.arrive ?: "").ifEmptyOrDash()
    val departText = (train.depart ?: "").ifEmptyOrDash()
    val interaction = remember { MutableInteractionSource() }

    Panel(
        modifier = Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            role = Role.Button,
            onClick = {
                store.voice.openDialog(train, store.currentSlot.payload, store.selectedStationId, store.nowMs)
            }
        ),
        padding = 11.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BasicText(train.trainNo, style = textStyle(p.gold, 16, FontWeight.SemiBold, mono = true))
                TypeBadge(train.type)
                ScopeTag(train)
                Spacer(Modifier.weight(1f))
                TrainStatusPill(train, boardDate, store)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                BasicText(
                    originText,
                    style = textStyle(p.textPrimary, 14, FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                GlyphIcon(Glyph.ARROW_RIGHT, p.textMuted, 12.dp)
                BasicText(
                    destinationText,
                    style = textStyle(p.textPrimary, 14, FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 330.dp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LabeledTime("到", arriveText)
                        LabeledTime("开", departText, nextDay = train.departsNextDay)
                        LabeledTime("站台", platformText)
                        LabeledTime("检票口", "—")
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LabeledTime("到", arriveText)
                            LabeledTime("开", departText, nextDay = train.departsNextDay)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LabeledTime("站台", platformText)
                            LabeledTime("检票口", "—")
                        }
                    }
                }
            }
        }
    }
}

/// 单条车次状态：derivedStateOf 只在状态真的变化时（通常每分钟一次）才重组状态胶囊，
/// 行内其他内容完全不订阅每秒的 nowMs。
@Composable
private fun TrainStatusPill(train: Train, boardDate: String, store: AppStore) {
    val status by remember(train, boardDate) {
        derivedStateOf { BoardRules.trainStatus(train, boardDate, store.nowMinuteMs) }
    }
    StatusPill(status)
}
