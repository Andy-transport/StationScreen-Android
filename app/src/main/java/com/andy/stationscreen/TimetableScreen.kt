package com.andy.stationscreen

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/// 03 运行时刻：时间—空间运行图（横轴时间、纵轴车站、斜线=列车、横段=停站、竖虚线=当前推演时刻）。
/// 本地演示推演，独立副本（自己的车站 / 线路 / 选中车次 / 晚点 / 虚拟时钟），不联动大屏或位置板块。
@Composable
fun TimetableScreen(store: AppStore) {
    val p = LocalPalette.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val board = store.timetable
    val nowMs = store.timetableNowMs
    val routes = LocalDemo.routesFor(board.station)
    val route = LocalDemo.routeFor(board.station, board.routeId)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 112.dp + navBottom),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            AppTopBar(store, AppStore.Mode.TIMETABLE, showStationSwitch = false, showClock = false)
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
        }

        DemoStationSwitch(board) { store.setDemoStation(AppStore.DemoKind.TIMETABLE, it) }

        DemoClockBar(AppStore.DemoKind.TIMETABLE, store, board, nowMs)

        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DemoRouteTabs(routes, route.id) { store.setDemoRoute(AppStore.DemoKind.TIMETABLE, it) }
                BasicText(route.note, style = textStyle(p.textSecondary, 11, FontWeight.Medium))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BasicText("视图缩放", style = textStyle(p.textMuted, 10))
                    val zoomIndex = when {
                        board.zoom >= 1.9f -> 2
                        board.zoom >= 1.4f -> 1
                        else -> 0
                    }
                    DemoSegmented(listOf("全程", "1.5×", "2×"), zoomIndex, { idx ->
                        store.setTimetableZoom(when (idx) { 1 -> 1.5f; 2 -> 2f; else -> 1f })
                    })
                    Spacer(Modifier.weight(1f))
                    BasicText("横轴=时间 · 纵轴=车站", style = textStyle(p.textMuted, 10))
                }
            }
        }

        Panel(padding = 8.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DiagramChart(store, route, board, nowMs)
                DemoLegendRow(route, board.selected) { store.selectDemoTrain(AppStore.DemoKind.TIMETABLE, it) }
                BasicText(
                    "横轴 = 时间（从左到右） · 每一条斜线 = 一趟列车 · 横段 = 停站 · 竖虚线 = 当前推演时刻",
                    style = textStyle(p.textMuted, 10),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        DemoDetailCard(AppStore.DemoKind.TIMETABLE, store, board, route, nowMs, showTimeline = true)

        BasicText(
            "运行线为本地演示推演时刻（非真实车次时刻），不代表真实车次时刻。点击「模拟晚点」只改动本板块的当前副本。",
            style = textStyle(p.textMuted, 11),
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

private data class ChartGeometry(
    val W: Float,
    val H: Float,
    val L: Float,
    val R: Float,
    val T: Float,
    val B: Float,
    val start: Double,
    val end: Double,
    val n: Int,
    val yAt: (Int) -> Float,
    val xAt: (Double) -> Float
)

private fun diagramWindow(route: DemoRoute, board: AppStore.DemoBoard, nowMin: Double, panCenterMin: Double?): Triple<Double, Double, Double> {
    val full = LocalDemoRules.diagramTimes(route, board.delays)
    val fullSpan = max(180, full.second - full.first).toDouble()
    val zoom = board.zoom.coerceIn(1f, 2f).toDouble().let { if (it < 1.2) 1.0 else it }
    var start = full.first.toDouble()
    var end = full.second.toDouble()
    if (zoom > 1.001) {
        val half = fullSpan / zoom / 2.0
        val c = (panCenterMin ?: nowMin)
            .coerceIn(full.first + half, full.second - half)
        start = max(full.first.toDouble(), c - half)
        end = min(full.second.toDouble(), c + half)
    }
    return Triple(start, end, zoom)
}

@Composable
private fun DiagramChart(store: AppStore, route: DemoRoute, board: AppStore.DemoBoard, nowMs: Long) {
    val p = LocalPalette.current
    val nowMin = LocalDemoRules.minuteOfMs(nowMs)
    val (start, end, zoom) = diagramWindow(route, board, nowMin, store.timetableCenterMin)
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    }
    val monoPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("monospace", Typeface.BOLD) }
    }
    val routeState = rememberUpdatedState(route)
    val delayState = rememberUpdatedState(board.delays)
    val selectedState = rememberUpdatedState(board.selected)
    val windowState = rememberUpdatedState(Triple(start, end, zoom))

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.72f)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            .background(p.panelRaised.copy(alpha = if (p.isDark) 0.35f else 0.6f))
            .onSizeChanged { canvasSize = it }
            .pointerInput(route.id, board.station) {
                detectTapGestures { tap ->
                    val sz = canvasSize
                    if (sz.width > 0 && sz.height > 0) {
                        val geo = chartGeometry(routeState.value, sz.width.toFloat(), sz.height.toFloat(), windowState.value.first, windowState.value.second, this)
                        val hit = hitTestTrain(geo, routeState.value, delayState.value, tap)
                        if (hit != null) store.selectDemoTrain(AppStore.DemoKind.TIMETABLE, hit)
                    }
                }
            }
            .pointerInput(route.id, zoom) {
                if (zoom > 1.001) {
                    detectHorizontalDragGestures { _, dragAmount ->
                        val current = windowState.value
                        val full = LocalDemoRules.diagramTimes(routeState.value, delayState.value)
                        val fullSpan = max(180, full.second - full.first).toDouble()
                        val span = current.second - current.first
                        val plotW = (canvasSize.width - 62.dp.toPx() - 10.dp.toPx()).coerceAtLeast(1f)
                        if (plotW > 0) {
                            val centerNow = (current.first + current.second) / 2
                            val deltaMin = -dragAmount / plotW * span
                            val half = span / 2
                            val nextC = (centerNow + deltaMin).coerceIn(full.first + half, full.second - half)
                            store.updateTimetableCenterMin(nextC)
                        }
                    }
                }
            }
    ) {
        val W = size.width
        val H = size.height
        val geo = chartGeometry(route, W, H, start, end, this)
        drawDiagram(geo, route, board, nowMin, paint, monoPaint, p)
    }
}

private fun chartGeometry(route: DemoRoute, W: Float, H: Float, start: Double, end: Double, scope: androidx.compose.ui.unit.Density): ChartGeometry {
    val d = scope
    val L = with(d) { 62.dp.toPx() }
    val R = with(d) { 10.dp.toPx() }
    val T = with(d) { 22.dp.toPx() }
    val B = with(d) { 18.dp.toPx() }
    val n = route.stations.size
    val span = max(1.0, end - start)
    return ChartGeometry(
        W = W, H = H, L = L, R = R, T = T, B = B, start = start, end = end, n = n,
        yAt = { i -> T + if (n <= 1) 0f else i * (H - T - B) / (n - 1) },
        xAt = { m -> L + ((m - start) / span).toFloat() * (W - L - R) }
    )
}

private fun hitTestTrain(geo: ChartGeometry, route: DemoRoute, delays: Map<String, Int>, tap: Offset): String? {
    var bestId: String? = null
    var bestDist = Float.MAX_VALUE
    val threshold = (geo.W / 1120f) * 46f + 22f
    for (train in route.trains) {
        val delay = delays[train.id] ?: 0
        val pts = train.stops.flatMap { s ->
            val list = ArrayList<Pair<Double, Int>>()
            s.arr?.let { list.add(Pair((it + delay).toDouble(), s.index)) }
            s.dep?.let { list.add(Pair((it + delay).toDouble(), s.index)) }
            list
        }.sortedBy { it.first }
        if (pts.isEmpty()) continue
        for (k in 1 until pts.size) {
            val ax = geo.xAt(pts[k - 1].first); val ay = geo.yAt(pts[k - 1].second)
            val bx = geo.xAt(pts[k].first); val by = geo.yAt(pts[k].second)
            val dist = distToSegment(tap.x, tap.y, ax, ay, bx, by)
            if (dist < bestDist) { bestDist = dist; bestId = train.id }
        }
        // 标签命中（车次标签放在线起点附近）
        val span = geo.end - geo.start
        val labelTime = max(pts.first().first, geo.start + span * 0.028)
        if (labelTime <= pts.last().first + 1e-6) {
            for (k in 1 until pts.size) {
                val (t0, i0) = pts[k - 1]; val (t1, i1) = pts[k]
                if (labelTime >= t0 && labelTime <= t1 && t1 > t0) {
                    val pr = (labelTime - t0) / (t1 - t0)
                    val lx = geo.xAt(labelTime)
                    val ly = geo.yAt((i0 + (i1 - i0) * pr).toInt())
                    val d = hypot(tap.x - lx, tap.y - (ly - 16f))
                    if (d < threshold * 0.9f && d < bestDist) { bestDist = d; bestId = train.id }
                    break
                }
            }
        }
    }
    return if (bestDist <= threshold) bestId else null
}

private fun distToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax
    val dy = by - ay
    val len2 = dx * dx + dy * dy
    var t = if (len2 <= 1e-6f) 0f else ((px - ax) * dx + (py - ay) * dy) / len2
    t = t.coerceIn(0f, 1f)
    return hypot(px - (ax + dx * t), py - (ay + dy * t))
}

private fun DrawScope.drawDiagram(
    geo: ChartGeometry,
    route: DemoRoute,
    board: AppStore.DemoBoard,
    nowMin: Double,
    paint: Paint,
    monoPaint: Paint,
    p: Palette
) {
    val L = geo.L; val R = geo.R; val T = geo.T; val B = geo.B; val W = geo.W; val H = geo.H
    val span = geo.end - geo.start
    val accent = p.gold

    // 刻度与网格
    val tickStep = when {
        span > 600 -> 90.0
        span > 360 -> 60.0
        span > 180 -> 30.0
        else -> 15.0
    }
    var t = ceil(geo.start / tickStep) * tickStep
    val gridAlpha = 0.10f
    // 细网格（每 15 分）
    var minor = ceil(geo.start / 15.0) * 15.0
    while (minor <= geo.end + 1e-6) {
        val x = geo.xAt(minor)
        val isHour = (minor % 60.0).toInt() == 0
        drawLine(
            accent.copy(alpha = if (isHour) gridAlpha else gridAlpha * 0.45f),
            Offset(x, T - 4.dp.toPx()), Offset(x, H - B), strokeWidth = 1f
        )
        minor += 15.0
    }
    // 时间标签
    paint.textSize = 8.5.dp.toPx()
    paint.color = android.graphics.Color.argb(255, (p.textMuted.red * 255).toInt(), (p.textMuted.green * 255).toInt(), (p.textMuted.blue * 255).toInt())
    paint.textAlign = Paint.Align.CENTER
    while (t <= geo.end + 1e-6) {
        drawContext.canvas.nativeCanvas.drawText(LocalDemoRules.minuteLabel(t), geo.xAt(t), T - 8.dp.toPx(), paint)
        t += tickStep
    }

    // 车站横线 + 站名
    for (i in 0 until geo.n) {
        val y = geo.yAt(i)
        drawLine(accent.copy(alpha = 0.16f), Offset(L, y), Offset(W - R, y), strokeWidth = 1f)
        drawCircle(p.panel, radius = 3.2.dp.toPx(), center = Offset(L, y))
        drawCircle(p.gold, radius = 3.2.dp.toPx(), center = Offset(L, y), style = Stroke(1.2.dp.toPx()))
        val st = route.stations[i]
        paint.textAlign = Paint.Align.RIGHT
        paint.textSize = 10.dp.toPx()
        paint.color = android.graphics.Color.argb(255, (p.textPrimary.red * 255).toInt(), (p.textPrimary.green * 255).toInt(), (p.textPrimary.blue * 255).toInt())
        drawContext.canvas.nativeCanvas.drawText(st.name, L - 7.dp.toPx(), y + 3.5.dp.toPx(), paint)
        paint.textSize = 7.5.dp.toPx()
        paint.color = android.graphics.Color.argb(255, (p.textMuted.red * 255).toInt(), (p.textMuted.green * 255).toInt(), (p.textMuted.blue * 255).toInt())
        drawContext.canvas.nativeCanvas.drawText(st.sub, L - 7.dp.toPx(), y + 14.dp.toPx(), paint)
    }

    // 列车线
    clipRect(left = L, top = T - 2.dp.toPx(), right = W - R, bottom = H - B) {
        for (train in route.trains) {
            val delay = board.delays[train.id] ?: 0
            val selected = board.selected == train.id
            val color = demoDelayColor(p, train, delay)
            val pts = train.stops.flatMap { s ->
                val list = ArrayList<Pair<Double, Int>>()
                s.arr?.let { list.add(Pair((it + delay).toDouble(), s.index)) }
                s.dep?.let { list.add(Pair((it + delay).toDouble(), s.index)) }
                list
            }.sortedBy { it.first }
            if (pts.size < 2) continue
            val path = Path()
            pts.forEachIndexed { idx, (mm, si) ->
                val x = geo.xAt(mm); val y = geo.yAt(si)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            if (selected) {
                drawPath(path, color.copy(alpha = 0.22f), style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            drawPath(
                path, if (selected) color else color.copy(alpha = 0.86f),
                style = Stroke(width = (if (selected) 2.4.dp.toPx() else 1.5.dp.toPx()), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            // 起终点圆点
            listOf(pts.first(), pts.last()).forEach { (mm, si) ->
                drawCircle(color, radius = (if (selected) 3.6.dp.toPx() else 2.6.dp.toPx()), center = Offset(geo.xAt(mm), geo.yAt(si)))
            }
            // 车次标签
            val labelTime = max(pts.first().first, geo.start + span * 0.028)
            if (labelTime <= pts.last().first + 1e-6) {
                for (k in 1 until pts.size) {
                    val (t0, i0) = pts[k - 1]; val (t1, i1) = pts[k]
                    if (labelTime >= t0 && labelTime <= t1) {
                        val pr = if (t1 == t0) 1.0 else (labelTime - t0) / (t1 - t0)
                        val lx = geo.xAt(labelTime)
                        val ly = geo.yAt((i0 + (i1 - i0) * pr).toInt())
                        drawTrainLabel(train.id, lx, ly, color, selected, p, monoPaint, geo)
                        break
                    }
                }
            }
        }

        // 当前时刻竖虚线
        if (nowMin >= geo.start && nowMin <= geo.end) {
            val nx = geo.xAt(nowMin)
            drawLine(
                accent, Offset(nx, T - 5.dp.toPx()), Offset(nx, H - B),
                strokeWidth = 1.4.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
            )
            val bw = 46.dp.toPx(); val bh = 17.dp.toPx()
            val bx = (nx - bw / 2).coerceIn(L + 2.dp.toPx(), W - R - bw - 2.dp.toPx())
            val by = 2.dp.toPx()
            drawRoundRect(accent, Offset(bx, by), Size(bw, bh), CornerRadius(3.dp.toPx()))
            monoPaint.textSize = 9.5.dp.toPx()
            monoPaint.color = android.graphics.Color.argb(255, 20, 16, 8)
            monoPaint.textAlign = Paint.Align.CENTER
            drawContext.canvas.nativeCanvas.drawText(LocalDemoRules.minuteLabel(nowMin), bx + bw / 2, by + bh * 0.72f, monoPaint)
        }
    }
}

private fun DrawScope.drawTrainLabel(
    id: String, x: Float, y: Float, color: Color, selected: Boolean,
    p: Palette, paint: Paint, geo: ChartGeometry
) {
    val bw = (id.length * 6.2.dp.toPx() + 12.dp.toPx())
    val bh = 15.dp.toPx()
    val left = (x - 24.dp.toPx()).coerceIn(geo.L + 3.dp.toPx(), geo.W - geo.R - bw - 2.dp.toPx())
    val top = (y - 21.dp.toPx()).coerceIn(geo.T + 2.dp.toPx(), geo.H - geo.B - bh - 2.dp.toPx())
    drawRoundRect(
        Color(0xE0080D12), Offset(left, top), Size(bw, bh), CornerRadius(2.5.dp.toPx())
    )
    drawRoundRect(
        color.copy(alpha = if (selected) 0.75f else 0.30f),
        Offset(left, top), Size(bw, bh), CornerRadius(2.5.dp.toPx()),
        style = Stroke(1.dp.toPx())
    )
    paint.textSize = 8.5.dp.toPx()
    paint.textAlign = Paint.Align.LEFT
    paint.color = android.graphics.Color.argb(255, (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())
    drawContext.canvas.nativeCanvas.drawText(id, left + 5.dp.toPx(), top + bh * 0.74f, paint)
}
