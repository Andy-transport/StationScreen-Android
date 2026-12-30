package com.andy.stationscreen

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// MARK: - 全国铁路运行图（03 运行时刻）配色（暗色画布，对齐网页版 --rail-* 变量）

private val RailBg = Color(0xFF05080D)
private val RailPlotBg = Color(0xFF0A1018)
private val RailLineColor = Color(0xFF5B8FE0)
private val RailLineHi = Color(0xFF8FC0FF)
private val RailDotColor = Color(0xFF4F8FEC)
private val RailNowColor = Color(0xFFEEF3FB)
private val RailGrid = Color(0xFF8CA8CD).copy(alpha = 0.17f)
private val RailVeil = Color(0xFF05090E).copy(alpha = 0.62f)
private val RailStationText = Color(0xFFD7E3F4)
private val RailAxisText = Color(0xFF8CA3BF)
private val RailTickColor = Color(0xFF3B4E66)

// MARK: - 03 页面：数据就绪 → 全国铁路运行图；未就绪 → 本地演示回退

@Composable
fun RailTimetableBody(store: AppStore, data: RailData) {
    val p = LocalPalette.current
    val board = store.railBoard
    val labels = data.meta.typeLabels

    val lineIdx = data.index[board.line]
        ?: data.index[data.meta.defaultLine]
        ?: (if (data.lines.isNotEmpty()) 0 else -1)
    val line = if (lineIdx >= 0) data.lines.getOrNull(lineIdx) else null
    if (line == null) {
        Panel {
            BasicText("暂无可显示的线路", style = textStyle(p.textPrimary, 15, FontWeight.SemiBold))
            Spacer(Modifier.height(4.dp))
            BasicText("离线线路包为空，请点「刷新数据」重新加载。", style = textStyle(p.textSecondary, 12))
        }
        return
    }

    val selectedCode = remember(line.name, board.selected) {
        if (line.displayTrains.any { it.code == board.selected }) board.selected
        else line.displayTrains.firstOrNull()?.code ?: ""
    }

    val initialView = remember { store.railViewInitial() }
    val view = remember { RailViewState(initialView.first, initialView.second) }
    LaunchedEffect(line.name) {
        val iv = store.railViewInitial()
        view.resetForLine(iv.first, iv.second)
    }

    var showPicker by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RailHeader(store, data, line, labels)
        if (line.drawable) {
            RailToolbar(store, view) { showPicker = true }
            RailChartPanel(store, line, view, selectedCode)
            RailDetailCard(store, line, selectedCode)
        } else {
            RailToolbar(store, view) { showPicker = true }
            RailEmptyLineCard(store, line) { showPicker = true }
        }
        BasicText(
            "数据口径：线路、站序、公里数与车次停站时刻由路路通离线包推导，共 ${data.meta.lines} 条线路" +
                "（高速 ${data.meta.high} / 普速 ${data.meta.normal} / 普高共线 ${data.meta.mixed}），" +
                "其中 ${data.meta.drawableLines} 条可绘、${data.meta.noStopLines} 条无可绘站序。" +
                "纵轴 24:00 之后的时刻表示跨零点次日。运行状态、在途圆点与「模拟晚点」都是本地按时刻表的推算，" +
                "不是实时列车位置，也没有正晚点或检票口数据。",
            style = textStyle(p.textMuted, 11),
            modifier = Modifier.padding(top = 2.dp)
        )
    }

    if (showPicker) {
        RailPickerDialog(
            data = data,
            currentLine = line.name,
            onSelect = { name ->
                store.railSelectLine(name)
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
private fun RailHeader(store: AppStore, data: RailData, line: RailLine, labels: Map<String, String>) {
    val p = LocalPalette.current
    val meta = data.meta
    val displayCount = line.displayTrains.size
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .width(5.dp)
                    .height(24.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(p.gold)
            )
            BasicText(
                "运行图 · ${line.name}",
                style = textStyle(p.textPrimary, 20, FontWeight.Bold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicText(
            "${RailDataRules.typeLabel(line.type, labels)} · ${line.km} km · 共 $displayCount 列（原表 ${line.trainCount} 条，已合并时刻变体）",
            style = textStyle(p.textSecondary, 12, FontWeight.Medium)
        )
        BasicText(
            "全国铁路运行图：站序与时刻来自路路通离线包（非官方、非实时）；横轴沿底部为站序，右侧纵轴为时间向下流动。本站时钟是虚拟推演，不关联大屏或位置板块。",
            style = textStyle(p.textMuted, 11)
        )
        RailSourceRow(store, data, meta)
    }
}

@Composable
private fun RailSourceRow(store: AppStore, data: RailData, meta: RailMeta) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BasicText(
                "数据：路路通离线包 · 更新 ${RailDataFormat.builtAtText(meta.builtAt)} · ${if (data.fromCache) "本地缓存" else "网络下载"}",
                style = textStyle(p.textSecondary, 11),
                modifier = Modifier.weight(1f)
            )
            GlassButton(
                onClick = { if (!store.railLoading) store.railRefresh() },
                tone = if (store.railLoading) GlassTone.NEUTRAL else GlassTone.SELECTED,
                horizontalPadding = 10.dp,
                verticalPadding = 6.dp
            ) {
                if (store.railLoading) {
                    RingSpinner(p.goldSoft, 11.dp, 1.5.dp)
                } else {
                    GlyphIcon(Glyph.REFRESH, p.goldSoft, 12.dp)
                }
                BasicText(if (store.railLoading) "刷新中" else "刷新数据", style = textStyle(p.goldSoft, 11, FontWeight.SemiBold))
            }
        }
        if (store.railLoading) {
            val bytes = store.railProgressBytes
            val total = store.railProgressTotal
            val text = if (total > 0) {
                val pct = (bytes * 100 / total).coerceIn(0, 100)
                "正在下载运行图数据 $pct% · ${RailDataFormat.sizeText(bytes)} / ${RailDataFormat.sizeText(total)}"
            } else {
                "正在下载运行图数据 · ${RailDataFormat.sizeText(bytes)}"
            }
            BasicText(text, style = textStyle(p.gold, 11, FontWeight.Medium, mono = true))
        }
        if (store.railCacheNotice.isNotEmpty()) {
            BasicText(store.railCacheNotice, style = textStyle(p.gold, 11))
        }
        if (store.railError.isNotEmpty()) {
            BasicText(store.railError, style = textStyle(p.demoOrange(), 11, FontWeight.Medium))
        }
    }
}

@Composable
private fun RailToolbar(store: AppStore, view: RailViewState, onOpenPicker: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText("拖动平移 · 双指缩放", style = textStyle(p.textMuted, 11))
        GlassButton(
            onClick = { toggleRailFollow(store, view) },
            tone = if (view.follow) GlassTone.SELECTED else GlassTone.NEUTRAL,
            horizontalPadding = 11.dp,
            verticalPadding = 6.dp
        ) {
            BasicText("跟随", style = textStyle(if (view.follow) p.goldSoft else p.textSecondary, 12, FontWeight.SemiBold))
        }
        GlassButton(
            onClick = {
                view.zoom = 1f
                view.follow = true
                view.cx = null
                view.cy = null
                store.saveRailView(1f, true)
            },
            horizontalPadding = 11.dp,
            verticalPadding = 6.dp
        ) {
            BasicText("全景", style = textStyle(p.textSecondary, 12, FontWeight.SemiBold))
        }
        GlassButton(
            onClick = { zoomRailBy(store, view, 1.5f) },
            horizontalPadding = 10.dp,
            verticalPadding = 5.dp
        ) {
            BasicText("＋", style = textStyle(p.textPrimary, 15, FontWeight.SemiBold))
        }
        GlassButton(
            onClick = { zoomRailBy(store, view, 1f / 1.5f) },
            horizontalPadding = 10.dp,
            verticalPadding = 5.dp
        ) {
            BasicText("－", style = textStyle(p.textPrimary, 15, FontWeight.SemiBold))
        }
        BasicText(
            "${(view.zoom * 100).roundToInt()}%",
            style = textStyle(p.textMuted, 10, mono = true)
        )
        GlassButton(
            onClick = onOpenPicker,
            tone = GlassTone.SELECTED,
            horizontalPadding = 11.dp,
            verticalPadding = 6.dp
        ) {
            BasicText("线路选择", style = textStyle(p.goldSoft, 12, FontWeight.SemiBold))
        }
    }
}

private fun currentRailNowMin(store: AppStore): Double =
    LocalDemoRules.minuteOfMs(store.demoNow(AppStore.DemoKind.TIMETABLE))

private fun toggleRailFollow(store: AppStore, view: RailViewState) {
    val nowMin = currentRailNowMin(store)
    if (view.follow) {
        if (view.zoom > 1.0001f) view.cy = nowMin
        view.follow = false
    } else {
        view.follow = true
        if (view.zoom > 1.0001f) view.cy = nowMin
    }
    store.saveRailView(view.zoom, view.follow)
}

private fun zoomRailBy(store: AppStore, view: RailViewState, factor: Float) {
    val z0 = view.zoom.coerceIn(1f, 12f)
    val raw = (z0 * factor).coerceIn(1f, 12f)
    val z1 = (Math.round(raw * 100f) / 100f).coerceIn(1f, 12f)
    if (z1 <= 1.0001f) {
        view.zoom = 1f
        view.cx = null
        view.cy = null
    } else {
        view.zoom = z1
    }
    store.saveRailView(view.zoom, view.follow)
}

// MARK: - 图表面板

@Composable
private fun RailChartPanel(store: AppStore, line: RailLine, view: RailViewState, selectedCode: String) {
    val p = LocalPalette.current
    Panel(padding = 8.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(RailBg)
            ) {
                val narrow = maxWidth < 520.dp
                val W = if (narrow) 430f else 1120f
                val H = if (narrow) 620f else 566f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(W / H)
                ) {
                    RailChartHost(store, line, view, selectedCode, narrow, W, H)
                }
            }
            RailLegend(line)
            BasicText(
                "共 ${line.displayTrains.size} 个车次 · 原表 ${line.trainCount} 条运行线（末尾字母是内部时刻变体，已合并显示）· 点击运行线或圆点查看停站",
                style = textStyle(p.textMuted, 10),
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun RailChartHost(store: AppStore, line: RailLine, view: RailViewState, selectedCode: String, narrow: Boolean, W: Float, H: Float) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    // 跟随且放大时，每秒按当前虚拟时刻平移时间窗（对齐网页 |now−cy| 超阈值重绘的效果）。
    val nowMs = store.timetableNowMs
    val nowMin = LocalDemoRules.minuteOfMs(nowMs)
    val followNowMin = if (view.zoom > 1.0001f && view.follow) nowMin else 0.0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { canvasSize = it }
            .pointerInput(line.name, narrow, W) {
                detectTapGestures { tap ->
                    val sz = canvasSize
                    if (sz.width > 0 && sz.height > 0) {
                        val s = sz.width / W
                        val lx = tap.x / s
                        val ly = tap.y / s
                        val now = currentRailNowMin(store)
                        val geo = RailGeometryRules.compute(line, view.zoom, view.follow, view.cx, view.cy, now, narrow)
                        val hit = railHitTest(geo, line, store.railBoard.delays, now, lx, ly)
                        if (hit != null) store.railSelectTrain(hit)
                    }
                }
            }
            .pointerInput(line.name, narrow, W) {
                detectTransformGestures { centroid, pan, zoomChange, _ ->
                    val sz = canvasSize
                    if (sz.width <= 0 || sz.height <= 0) return@detectTransformGestures
                    val s = sz.width / W
                    val ax = (centroid.x / sz.width).coerceIn(0f, 1f)
                    val ay = (centroid.y / sz.height).coerceIn(0f, 1f)
                    val now = currentRailNowMin(store)
                    val dom = line.timeDomain
                    val n = line.stations.size
                    var changed = false
                    if (zoomChange != 1f) {
                        val g0 = RailGeometryRules.compute(line, view.zoom, view.follow, view.cx, view.cy, now, narrow)
                        val z1 = (view.zoom * zoomChange).coerceIn(1f, 12f).let { (Math.round(it * 100f) / 100f) }
                        if (z1 <= 1.0001f) {
                            view.zoom = 1f
                            view.cx = null
                            view.cy = null
                            view.follow = true
                        } else {
                            val anchorS = g0.sx0 + ax * (g0.sx1 - g0.sx0)
                            val anchorT = g0.t0 + ay * (g0.t1 - g0.t0)
                            view.zoom = z1
                            view.cx = anchorS + (0.5f - ax) * ((n - 1) / z1)
                            view.cy = anchorT + (0.5 - ay.toDouble()) * (dom.span / z1.toDouble())
                            view.follow = false
                        }
                        changed = true
                    }
                    if ((pan.x != 0f || pan.y != 0f) && view.zoom > 1.0001f) {
                        val g1 = RailGeometryRules.compute(line, view.zoom, view.follow, view.cx, view.cy, now, narrow)
                        val z = view.zoom
                        val spanS = (n - 1) / z
                        val spanT = dom.span / z
                        var cx = g1.cx - (pan.x / s) / g1.W * (g1.sx1 - g1.sx0)
                        var cy = g1.cy - (pan.y / s) / g1.H * (g1.t1 - g1.t0)
                        cx = cx.coerceIn(spanS / 2f, n - 1 - spanS / 2f)
                        cy = cy.coerceIn(dom.start + spanT / 2.0, dom.end - spanT / 2.0)
                        view.cx = cx
                        view.cy = cy
                        view.follow = false
                        changed = true
                    }
                    if (changed) store.saveRailView(view.zoom, view.follow)
                }
            }
    ) {
        RailStaticCanvas(line, view, selectedCode, store.railBoard.delays, narrow, followNowMin, Modifier.fillMaxSize())
        RailLiveCanvas(store, line, view, selectedCode, store.railBoard.delays, narrow, Modifier.fillMaxSize())
    }
}

@Composable
private fun RailStaticCanvas(
    line: RailLine,
    view: RailViewState,
    selectedCode: String,
    delays: Map<String, Int>,
    narrow: Boolean,
    followNowMin: Double,
    modifier: Modifier = Modifier
) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.NORMAL) } }
    val monoPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("monospace", Typeface.NORMAL) } }
    Canvas(modifier) {
        val g = RailGeometryRules.compute(line, view.zoom, view.follow, view.cx, view.cy, followNowMin, narrow)
        val s = size.width / g.W
        scale(s, s, pivot = Offset.Zero) {
            drawRailStatic(g, line, selectedCode, delays, paint, monoPaint)
        }
    }
}

private fun DrawScope.drawRailStatic(
    g: RailGeometry,
    line: RailLine,
    selectedCode: String,
    delays: Map<String, Int>,
    paint: Paint,
    monoPaint: Paint
) {
    // 画布底
    drawRect(RailBg, Offset(0f, 0f), Size(g.W, g.H))
    // 绘图区底
    drawRect(RailPlotBg, Offset(g.padL, g.padT), Size(g.plotW, g.plotH))

    // 运行线（非选中车次合并为单条 Path 一次绘制，保证 1000+ 列车流畅）
    val batch = Path()
    val selected = Path()
    var hasSelected = false
    for (t in line.displayTrains) {
        val delay = delays[t.code] ?: 0
        if (t.code == selectedCode) {
            appendTrainPath(selected, t.flat, g, delay)
            hasSelected = selected.isEmpty.not()
        } else {
            appendTrainPath(batch, t.flat, g, delay)
        }
    }
    clipRect(left = g.padL, top = g.padT - 1f, right = g.padL + g.plotW, bottom = g.plotBottom + 2f) {
        if (!batch.isEmpty) {
            drawPath(batch, RailLineColor.copy(alpha = 0.78f), style = Stroke(width = 1.05f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (hasSelected) {
            drawPath(selected, RailLineHi.copy(alpha = 0.22f), style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(selected, RailLineHi, style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    // 站序竖线 + 底部刻度 + 站名（抽稀）
    val from = max(0, floor(g.sx0).toInt())
    val to = min(g.n - 1, ceil(g.sx1).toInt())
    val every = RailDataRules.labelEvery(g.sx0, g.sx1, g.plotW, g.narrow)
    paint.textAlign = Paint.Align.CENTER
    paint.color = RailStationText.toArgb()
    paint.textSize = if (g.narrow) 11f else 11.5f
    for (i in from..to) {
        val x = g.xAt(i.toFloat())
        drawLine(RailGrid, Offset(x, g.padT), Offset(x, g.plotBottom), strokeWidth = 1f)
        drawLine(RailTickColor, Offset(x, g.plotBottom), Offset(x, g.plotBottom + 4f), strokeWidth = 1.3f)
        if (i % every == 0 || i == g.n - 1) {
            paint.textAlign = when (i) {
                0 -> Paint.Align.LEFT
                g.n - 1 -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            val label = line.stations.getOrElse(i) { "" }
            drawContext.canvas.nativeCanvas.drawText(label, x, g.plotBottom + (if (g.narrow) 17f else 18f), paint)
        }
    }

    // 时间横线 + 右侧刻度标签
    val step = RailDataRules.timeTickStep((g.t1 - g.t0).toFloat(), g.narrow)
    val dash = PathEffect.dashPathEffect(floatArrayOf(2f, 5f), 0f)
    monoPaint.textAlign = Paint.Align.LEFT
    monoPaint.color = RailAxisText.toArgb()
    monoPaint.textSize = 11f
    var t = (ceil(g.t0 / step) * step).toInt()
    val endI = g.t1.toInt() + 1
    while (t <= endI) {
        if (t >= g.t0 - 0.001 && t <= g.t1 + 0.001) {
            val y = g.yAt(t.toDouble())
            drawLine(
                RailGrid.copy(alpha = 0.17f * 0.75f),
                Offset(g.padL, y), Offset(g.padL + g.plotW, y),
                strokeWidth = 1f, pathEffect = dash
            )
            drawContext.canvas.nativeCanvas.drawText(
                RailDataRules.axisClock(t),
                g.padL + g.plotW + (if (g.narrow) 5f else 8f),
                y + 4f,
                monoPaint
            )
        }
        t += step
    }
}

private fun appendTrainPath(path: Path, flat: IntArray, g: RailGeometry, delay: Int) {
    var i = 0
    var started = false
    while (i + 2 < flat.size) {
        val si = flat[i].toFloat()
        val a = flat[i + 1]
        val d = flat[i + 2]
        if (a != RailDataRules.NONE) {
            val x = g.xAt(si)
            val y = g.yAt((a + delay).toDouble())
            if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
        }
        if (d != RailDataRules.NONE && d != a) {
            val x = g.xAt(si)
            val y = g.yAt((d + delay).toDouble())
            if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
        }
        i += 3
    }
}

@Composable
private fun RailLiveCanvas(store: AppStore, line: RailLine, view: RailViewState, selectedCode: String, delays: Map<String, Int>, narrow: Boolean, modifier: Modifier = Modifier) {
    val siScratch = remember { FloatArray(512) }
    val tScratch = remember { DoubleArray(512) }
    val labelPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("monospace", Typeface.NORMAL); textAlign = Paint.Align.RIGHT } }
    Canvas(modifier) {
        val nowMin = LocalDemoRules.minuteOfMs(store.timetableNowMs)
        val g = RailGeometryRules.compute(line, view.zoom, view.follow, view.cx, view.cy, nowMin, narrow)
        val s = size.width / g.W
        scale(s, s, pivot = Offset.Zero) {
            // 已通过区段遮罩（顶部 → 当前时刻）
            val nowY = g.yAt(nowMin).coerceIn(g.padT, g.plotBottom)
            val veilH = (nowY - g.padT).coerceAtLeast(0f)
            if (veilH > 0f) {
                drawRect(RailVeil, Offset(g.padL, g.padT), Size(g.plotW, veilH))
            }
            if (nowMin < g.t0 || nowMin > g.t1) return@scale
            val y = g.yAt(nowMin)
            // 当前时刻横虚线
            drawLine(
                RailNowColor.copy(alpha = 0.9f),
                Offset(g.padL, y), Offset(g.padL + g.plotW, y),
                strokeWidth = 1.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
            )
            // 在途圆点（按时刻表线性插值站序）
            val left = g.padL - 8f
            val right = g.padL + g.plotW + 8f
            for (tr in line.displayTrains) {
                val si = RailDataRules.stationAtNow(tr.flat, nowMin, delays[tr.code] ?: 0, siScratch, tScratch) ?: continue
                val x = g.xAt(si.toFloat())
                if (x < left || x > right) continue
                val sel = tr.code == selectedCode
                val r = if (sel) 5.2f else 3.6f
                drawCircle(if (sel) RailLineHi else RailDotColor, radius = r, center = Offset(x, y))
                drawCircle(Color(0xFF0B0D10), radius = r, center = Offset(x, y), style = Stroke(1.2f))
            }
            // 现在 HH:mm 标签（网页在画布左侧 x = padR − 6 处右对齐）
            labelPaint.textSize = 10.5f
            labelPaint.color = RailNowColor.toArgb()
            val nowLabel = "现在 ${RailDataRules.clockLabel(Math.round(nowMin).toInt())}"
            drawContext.canvas.nativeCanvas.drawText(nowLabel, g.padR - 6f, y - 5f, labelPaint)
        }
    }
}

private fun railHitTest(
    g: RailGeometry,
    line: RailLine,
    delays: Map<String, Int>,
    nowMin: Double,
    lx: Float,
    ly: Float
): String? {
    val trains = line.displayTrains
    if (trains.isEmpty()) return null
    // 1) 优先命中在途圆点
    if (nowMin >= g.t0 && nowMin <= g.t1) {
        val nowY = g.yAt(nowMin)
        if (kotlin.math.abs(ly - nowY) <= 8f) {
            val siScratch = FloatArray(512)
            val tScratch = DoubleArray(512)
            val left = g.padL - 8f
            val right = g.padL + g.plotW + 8f
            var best: String? = null
            var bestD = 8f
            for (tr in trains) {
                val si = RailDataRules.stationAtNow(tr.flat, nowMin, delays[tr.code] ?: 0, siScratch, tScratch) ?: continue
                val x = g.xAt(si.toFloat())
                if (x < left || x > right) continue
                val d = hypot(lx - x, ly - nowY)
                if (d <= bestD) { bestD = d; best = tr.code }
            }
            if (best != null) return best
        }
    }
    // 2) 运行线命中（最近线段，阈值 5 逻辑像素）
    var bestCode: String? = null
    var bestDist = 5f
    for (tr in trains) {
        val delay = delays[tr.code] ?: 0
        val flat = tr.flat
        var i = 0
        var hasPrev = false
        var px = 0f
        var py = 0f
        while (i + 2 < flat.size) {
            val si = flat[i].toFloat()
            val a = flat[i + 1]
            val d = flat[i + 2]
            if (a != RailDataRules.NONE) {
                val x = g.xAt(si)
                val y = g.yAt((a + delay).toDouble())
                if (hasPrev) {
                    val dist = distToSegment(lx, ly, px, py, x, y)
                    if (dist < bestDist) { bestDist = dist; bestCode = tr.code }
                }
                px = x; py = y; hasPrev = true
            }
            if (d != RailDataRules.NONE && d != a) {
                val x = g.xAt(si)
                val y = g.yAt((d + delay).toDouble())
                if (hasPrev) {
                    val dist = distToSegment(lx, ly, px, py, x, y)
                    if (dist < bestDist) { bestDist = dist; bestCode = tr.code }
                }
                px = x; py = y; hasPrev = true
            }
            i += 3
        }
    }
    return bestCode
}

private fun distToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax
    val dy = by - ay
    val len2 = dx * dx + dy * dy
    var t = if (len2 <= 1e-6f) 0f else ((px - ax) * dx + (py - ay) * dy) / len2
    t = t.coerceIn(0f, 1f)
    return hypot(px - (ax + dx * t), py - (ay + dy * t))
}

// MARK: - 图例

@Composable
private fun RailLegend(line: RailLine) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.width(17.dp).height(2.dp).background(RailLineColor))
            BasicText("列车运行线", style = textStyle(p.textSecondary, 11))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(RailDotColor))
            BasicText("在途位置", style = textStyle(p.textSecondary, 11))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Canvas(Modifier.width(16.dp).height(2.dp)) {
                drawLine(
                    RailNowColor,
                    Offset(0f, size.height / 2), Offset(size.width, size.height / 2),
                    strokeWidth = 1.6f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f), 0f)
                )
            }
            BasicText("当前时刻", style = textStyle(p.textSecondary, 11))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.width(17.dp).height(2.dp).background(RailLineColor.copy(alpha = 0.35f)))
            BasicText("已通过区段", style = textStyle(p.textSecondary, 11))
        }
    }
}

// MARK: - 已选列车详情卡

@Composable
private fun RailDetailCard(store: AppStore, line: RailLine, selectedCode: String) {
    val p = LocalPalette.current
    val train = line.displayTrains.firstOrNull { it.code == selectedCode }
    if (train == null) {
        Panel {
            BasicText("SELECTED SERVICE · 已选列车", style = textStyle(p.textMuted, 10, FontWeight.SemiBold, letterSpacing = 1.2f))
            Spacer(Modifier.height(6.dp))
            BasicText(
                "点击运行图中的一条线或一个在途圆点，这里会显示它的到开时刻与停站。",
                style = textStyle(p.textSecondary, 12)
            )
        }
        return
    }
    val nowMin = LocalDemoRules.minuteOfMs(store.timetableNowMs)
    val delay = store.railBoard.delays[train.code] ?: 0
    val flat = train.flat
    val n = RailDataRules.stopCount(flat)
    val state = RailDataRules.trainState(flat, nowMin, delay)
    val dir = RailDataRules.direction(flat)
    val firstIdx = RailDataRules.stopIdx(flat, 0)
    val lastIdx = RailDataRules.stopIdx(flat, n - 1)
    val firstStation = line.stations.getOrElse(firstIdx) { "—" }
    val lastStation = line.stations.getOrElse(lastIdx) { "—" }
    val firstDep = RailDataRules.stopDep(flat, 0).let { if (it != RailDataRules.NONE) it else RailDataRules.stopArr(flat, 0) }
    val lastArr = RailDataRules.stopArr(flat, n - 1).let { if (it != RailDataRules.NONE) it else RailDataRules.stopDep(flat, n - 1) }
    val typeLabel = RailDataRules.typeLabel(line.type, store.railData?.meta?.typeLabels)

    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(
                "SELECTED SERVICE · 已选列车",
                style = textStyle(p.textMuted, 10, FontWeight.SemiBold, letterSpacing = 1.2f)
            )
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(
                    train.code,
                    style = textStyle(p.gold, 22, FontWeight.Bold, mono = true),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BasicText(
                    "$typeLabel · $dir · ${line.name}",
                    style = textStyle(p.textSecondary, 11),
                    modifier = Modifier.padding(bottom = 3.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (train.rawNo != train.code) {
                BasicText(
                    "原表车次名 ${train.rawNo}（内部时刻变体后缀已合并显示）",
                    style = textStyle(p.textMuted, 10)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(firstStation, style = textStyle(p.textPrimary, 13, FontWeight.Medium), maxLines = 1)
                BasicText("→", style = textStyle(p.gold, 13, FontWeight.SemiBold))
                BasicText(lastStation, style = textStyle(p.textPrimary, 13, FontWeight.Medium), maxLines = 1)
            }
            // 状态 pill + 晚点 tag
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DemoStatusPill(DemoStatus(state.key, state.label, state.colorKey))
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
            // 四格 KV：始发 / 终到 / 停站 / 当前推算
            val startText = if (firstDep == RailDataRules.NONE) "—" else RailDataRules.clockLabel(firstDep)
            val endText = if (lastArr == RailDataRules.NONE) "—" else RailDataRules.clockLabel(lastArr)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DetailCell("始发", startText, p, Modifier.weight(1f))
                    DetailCell("终到", endText, p, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DetailCell("停站", "$n 站", p, Modifier.weight(1f))
                    DetailCell("当前推算", state.label, p, Modifier.weight(1f))
                }
            }
            // 模拟晚点 +10 分 / 恢复正点
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(onClick = { store.railDelayTrain(train.code, 10) }) {
                    BasicText("模拟晚点 +10 分", style = textStyle(p.textPrimary, 12, FontWeight.SemiBold))
                }
                GlassButton(onClick = { store.railClearDelay(train.code) }) {
                    BasicText("恢复正点", style = textStyle(p.textSecondary, 12, FontWeight.SemiBold))
                }
            }
            // 停站明细
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText("停站时刻", style = textStyle(p.textMuted, 10, FontWeight.SemiBold, letterSpacing = 1.0f))
                if (n >= 6 && n <= 40) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (k in 0 until n) RailStopRow(flat, k, line, delay, p)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (k in 0 until n) RailStopRow(flat, k, line, delay, p)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailCell(label: String, value: String, p: Palette, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BasicText(label, style = textStyle(p.textMuted, 10))
        BasicText(value, style = textStyle(p.textPrimary, 12, FontWeight.SemiBold, mono = true), maxLines = 1)
    }
}

@Composable
private fun RailStopRow(flat: IntArray, k: Int, line: RailLine, delay: Int, p: Palette) {
    val idx = RailDataRules.stopIdx(flat, k)
    val station = line.stations.getOrElse(idx) { "—" }
    val aRaw = RailDataRules.stopArr(flat, k)
    val dRaw = RailDataRules.stopDep(flat, k)
    val a = if (aRaw != RailDataRules.NONE) aRaw + delay else null
    val d = if (dRaw != RailDataRules.NONE) dRaw + delay else null
    val label = when {
        a != null && d != null && a == d -> RailDataRules.clockLabel(a)
        a != null && d != null -> "${RailDataRules.clockLabel(a)} / ${RailDataRules.clockLabel(d)}"
        a != null -> RailDataRules.clockLabel(a)
        d != null -> RailDataRules.clockLabel(d)
        else -> "—"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(station, style = textStyle(p.textPrimary, 12, FontWeight.Medium), modifier = Modifier.weight(1f))
        BasicText(label, style = textStyle(p.textSecondary, 11, mono = true))
    }
}

@Composable
private fun RailEmptyLineCard(store: AppStore, line: RailLine, onOpenPicker: () -> Unit) {
    val p = LocalPalette.current
    Panel(padding = 18.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BasicText("该线路在离线包中无可绘站序 / 不足 2 站", style = textStyle(p.textPrimary, 15, FontWeight.SemiBold))
            BasicText(
                "「${line.name}」有 ${line.stationCount} 个有序停站、${line.refCount} 个车次引用、${line.trainCount} 趟可绘列车；没有足够的站序和车次，不能画出运行线。",
                style = textStyle(p.textSecondary, 12)
            )
            GlassButton(onClick = onOpenPicker, tone = GlassTone.SELECTED) {
                BasicText("换一条线路", style = textStyle(p.goldSoft, 12, FontWeight.SemiBold))
            }
        }
    }
}

// MARK: - 线路选择弹层（全部 / 高速 / 普速 / 可绘 + 搜线名或站名）

private enum class RailPickerTab(val key: String, val label: String) {
    ALL("all", "全部"), HIGH("high", "高速"), NORMAL("normal", "普速"), DRAWABLE("drawable", "可绘")
}

@Composable
private fun RailPickerDialog(data: RailData, currentLine: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var tab by remember { mutableStateOf(RailPickerTab.ALL) }
    var query by remember { mutableStateOf("") }
    val meta = data.meta
    val labels = meta.typeLabels

    val filtered = remember(tab, query, data) {
        val q = query.trim().lowercase()
        if (q.isNotEmpty()) {
            data.lines.filter { l ->
                l.name.lowercase().contains(q) || l.stations.any { it.lowercase().contains(q) }
            }
        } else {
            when (tab) {
                RailPickerTab.ALL -> data.lines
                RailPickerTab.HIGH -> data.lines.filter { it.type == "high" }
                RailPickerTab.NORMAL -> data.lines.filter { it.type == "normal" }
                RailPickerTab.DRAWABLE -> data.lines.filter { it.trainCount > 0 && it.stations.size >= 2 }
            }
        }
    }
    val drawableCount = remember(data) { data.lines.count { it.trainCount > 0 && it.stations.size >= 2 } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x9902060A))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } }
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.88f)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(p.panel)
                    .border(1.dp, p.border, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .navigationBarsPadding()
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                // 头部
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicText("选择线路", style = textStyle(p.textPrimary, 20, FontWeight.Bold), modifier = Modifier.weight(1f))
                    GlassButton(onClick = onDismiss, shape = RoundedCornerShape(12.dp), horizontalPadding = 12.dp, verticalPadding = 8.dp) {
                        BasicText("✕", style = textStyle(p.textSecondary, 15, FontWeight.SemiBold))
                    }
                }
                // 类别 Tab
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val tabs = listOf(
                        RailPickerTab.ALL to meta.lines,
                        RailPickerTab.HIGH to meta.high,
                        RailPickerTab.NORMAL to meta.normal,
                        RailPickerTab.DRAWABLE to drawableCount
                    )
                    for ((t, count) in tabs) {
                        val active = t == tab && query.trim().isEmpty()
                        GlassButton(
                            onClick = { tab = t; query = "" },
                            tone = if (active) GlassTone.SELECTED else GlassTone.NEUTRAL,
                            horizontalPadding = 12.dp,
                            verticalPadding = 7.dp
                        ) {
                            BasicText(
                                "${t.label} $count",
                                style = textStyle(if (active) p.goldSoft else p.textSecondary, 12, FontWeight.SemiBold)
                            )
                        }
                    }
                }
                // 搜索框
                val shape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .background(if (p.isDark) p.panelRaised else p.panel, shape)
                        .border(1.dp, p.border, shape)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = textStyle(p.textPrimary, 13, FontWeight.Medium),
                        cursorBrush = SolidColor(p.gold),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    BasicText(
                                        "搜线路名或站名，如 京沪 / 上海虹桥",
                                        style = textStyle(p.textMuted, 12)
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }
                // 命中提示
                val q = query.trim()
                BasicText(
                    if (q.isNotEmpty()) "跨类别搜索「$q」：命中 ${filtered.size} 条"
                    else "${filtered.size} 条线路",
                    style = textStyle(p.textMuted, 11),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
                )
                // 列表
                if (filtered.isEmpty()) {
                    BasicText(
                        if (q.isNotEmpty()) "没有找到名称或站名包含「$q」的线路。试试换一个关键字。" else "该类别暂无线路。",
                        style = textStyle(p.textSecondary, 12),
                        modifier = Modifier.padding(18.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.name }) { l ->
                            RailPickerCard(l, labels, l.name == currentLine) { onSelect(l.name) }
                        }
                        item { Spacer(Modifier.height(8.dp)) }
                    }
                }
                // 底部统计
                BasicText(
                    "共 ${meta.lines} 条线路：高速铁路 ${meta.high} 条、普速铁路 ${meta.normal} 条、普高共线 ${meta.mixed} 条 · 可绘 $drawableCount 条",
                    style = textStyle(p.textMuted, 10),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun RailPickerCard(line: RailLine, labels: Map<String, String>, active: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) p.gold.copy(alpha = if (p.isDark) 0.14f else 0.10f) else Color.Transparent)
            .border(1.dp, if (active) p.gold.copy(alpha = 0.55f) else p.border, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(
                line.name,
                style = textStyle(if (active) p.goldSoft else p.textPrimary, 14, FontWeight.SemiBold),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (active) {
                BasicText("当前", style = textStyle(p.gold, 10, FontWeight.SemiBold))
            }
        }
        BasicText(
            "${RailDataRules.typeLabel(line.type, labels)} · ${line.km} km · ${line.stationCount} 站 · " +
                if (line.trainCount > 0) "${line.displayTrains.size} 列可绘（原表 ${line.trainCount} 条）" else "暂无可绘车次",
            style = textStyle(p.textSecondary, 11)
        )
    }
}
