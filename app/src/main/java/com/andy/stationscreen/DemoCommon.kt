package com.andy.stationscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import kotlin.math.max

/// 03 / 04 板块专用的暖橙（推演晚点）。
fun Palette.demoOrange(): Color = if (isDark) Color(0xFFFF9B4C) else Color(0xFFC2601E)

fun demoStatusColor(p: Palette, key: String): Color = when (key) {
    "running", "green" -> p.green
    "stopped", "cyan" -> p.cyan
    "waiting", "blue" -> p.blue
    "delayed", "orange" -> p.demoOrange()
    else -> p.gray
}

/// 03 / 04 各自的车站切换（与 01 / 02 的真实车站完全独立）。
@Composable
fun DemoStationSwitch(board: AppStore.DemoBoard, onSelect: (String) -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (id in LocalDemo.stationOrder) {
            val active = board.station == id
            GlassButton(
                onClick = { onSelect(id) },
                tone = if (active) GlassTone.SELECTED else GlassTone.NEUTRAL
            ) {
                BasicText(
                    LocalDemo.stationNames[id] ?: id,
                    style = textStyle(if (active) p.goldSoft else p.textSecondary, 12, FontWeight.SemiBold)
                )
            }
        }
    }
}

/// 虚拟时钟控制条：日期 / 时刻 / 暂停继续 / 倍速 1× 10× 60× 300× / 跳转到时刻。
@Composable
fun DemoClockBar(kind: AppStore.DemoKind, store: AppStore, board: AppStore.DemoBoard, nowMs: Long) {
    val p = LocalPalette.current
    var jumpText by remember { mutableStateOf("") }
    Panel(padding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(
                        LocalDemoRules.dateLabel(nowMs),
                        style = textStyle(p.textSecondary, 11, FontWeight.Medium)
                    )
                    BasicText(
                        LocalDemoRules.clockText(nowMs, true),
                        style = textStyle(p.gold, 24, FontWeight.Bold, mono = true)
                    )
                    BasicText(
                        if (board.running) "${board.speed}× 推演 · 虚拟时钟" else "已暂停 · 虚拟时钟",
                        style = textStyle(p.textMuted, 10)
                    )
                }
                GlassButton(
                    onClick = { store.toggleDemoClock(kind) },
                    tone = GlassTone.SELECTED,
                    horizontalPadding = 14.dp,
                    verticalPadding = 10.dp
                ) {
                    BasicText(
                        if (board.running) "❚❚" else "▶",
                        style = textStyle(p.goldSoft, 16, FontWeight.Bold)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText("倍速", style = textStyle(p.textMuted, 10))
                for (s in AppStore.SPEEDS) {
                    GlassButton(
                        onClick = { store.setDemoSpeed(kind, s) },
                        tone = if (board.speed == s) GlassTone.SELECTED else GlassTone.NEUTRAL,
                        horizontalPadding = 10.dp,
                        verticalPadding = 6.dp
                    ) {
                        BasicText(
                            "$s×",
                            style = textStyle(
                                if (board.speed == s) p.goldSoft else p.textSecondary,
                                12,
                                FontWeight.SemiBold,
                                mono = true
                            )
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText("跳转到时刻", style = textStyle(p.textMuted, 10))
                val shape = RoundedCornerShape(10.dp)
                BasicTextField(
                    value = jumpText,
                    onValueChange = { v -> jumpText = v.filter { it.isDigit() || it == ':' }.take(5) },
                    singleLine = true,
                    textStyle = textStyle(p.textPrimary, 13, FontWeight.Medium, mono = true),
                    cursorBrush = SolidColor(p.gold),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .width(78.dp)
                        .background(if (p.isDark) p.panelRaised else p.panel, shape)
                        .border(1.dp, p.border, shape)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (jumpText.isEmpty()) {
                                BasicText("08:10", style = textStyle(p.textMuted, 13, mono = true))
                            }
                            inner()
                        }
                    }
                )
                GlassButton(
                    onClick = {
                        val parsed = parseHhMm(jumpText)
                        if (parsed != null) {
                            store.jumpDemoClock(kind, parsed.first, parsed.second)
                            jumpText = ""
                        }
                    },
                    tone = GlassTone.SELECTED
                ) {
                    BasicText("跳转", style = textStyle(p.goldSoft, 12, FontWeight.SemiBold))
                }
            }
        }
    }
}

fun parseHhMm(raw: String): Pair<Int, Int>? {
    val cleaned = raw.trim()
    if (cleaned.isEmpty()) return null
    val parts = cleaned.split(":")
    val hh: Int
    val mm: Int
    if (parts.size >= 2) {
        hh = parts[0].toIntOrNull() ?: return null
        mm = parts[1].toIntOrNull() ?: return null
    } else {
        val digits = cleaned.filter { it.isDigit() }
        if (digits.length !in 3..4) return null
        hh = digits.dropLast(2).toIntOrNull() ?: return null
        mm = digits.takeLast(2).toIntOrNull() ?: return null
    }
    if (hh !in 0..23 || mm !in 0..59) return null
    return Pair(hh, mm)
}

/// 通用分段控件（路线缩放 / 底图模式）。
@Composable
fun DemoSegmented(labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (p.isDark) p.panelRaised else p.panel)
            .border(1.dp, p.border, shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        labels.forEachIndexed { i, label ->
            val active = i == selectedIndex
            val inner = RoundedCornerShape(50)
            val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .clip(inner)
                    .background(if (active) p.gold.copy(alpha = if (p.isDark) 0.24f else 0.16f) else Color.Transparent)
                    .border(1.dp, if (active) p.gold.copy(alpha = 0.55f) else Color.Transparent, inner)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = { onSelect(i) }
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    label,
                    style = textStyle(if (active) p.goldSoft else p.textSecondary, 11, FontWeight.SemiBold),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun DemoStatusPill(status: DemoStatus) {
    val p = LocalPalette.current
    val color = demoStatusColor(p, status.colorKey)
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.42f), shape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        BasicText(status.label, style = textStyle(color, 11, FontWeight.SemiBold))
    }
}

private fun Modifier.unusedClip(): Modifier = this

/// 03 / 04 的选中车次详情卡（含模拟晚点 +10 分 / 恢复正点）。
@Composable
fun DemoDetailCard(
    kind: AppStore.DemoKind,
    store: AppStore,
    board: AppStore.DemoBoard,
    route: DemoRoute,
    nowMs: Long,
    showTimeline: Boolean
) {
    val p = LocalPalette.current
    val train = route.trains.firstOrNull { it.id == board.selected }
    if (train == null) {
        Panel {
            BasicText("已选列车", style = textStyle(p.textMuted, 10, FontWeight.SemiBold, letterSpacing = 1.2f))
            Spacer(Modifier.height(6.dp))
            BasicText(
                "点击运行图中的一条线，或点击下方车次标签。这里会显示它的到开时刻、停站和推演状态。",
                style = textStyle(p.textSecondary, 12)
            )
        }
        return
    }
    val nowMin = LocalDemoRules.minuteOfMs(nowMs)
    val delay = board.delays[train.id] ?: 0
    val color = if (delay > 0) p.demoOrange() else train.tone
    val status = LocalDemoRules.routeStatus(train, nowMin, delay)
    val info = LocalDemoRules.trainPositionInfo(train, nowMin, delay)
    val stops = train.stops
    val currentIdx = info?.idx ?: 0
    val travel = LocalDemoRules.travelOrder(train)

    val currentLine = when {
        info == null -> "—"
        info.phase == "running" -> "${stops.getOrNull(info.from)?.station ?: "—"} → ${stops.getOrNull(info.to)?.station ?: "—"}"
        else -> "${stops.getOrNull(info.idx)?.station ?: "—"} 站内"
    }
    var nextStation = "—"
    if (info != null) {
        if (info.phase == "running") {
            nextStation = stops.getOrNull(info.to)?.station ?: "—"
        } else {
            val pos = travel.indexOfFirst { it.index == info.idx }
            if (pos >= 0 && pos < travel.size - 1) nextStation = stops.getOrNull(travel[pos + 1].index)?.station ?: "—"
        }
    }

    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(
                if (kind == AppStore.DemoKind.TIMETABLE) "SELECTED SERVICE · 已选列车" else "POSITION · 当前推断",
                style = textStyle(p.textMuted, 10, FontWeight.SemiBold, letterSpacing = 1.2f)
            )
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(train.number, style = textStyle(color, 22, FontWeight.Bold, mono = true))
                BasicText(
                    "${train.type} · ${if (train.direction == "up") "上行" else "下行"}",
                    style = textStyle(p.textSecondary, 11),
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(train.origin, style = textStyle(p.textPrimary, 13, FontWeight.Medium), maxLines = 1)
                BasicText("→", style = textStyle(p.gold, 13, FontWeight.SemiBold))
                BasicText(train.destination, style = textStyle(p.textPrimary, 13, FontWeight.Medium), maxLines = 1)
            }
            // 关键字段
            val cells: List<Pair<String, String>> = if (kind == AppStore.DemoKind.TIMETABLE) {
                listOf(
                    "检票口" to (train.gate.ifEmpty { "—" }),
                    "站台" to "${train.platform.ifEmpty { "—" }} 站台",
                    "当前区间" to currentLine,
                    "下一站" to nextStation
                )
            } else {
                listOf(
                    "状态" to status.label,
                    "当前阶段" to (info?.label ?: "—"),
                    "所在区间" to currentLine,
                    "检票口 / 站台" to "${train.gate.ifEmpty { "—" }} / ${train.platform.ifEmpty { "—" }}"
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cells.chunked(2).forEach { rowCells ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (cell in rowCells) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                BasicText(cell.first, style = textStyle(p.textMuted, 10))
                                BasicText(
                                    cell.second,
                                    style = textStyle(p.textPrimary, 12, FontWeight.SemiBold),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (rowCells.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DemoStatusPill(status)
                if (delay > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .border(1.dp, p.demoOrange().copy(alpha = 0.45f), RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        BasicText("推演晚点 +$delay 分", style = textStyle(p.demoOrange(), 11, FontWeight.SemiBold))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(onClick = { store.delayDemoTrain(kind, train.id, 10) }) {
                    BasicText("模拟晚点 +10 分", style = textStyle(p.textPrimary, 12, FontWeight.SemiBold))
                }
                GlassButton(onClick = { store.clearDemoDelay(kind, train.id) }) {
                    BasicText("恢复正点", style = textStyle(p.textSecondary, 12, FontWeight.SemiBold))
                }
            }
            if (showTimeline) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText("停站时刻", style = textStyle(p.textMuted, 10, FontWeight.SemiBold, letterSpacing = 1.0f))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        stops.forEachIndexed { i, s ->
                            val a = s.arr?.plus(delay)
                            val d = s.dep?.plus(delay)
                            val label = when {
                                a != null && d != null -> "${LocalDemoRules.minuteLabel(a.toDouble())} / ${LocalDemoRules.minuteLabel(d.toDouble())}"
                                a != null -> LocalDemoRules.minuteLabel(a.toDouble())
                                d != null -> LocalDemoRules.minuteLabel(d.toDouble())
                                else -> "—"
                            }
                            val isNow = i == currentIdx
                            val shape = RoundedCornerShape(8.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(if (isNow) p.gold.copy(alpha = if (p.isDark) 0.16f else 0.12f) else Color.Transparent)
                                    .border(1.dp, if (isNow) p.gold.copy(alpha = 0.45f) else Color.Transparent, shape)
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BasicText(
                                    s.station,
                                    style = textStyle(if (isNow) p.goldSoft else p.textPrimary, 12, FontWeight.SemiBold),
                                    modifier = Modifier.weight(1f)
                                )
                                BasicText(
                                    label,
                                    style = textStyle(if (isNow) p.gold else p.textSecondary, 11, mono = true)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/// 路线的车次图例按钮行（点线或标签选中）。
@Composable
fun DemoLegendRow(route: DemoRoute, selectedId: String?, onSelect: (String) -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (t in route.trains) {
            val active = t.id == selectedId
            val dot = if (t.direction == "up") Color(0xFF75C7E8) else Color(0xFFF2C66D)
            GlassButton(
                onClick = { onSelect(t.id) },
                tone = if (active) GlassTone.SELECTED else GlassTone.NEUTRAL
            ) {
                Box(
                    Modifier
                        .width(7.dp)
                        .height(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(dot)
                )
                BasicText(
                    "${t.number} · ${if (t.direction == "up") "上行" else "下行"}",
                    style = textStyle(if (active) p.goldSoft else p.textSecondary, 12, FontWeight.SemiBold)
                )
            }
        }
        BasicText("点线或标签选中 · 该板内高亮", style = textStyle(p.textMuted, 10))
    }
}

/// 路线标签行（横向滚动）。
@Composable
fun DemoRouteTabs(routes: List<DemoRoute>, currentId: String, onSelect: (String) -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (r in routes) {
            val active = r.id == currentId
            GlassButton(
                onClick = { onSelect(r.id) },
                tone = if (active) GlassTone.SELECTED else GlassTone.NEUTRAL
            ) {
                BasicText(
                    r.name,
                    style = textStyle(if (active) p.goldSoft else p.textSecondary, 12, FontWeight.SemiBold),
                    maxLines = 1
                )
            }
        }
    }
}

fun demoDelayColor(p: Palette, train: DemoTrain, delay: Int): Color =
    if (delay > 0) p.demoOrange() else train.tone

fun maxDelay(board: AppStore.DemoBoard, trainId: String): Int = max(0, board.delays[trainId] ?: 0)
