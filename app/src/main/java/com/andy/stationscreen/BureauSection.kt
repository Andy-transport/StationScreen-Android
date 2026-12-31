package com.andy.stationscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val BUREAU_STATION_LIMIT = 60

/// 01 车站信息 ·「按 19 铁路局选站」折叠 / 展开面板（对齐网页版 v1.5.0 功能）。
/// 18 个铁路局 + 未归属，紧凑 3 列网格；点局展开辖区城市筛选与车站列表，点车站直接切换 01/02 当前站并保存。
/// 铁路局归属为公开数据与站名快照推断（非官方），交界地区可能有跨局例外；未归属单列，不编造归属。
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BureauPickerCard(store: AppStore) {
    val p = LocalPalette.current
    val data = store.bureauData
    val station = store.currentStation
    val currentBureau = store.currentBureau
    val openName = store.openBureau

    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // ── 标题区：等宽英文眉标 + 主标题 + 当前站说明 + 全国车站目录入口 ──
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    BasicText(
                        "BUREAU · 按铁路局选站",
                        style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 1.3f)
                    )
                    BasicText("选择铁路局", style = textStyle(p.textPrimary, 19, FontWeight.Bold))
                    BasicText(
                        buildAnnotatedString {
                            append("当前站 ")
                            withStyle(SpanStyle(color = p.gold, fontWeight = FontWeight.Bold)) { append(station.full) }
                            append(" · $currentBureau · ")
                            append(
                                if (store.directory.loaded) "本地目录 ${store.directory.count} 站"
                                else "本地目录 ${store.stations.size} 站"
                            )
                        },
                        style = textStyle(p.textSecondary, 11),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                GlassButton(
                    onClick = { store.showPicker = true },
                    shape = RoundedCornerShape(9.dp),
                    horizontalPadding = 9.dp,
                    verticalPadding = 5.dp
                ) {
                    BasicText(
                        "全国车站目录",
                        style = textStyle(if (p.isNewYear) p.goldSoft else p.textSecondary, 11, FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (data == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RingSpinner(p.gold, 14.dp)
                    BasicText("正在读取铁路局归属数据…", style = textStyle(p.textSecondary, 12))
                }
                return@Column
            }

            // ── 19 项铁路局卡片：紧凑 3 列网格 ──
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                data.bureaus.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        rowItems.forEach { bureau ->
                            BureauCard(
                                bureau = bureau,
                                isCurrent = bureau.bureau == currentBureau,
                                isOpen = bureau.bureau == openName,
                                modifier = Modifier.weight(1f),
                                onClick = { store.pickBureau(bureau.bureau) }
                            )
                        }
                        repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            // ── 展开的铁路局辖区面板：城市筛选 + 站内搜索 + 车站列表 ──
            val record = data.record(openName)
            if (record != null) {
                BureauDetailPanel(store, record, data)
            }

            BasicText(
                "选铁路局展开辖区城市与车站；点车站即切换 01/02 的当前站，全国车站目录仍可用。" +
                    "铁路局归属为参考推断（非官方），青藏集团按全称显示；未归属车站单列，不编造归属。" +
                    "本地站名快照 ${store.directory.count} 站，其中 18 个铁路局 + 未归属。",
                style = textStyle(p.textMuted, 10),
                modifier = Modifier.padding(top = 1.dp)
            )
        }
    }
}

@Composable
private fun BureauCard(
    bureau: BureauInfo,
    isCurrent: Boolean,
    isOpen: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    val borderColor = when {
        isOpen && p.isNewYear -> Color(0xFFFFD98A)
        isOpen -> p.borderStrong
        isCurrent -> p.borderStrong
        else -> p.border
    }
    val fill = when {
        isOpen && p.isNewYear -> Color(0x33FFD36A)
        isOpen -> p.gold.copy(alpha = 0.12f)
        isCurrent && p.isNewYear -> Color(0x26D8B165)
        isCurrent -> p.gold.copy(alpha = 0.07f)
        p.isNewYear -> Color(0x14FFE2B0)
        else -> p.panelRaised.copy(alpha = 0.55f)
    }
    val nameColor = if (isCurrent) (if (p.isNewYear) Color(0xFFFFE2A6) else p.gold) else p.textPrimary
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .clip(shape)
            .background(fill)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 7.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BasicText(
                bureau.bureau,
                style = textStyle(nameColor, 12, FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (isCurrent) {
                val pillShape = RoundedCornerShape(50)
                Box(
                    modifier = Modifier
                        .border(1.dp, p.borderStrong, pillShape)
                        .padding(horizontal = 4.dp, vertical = 0.5.dp)
                ) {
                    BasicText(
                        "当前",
                        style = textStyle(if (p.isNewYear) Color(0xFFFFD98A) else p.gold, 8, FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        BasicText(
            buildAnnotatedString {
                withStyle(SpanStyle(color = if (p.isNewYear) p.goldSoft else p.textPrimary, fontWeight = FontWeight.SemiBold)) {
                    append(bureau.stationCount.toString())
                }
                append(" 站 · ")
                withStyle(SpanStyle(color = if (p.isNewYear) p.goldSoft else p.textPrimary, fontWeight = FontWeight.SemiBold)) {
                    append(bureau.cityCount.toString())
                }
                append(" 城")
            },
            style = textStyle(p.textSecondary, 10),
            maxLines = 1,
            softWrap = false
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BureauDetailPanel(store: AppStore, record: BureauInfo, data: BureauData) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val panelBg = if (p.isNewYear) Color(0x26000000) else p.panelRaised.copy(alpha = 0.7f)
    val all = store.bureauStations(record.bureau)
    val shown = all.take(BUREAU_STATION_LIMIT)
    val cityActive = store.bureauCity
    val q = store.bureauQuery.trim()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(panelBg)
            .border(1.dp, p.border, shape)
            .padding(horizontal = 9.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(
                    "BUREAU · ${record.bureau}",
                    style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 1.1f)
                )
                BasicText("${record.bureau} 辖区车站", style = textStyle(p.textPrimary, 15, FontWeight.Bold))
                BasicText(
                    "${record.scope} · ${record.stationCount} 站 / ${record.cityCount} 城 · " +
                        "铁路局归属为公开数据与站名快照推断（非官方），交界地区可能有跨局例外",
                    style = textStyle(p.textSecondary, 10),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            GlassButton(
                onClick = { store.collapseBureau() },
                shape = RoundedCornerShape(7.dp),
                horizontalPadding = 9.dp,
                verticalPadding = 4.dp
            ) {
                BasicText("收起", style = textStyle(if (p.isNewYear) p.goldSoft else p.textSecondary, 10, FontWeight.SemiBold))
            }
        }

        // ── 城市筛选胶囊：全部城市 + 各城市站数（限高滚动，最多约 104dp） ──
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 104.dp)
                .verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CityChip(
                title = "全部城市",
                count = record.cityCount,
                selected = cityActive.isEmpty(),
                onClick = { store.pickBureauCity("") }
            )
            record.cities.forEach { city ->
                CityChip(
                    title = city.name,
                    count = city.count,
                    selected = cityActive == city.name,
                    onClick = { store.pickBureauCity(city.name) }
                )
            }
        }

        // ── 站内搜索 + 全国车站目录 ──
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GlassSurface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(9.dp),
                tone = GlassTone.NEUTRAL,
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 7.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GlyphIcon(Glyph.SEARCH, p.textMuted, 13.dp)
                    BasicTextField(
                        value = store.bureauQuery,
                        onValueChange = { store.updateBureauQuery(it) },
                        modifier = Modifier.weight(1f),
                        textStyle = TextStyle(color = p.textPrimary, fontSize = 12.sp),
                        cursorBrush = SolidColor(p.gold),
                        singleLine = true,
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (store.bureauQuery.isEmpty()) {
                                    BasicText(
                                        "搜索${record.bureau}车站：站名 / 拼音 / 缩写 / 电报码",
                                        style = TextStyle(color = p.textMuted, fontSize = 12.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        }
                    )
                    if (store.bureauQuery.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable { store.updateBureauQuery("") },
                            contentAlignment = Alignment.Center
                        ) {
                            GlyphIcon(Glyph.CLOSE, p.goldSoft, 11.dp)
                        }
                    }
                }
            }
            GlassButton(
                onClick = { store.showPicker = true },
                shape = RoundedCornerShape(9.dp),
                horizontalPadding = 8.dp,
                verticalPadding = 6.dp
            ) {
                BasicText("全国目录", style = textStyle(p.textSecondary, 10, FontWeight.SemiBold), maxLines = 1, softWrap = false)
            }
        }

        // ── 结果提示 ──
        val scopeLabel = (if (cityActive.isNotEmpty()) "「$cityActive」" else "") +
            (if (q.isNotEmpty()) "匹配「$q」的" else "") + "${record.bureau}车站"
        val hint = when {
            all.isEmpty() -> "$scopeLabel：没有匹配的车站。试试换个站名 / 拼音 / 电报码，或点「全部城市」。"
            all.size > shown.size -> "$scopeLabel 共 ${all.size} 站，仅显示前 ${shown.size} 站，请输入站名或拼音缩小范围。"
            else -> "$scopeLabel 共 ${all.size} 站。"
        }
        BasicText(hint, style = textStyle(p.textMuted, 10))

        // ── 车站列表：2 列网格 ──
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            shown.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    pair.forEach { st ->
                        BureauStationCell(
                            station = st,
                            current = st.id == store.selectedStationId ||
                                (st.name == store.currentStation.name && st.code == store.currentStation.code),
                            modifier = Modifier.weight(1f),
                            onClick = { store.selectStation(st.id) }
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CityChip(title: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val bg = when {
        selected && p.isNewYear -> Color(0xFFFFD36A)
        selected -> p.gold.copy(alpha = 0.24f)
        else -> Color.Transparent
    }
    val textColor = when {
        selected && p.isNewYear -> Color(0xFF4A0912)
        selected -> p.goldSoft
        else -> p.textSecondary
    }
    val countColor = when {
        selected && p.isNewYear -> Color(0xB34A0912)
        selected -> p.goldSoft.copy(alpha = 0.75f)
        else -> p.textMuted
    }
    Row(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, if (selected) (if (p.isNewYear) Color(0xFFFFD36A) else p.borderStrong) else p.border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        BasicText(title, style = textStyle(textColor, 10, if (selected) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1, softWrap = false)
        BasicText(count.toString(), style = textStyle(countColor, 9, FontWeight.Medium, mono = true), maxLines = 1, softWrap = false)
    }
}

@Composable
private fun BureauStationCell(
    station: Station,
    current: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(7.dp)
    val bg = when {
        current && p.isNewYear -> Color(0x33FFD36A)
        current -> p.gold.copy(alpha = 0.12f)
        p.isNewYear -> Color(0x10FFE2B0)
        else -> p.panelRaised.copy(alpha = 0.45f)
    }
    val border = if (current) (if (p.isNewYear) Color(0xFFFFD98A) else p.borderStrong) else p.border
    Column(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        BasicText(
            station.full.ifEmpty { station.name },
            style = textStyle(if (current && p.isNewYear) Color(0xFFFFE2A6) else p.textPrimary, 11, FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        BasicText(
            buildString {
                append(station.name)
                append(" · ")
                append(station.code.ifEmpty { "—" })
                if (station.city.isNotEmpty()) {
                    append(" · ")
                    append(station.city)
                }
                if (current) append(" · 当前")
            },
            style = textStyle(p.textMuted, 9, mono = true),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
