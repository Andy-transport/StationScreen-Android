package com.andy.stationscreen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/// 04 列车位置：同一份本地推演时刻表落到线路上——可切换「线路示意」或可拖动的「卫星底图」。
/// 卫星只更换底图：站点为近似演示坐标、连线为站点间直线示意，列车位置仍是本地推演，非真实列车定位。
@Composable
fun PositionScreen(store: AppStore) {
    val p = LocalPalette.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val board = store.position
    val nowMs = store.positionNowMs
    val routes = LocalDemo.routesFor(board.station)
    val route = LocalDemo.routeFor(board.station, board.routeId)
    val sat = board.mapMode == "satellite"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = BottomNavContentClearance + navBottom),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            AppTopBar(store, AppStore.Mode.POSITION, showStationSwitch = false, showClock = false)
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
        }

        DemoStationSwitch(board) { store.setDemoStation(AppStore.DemoKind.POSITION, it) }

        DemoClockBar(AppStore.DemoKind.POSITION, store, board, nowMs)

        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DemoRouteTabs(routes, route.id) { store.setDemoRoute(AppStore.DemoKind.POSITION, it) }
                BasicText(route.note, style = textStyle(p.textSecondary, 11, FontWeight.Medium))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BasicText("底图", style = textStyle(p.textMuted, 10))
                    DemoSegmented(
                        listOf("线路示意", "卫星底图"),
                        if (sat) 1 else 0,
                        { idx -> store.setPositionMapMode(if (idx == 1) "satellite" else "schematic") }
                    )
                }
            }
        }

        Panel(padding = 10.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(
                            if (sat) "SATELLITE BASE · ${route.short} · 本地演示" else "ROUTE SCHEMATIC · ${route.short}",
                            style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.8f)
                        )
                        BasicText(route.name, style = textStyle(p.textPrimary, 18, FontWeight.Bold))
                        BasicText(
                            if (sat) "卫星底图可拖动、双指缩放；站点为近似演示坐标，线路为站点间直线示意。"
                            else route.note,
                            style = textStyle(p.textSecondary, 11)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(p.panelRaised)
                            .border(1.dp, p.border, RoundedCornerShape(50))
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        BasicText(
                            LocalDemoRules.clockText(nowMs, true),
                            style = textStyle(p.gold, 12, FontWeight.SemiBold, mono = true)
                        )
                    }
                }

                if (sat) {
                    SatelliteMap(store, route, board, nowMs)
                } else {
                    SchematicMap(store, route, board, nowMs)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LegendDot(p.green, "运行中")
                    LegendDot(p.cyan, "停站中")
                    LegendDot(p.blue, "候车")
                    LegendDot(p.demoOrange(), "晚点")
                }
                BasicText(
                    if (sat) "底图 © Esri · 演示叠加层 · 非真实列车定位 · 逐秒更新"
                    else "线路示意 · 位置随本板块时钟逐秒更新",
                    style = textStyle(p.textMuted, 10)
                )
            }
        }

        PositionSide(store, route, board, nowMs)

        BasicText(
            "所有列车位置均为根据演示时刻表插值得到的推演位置，不代表真实列车所在位置。" +
                if (sat) "卫星底图仅使用公开影像（Esri World Imagery，需联网）：站点是近似演示坐标，线路是站点间直线示意，不代表实际铁路走向；列车标记仍是本地推演，不是真实列车定位。移动、双指缩放只改变视野。"
                else "线路形状只是示意，不是比例地图。",
            style = textStyle(p.textMuted, 11),
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.width(7.dp).height(7.dp).clip(RoundedCornerShape(50)).background(color))
        BasicText(label, style = textStyle(p.textMuted, 10))
    }
}

// MARK: - 侧栏：本线列车列表 + 选中详情卡

@Composable
private fun PositionSide(store: AppStore, route: DemoRoute, board: AppStore.DemoBoard, nowMs: Long) {
    val p = LocalPalette.current
    val nowMin = LocalDemoRules.minuteOfMs(nowMs)
    val sortedTrains = route.trains.withIndex().map { (i, t) ->
        val delay = board.delays[t.id] ?: 0
        val info = LocalDemoRules.trainPositionInfo(t, nowMin, delay)
        Quad(t, if (info != null) 0 else 1, i)
    }.sortedWith(compareBy<Quad> { it.rank }.thenBy { it.order }).map { it.train }

    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(
                        "ON THE LINE · 本线列车",
                        style = textStyle(p.textMuted, 10, FontWeight.SemiBold, letterSpacing = 1.0f)
                    )
                    BasicText("列车位置", style = textStyle(p.textPrimary, 16, FontWeight.Bold))
                }
                MicroBadge("本地推演", p.textMuted)
            }
            for (t in sortedTrains) {
                val delay = board.delays[t.id] ?: 0
                val status = LocalDemoRules.routeStatus(t, nowMin, delay)
                val active = board.selected == t.id
                val color = demoDelayColor(p, t, delay)
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    tone = if (active) GlassTone.SELECTED else GlassTone.NEUTRAL,
                    onClick = { store.selectDemoTrain(AppStore.DemoKind.POSITION, t.id) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.width(8.dp).height(8.dp).clip(RoundedCornerShape(50)).background(color))
                        BasicText(
                            t.number,
                            style = textStyle(if (active) p.goldSoft else p.textPrimary, 13, FontWeight.Bold, mono = true)
                        )
                        BasicText(
                            "${t.origin} → ${t.destination}",
                            style = textStyle(p.textSecondary, 11),
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        BasicText(
                            status.label,
                            style = textStyle(demoStatusColor(p, status.colorKey), 11, FontWeight.SemiBold)
                        )
                    }
                }
            }
        }
    }

    DemoDetailCard(AppStore.DemoKind.POSITION, store, board, route, nowMs, showTimeline = false)
}

private data class Quad(val train: DemoTrain, val rank: Int, val order: Int)

// MARK: - 线路示意（Canvas 暗金风格，坐标来自 ROUTE_SEED.layout）

@Composable
private fun SchematicMap(store: AppStore, route: DemoRoute, board: AppStore.DemoBoard, nowMs: Long) {
    val p = LocalPalette.current
    val nowMin = LocalDemoRules.minuteOfMs(nowMs)
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    }
    val monoPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("monospace", Typeface.BOLD) }
    }
    val routeState = rememberUpdatedState(route)
    val boardState = rememberUpdatedState(board)
    val nowState = rememberUpdatedState(nowMs)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.78f)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0A0E13))
            .border(1.dp, p.border, RoundedCornerShape(10.dp))
            .onSizeChanged { canvasSize = it }
            .pointerInput(route.id, board.station) {
                detectTapGestures { tap ->
                    val sz = canvasSize
                    if (sz.width <= 0) return@detectTapGestures
                    val r = routeState.value
                    val b = boardState.value
                    val geom = schematicGeometry(r, sz.width.toFloat(), sz.height.toFloat())
                    val nm = LocalDemoRules.minuteOfMs(nowState.value)
                    val hit = hitTestSchematic(geom, r, b, nm, tap, this)
                    if (hit != null) store.selectDemoTrain(AppStore.DemoKind.POSITION, hit)
                }
            }
    ) {
        val geom = schematicGeometry(route, size.width, size.height)
        drawSchematic(geom, route, board, nowMin, paint, monoPaint, p)
    }
}

private data class SchematicGeometry(
    val ox: Float, val oy: Float, val s: Float
) {
    fun px(pt: DemoPoint) = Offset(ox + pt.x * s, oy + pt.y * s)
}

private fun schematicGeometry(route: DemoRoute, W: Float, H: Float): SchematicGeometry {
    val s = min(W / 1040f, H / 480f)
    val ox = (W - 1040f * s) / 2f
    val oy = (H - 480f * s) / 2f
    return SchematicGeometry(ox, oy, s)
}

private fun trainMarkerPoint(geom: SchematicGeometry, route: DemoRoute, info: DemoPositionInfo): Offset {
    val layout = route.layout
    return if (info.phase == "running" && info.from in layout.indices && info.to in layout.indices) {
        val a = geom.px(layout[info.from])
        val b = geom.px(layout[info.to])
        Offset(a.x + (b.x - a.x) * info.progress, a.y + (b.y - a.y) * info.progress)
    } else {
        layout.getOrNull(info.idx)?.let { geom.px(it) } ?: Offset.Zero
    }
}

private fun schematicMarkerData(geom: SchematicGeometry, route: DemoRoute, board: AppStore.DemoBoard, nowMin: Double): List<Triple<DemoTrain, DemoPositionInfo, Offset>> {
    val list = ArrayList<Triple<DemoTrain, DemoPositionInfo, Offset>>()
    for (t in route.trains) {
        val delay = board.delays[t.id] ?: 0
        val info = LocalDemoRules.trainPositionInfo(t, nowMin, delay) ?: continue
        list.add(Triple(t, info, trainMarkerPoint(geom, route, info)))
    }
    return list
}

private fun hitTestSchematic(
    geom: SchematicGeometry, route: DemoRoute, board: AppStore.DemoBoard, nowMin: Double,
    tap: Offset, scope: androidx.compose.ui.unit.Density
): String? {
    val threshold = with(scope) { 26.dp.toPx() }
    var best: String? = null
    var bestD = Float.MAX_VALUE
    for ((t, _, pos) in schematicMarkerData(geom, route, board, nowMin)) {
        val d = hypot(tap.x - pos.x, tap.y - pos.y)
        if (d < bestD) { bestD = d; best = t.id }
    }
    return if (bestD <= threshold) best else null
}

private fun DrawScope.drawSchematic(
    geom: SchematicGeometry, route: DemoRoute, board: AppStore.DemoBoard, nowMin: Double,
    paint: Paint, monoPaint: Paint, p: Palette
) {
    val accent = p.gold
    val layout = route.layout
    if (layout.isEmpty()) return
    val pts = layout.map { geom.px(it) }

    // 线路示意折线
    val path = Path()
    pts.forEachIndexed { i, o -> if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
    drawPath(path, accent.copy(alpha = 0.45f), style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path, accent.copy(alpha = 0.14f), style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

    // 站点
    for (i in route.stations.indices) {
        val o = pts.getOrNull(i) ?: continue
        val dup = (0 until i).any { j -> j < pts.size && kotlin.math.abs(pts[j].x - o.x) < 1f && kotlin.math.abs(pts[j].y - o.y) < 1f }
        if (dup) continue
        val st = route.stations[i]
        if (i < layout.size) {
            // 站名放在下方（design y < 190）或上方
        }
        val designY = layout.getOrNull(i)?.y ?: 0f
        val below = designY < 190f
        drawCircle(Color(0xBF080D12), radius = 9.dp.toPx(), center = o)
        drawCircle(accent.copy(alpha = 0.30f), radius = 9.dp.toPx(), center = o, style = Stroke(1.dp.toPx()))
        drawCircle(p.panel, radius = 4.dp.toPx(), center = o)
        drawCircle(accent, radius = 4.dp.toPx(), center = o, style = Stroke(1.6.dp.toPx()))
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 9.5.dp.toPx()
        paint.color = android.graphics.Color.argb(255, (p.textPrimary.red * 255).toInt(), (p.textPrimary.green * 255).toInt(), (p.textPrimary.blue * 255).toInt())
        val nameY = if (below) o.y + 19.dp.toPx() else o.y - 12.dp.toPx()
        drawContext.canvas.nativeCanvas.drawText(st.name, o.x, nameY, paint)
        paint.textSize = 7.dp.toPx()
        paint.color = android.graphics.Color.argb(255, (p.textMuted.red * 255).toInt(), (p.textMuted.green * 255).toInt(), (p.textMuted.blue * 255).toInt())
        val subY = if (below) nameY + 10.dp.toPx() else nameY - 10.dp.toPx()
        drawContext.canvas.nativeCanvas.drawText(st.sub, o.x, subY, paint)
    }

    // 列车标记（同站多车沿 y 方向错开）
    val stackCount = HashMap<Int, Int>()
    for ((t, info, base) in schematicMarkerData(geom, route, board, nowMin)) {
        var dy = 0f
        if (info.phase != "running") {
            val key = (base.x * 10 + base.y).roundToInt()
            val same = stackCount.getOrPut(key) { 0 }
            stackCount[key] = same + 1
            if (same > 0) {
                val factor = if (same % 2 == 1) 1 else -1
                dy = factor * ceil(same / 2f) * 19.dp.toPx()
            }
        }
        val pos = Offset(base.x, base.y + dy)
        val delay = board.delays[t.id] ?: 0
        val color = demoDelayColor(p, t, delay)
        val selected = board.selected == t.id

        // 标记圆点
        if (selected) drawCircle(color.copy(alpha = 0.30f), radius = 10.dp.toPx(), center = pos)
        drawCircle(Color(0xE0080D12), radius = 6.5.dp.toPx(), center = pos)
        drawCircle(color, radius = 4.2.dp.toPx(), center = pos)
        drawCircle(Color.White.copy(alpha = if (selected) 0.85f else 0.25f), radius = 6.5.dp.toPx(), center = pos, style = Stroke(if (selected) 1.4.dp.toPx() else 0.8.dp.toPx()))

        // 车次 pill
        val tw = monoPaint.measureText(t.number)
        val pw = tw + 12.dp.toPx()
        val ph = 15.dp.toPx()
        var left = pos.x + 8.dp.toPx()
        if (left + pw > size.width - 2.dp.toPx()) left = pos.x - 8.dp.toPx() - pw
        val top = (pos.y - ph - 5.dp.toPx()).coerceIn(2.dp.toPx(), size.height - ph - 2.dp.toPx())
        drawRoundRect(Color(0xE6080D12), Offset(left, top), Size(pw, ph), CornerRadius(3.dp.toPx()))
        drawRoundRect(color.copy(alpha = if (selected) 0.85f else 0.35f), Offset(left, top), Size(pw, ph), CornerRadius(3.dp.toPx()), style = Stroke(1.dp.toPx()))
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 8.5.dp.toPx()
        monoPaint.color = android.graphics.Color.argb(255, (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())
        drawContext.canvas.nativeCanvas.drawText(t.number, left + 6.dp.toPx(), top + ph * 0.73f, monoPaint)
    }
}

// MARK: - 卫星底图（Esri World Imagery 瓦片 + 本地推演叠加层）

internal object TileRepository {
    private val mem = LruCache<String, Bitmap>(64)

    fun load(context: Context, url: String): ImageBitmap? {
        mem.get(url)?.let { if (!it.isRecycled) return it.asImageBitmap() }
        val dir = File(context.cacheDir, "esri_tiles").apply { runCatching { mkdirs() } }
        val file = File(dir, url.hashCode().toString() + ".tile")
        val bmp: Bitmap? = try {
            if (file.exists() && file.length() > 0) {
                BitmapFactory.decodeFile(file.absolutePath) ?: fetch(url, file)
            } else fetch(url, file)
        } catch (_: Exception) {
            null
        }
        if (bmp != null) mem.put(url, bmp)
        return bmp?.asImageBitmap()
    }

    private fun fetch(url: String, file: File): Bitmap? {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.setRequestProperty("User-Agent", "StationScreen-Android/1.0.5")
        try {
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.isEmpty()) return null
            runCatching { file.writeBytes(bytes) }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } finally {
            conn.disconnect()
        }
    }
}

@Composable
private fun SatelliteMap(store: AppStore, route: DemoRoute, board: AppStore.DemoBoard, nowMs: Long) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val key = "${board.station}:${route.id}"
    var view by remember(key) { mutableStateOf<MapView?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val bitmaps = remember(key) { mutableStateMapOf<String, ImageBitmap>() }
    val failed = remember(key) { mutableStateMapOf<String, Boolean>() }
    val viewState = rememberUpdatedState(view)
    val routeState = rememberUpdatedState(route)
    val boardState = rememberUpdatedState(board)
    val nowState = rememberUpdatedState(nowMs)

    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.BOLD) }
    }
    val monoPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("monospace", Typeface.BOLD) }
    }

    fun fitView(sz: IntSize): MapView {
        val padX = with(density) { 30.dp.toPx() }.toDouble()
        val padY = with(density) { 24.dp.toPx() }.toDouble()
        return SatelliteMath.fitBounds(
            routeState.value.stations.map { it.lat to it.lon },
            sz.width.toDouble(), sz.height.toDouble(), padX, padY
        )
    }

    LaunchedEffect(key, canvasSize) {
        if (canvasSize.width > 0 && canvasSize.height > 0 && view == null) {
            view = fitView(canvasSize)
        }
    }

    LaunchedEffect(view, canvasSize) {
        val v = view ?: return@LaunchedEffect
        if (canvasSize.width <= 0) return@LaunchedEffect
        val needed = SatelliteMath.tilesForView(v, canvasSize.width.toDouble(), canvasSize.height.toDouble())
        for (t in needed) {
            if (bitmaps.containsKey(t.url) || failed.containsKey(t.url)) continue
            val bmp = withContext(Dispatchers.IO) { TileRepository.load(context, t.url) }
            if (bmp != null) bitmaps[t.url] = bmp else failed[t.url] = true
        }
    }

    val curView = view
    val zoomText = curView?.let { SatelliteMath.zoomLabel(it.zoom) } ?: "z—"
    val statusText = when {
        bitmaps.isNotEmpty() -> "卫星影像已加载 · 叠加层为本地推演"
        failed.isNotEmpty() && curView != null -> "卫星底图暂不可用（离线或网络受限）· 可切换线路示意"
        else -> "卫星影像加载中…"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.56f)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0E141B))
            .border(1.dp, p.border, RoundedCornerShape(10.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(key) {
                    detectTapGestures { tap ->
                        val v = viewState.value ?: return@detectTapGestures
                        val sz = canvasSize
                        if (sz.width <= 0) return@detectTapGestures
                        val r = routeState.value
                        val b = boardState.value
                        val nm = LocalDemoRules.minuteOfMs(nowState.value)
                        val hit = hitTestSatellite(v, sz, r, b, nm, tap, this)
                        if (hit != null) store.selectDemoTrain(AppStore.DemoKind.POSITION, hit)
                    }
                }
                .pointerInput(key, canvasSize) {
                    detectTransformGestures { centroid, pan, zoomChange, _ ->
                        val v = viewState.value ?: return@detectTransformGestures
                        val sz = canvasSize
                        if (sz.width <= 0) return@detectTransformGestures
                        var nv = v
                        if (pan != Offset.Zero) {
                            nv = SatelliteMath.panView(nv, pan.x.toDouble(), pan.y.toDouble())
                        }
                        if (zoomChange != 1f && zoomChange > 0f) {
                            nv = SatelliteMath.zoomView(
                                nv, ln(zoomChange.toDouble()) / ln(2.0),
                                centroid.x.toDouble(), centroid.y.toDouble(),
                                sz.width.toDouble(), sz.height.toDouble()
                            )
                        }
                        view = nv
                    }
                }
        ) {
            val v = view ?: run {
                drawRect(Color(0xFF10161E))
                return@Canvas
            }
            val W = size.width
            val H = size.height

            // 瓦片
            val tiles = SatelliteMath.tilesForView(v, W.toDouble(), H.toDouble())
            for (t in tiles) {
                val bmp = bitmaps[t.url]
                val dst = IntOffset(t.left.roundToInt(), t.top.roundToInt())
                val dsz = IntSize(ceil(t.size).toInt() + 1, ceil(t.size).toInt() + 1)
                if (bmp != null) {
                    drawImage(
                        image = bmp,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(bmp.width, bmp.height),
                        dstOffset = dst,
                        dstSize = dsz,
                        filterQuality = FilterQuality.Low
                    )
                } else {
                    drawRect(Color(0xFF141B24), Offset(dst.x.toFloat(), dst.y.toFloat()), Size(dsz.width.toFloat(), dsz.height.toFloat()))
                    if (failed.containsKey(t.url)) {
                        drawRect(Color(0xFF1B232E), Offset(dst.x.toFloat(), dst.y.toFloat()), Size(dsz.width.toFloat(), dsz.height.toFloat()))
                    }
                }
            }

            // 叠加层：站点近似坐标 + 站间直线 + 列车推演点
            val route = routeState.value
            val board = boardState.value
            val nowMin = LocalDemoRules.minuteOfMs(nowState.value)
            val stationPx = route.stations.map { st ->
                val (x, y) = SatelliteMath.latLonToScreen(st.lat, st.lon, v, W.toDouble(), H.toDouble())
                Offset(x.toFloat(), y.toFloat())
            }
            if (stationPx.size > 1) {
                val path = Path()
                stationPx.forEachIndexed { i, o -> if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
                drawPath(path, p.gold.copy(alpha = 0.85f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(path, Color.Black.copy(alpha = 0.45f), style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(path, p.gold.copy(alpha = 0.85f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            // 站点 + 站名
            for (i in route.stations.indices) {
                val o = stationPx.getOrNull(i) ?: continue
                val st = route.stations[i]
                drawCircle(Color(0xCC080D12), radius = 6.dp.toPx(), center = o)
                drawCircle(p.gold, radius = 3.2.dp.toPx(), center = o, style = Stroke(1.6.dp.toPx()))
                val label = st.name
                paint.textSize = 9.5.dp.toPx()
                paint.textAlign = Paint.Align.CENTER
                val tw = paint.measureText(label)
                val ly = o.y + 15.dp.toPx()
                drawRoundRect(
                    Color(0xB3080D12), Offset(o.x - tw / 2 - 3.dp.toPx(), ly - 10.dp.toPx()),
                    Size(tw + 6.dp.toPx(), 13.dp.toPx()), CornerRadius(2.dp.toPx())
                )
                paint.color = android.graphics.Color.WHITE
                drawContext.canvas.nativeCanvas.drawText(label, o.x, ly, paint)
            }
            // 列车
            for (t in route.trains) {
                val delay = board.delays[t.id] ?: 0
                val info = LocalDemoRules.trainPositionInfo(t, nowMin, delay) ?: continue
                val base: Offset = if (info.phase == "running" && info.from in stationPx.indices && info.to in stationPx.indices) {
                    val a = stationPx[info.from]; val b = stationPx[info.to]
                    Offset(a.x + (b.x - a.x) * info.progress, a.y + (b.y - a.y) * info.progress)
                } else {
                    stationPx.getOrNull(info.idx) ?: stationPx.firstOrNull() ?: continue
                }
                val color = demoDelayColor(p, t, delay)
                val selected = board.selected == t.id
                if (selected) drawCircle(color.copy(alpha = 0.28f), radius = 10.dp.toPx(), center = base)
                drawCircle(Color(0xE6080D12), radius = 6.5.dp.toPx(), center = base)
                drawCircle(color, radius = 4.2.dp.toPx(), center = base)
                drawCircle(Color.White.copy(alpha = if (selected) 0.9f else 0.25f), radius = 6.5.dp.toPx(), center = base, style = Stroke(if (selected) 1.4.dp.toPx() else 0.8.dp.toPx()))
                val tw = monoPaint.measureText(t.number)
                val pw = tw + 12.dp.toPx()
                val ph = 15.dp.toPx()
                var left = base.x + 8.dp.toPx()
                if (left + pw > W - 2.dp.toPx()) left = base.x - 8.dp.toPx() - pw
                val top = (base.y - ph - 5.dp.toPx()).coerceIn(2.dp.toPx(), H - ph - 2.dp.toPx())
                drawRoundRect(Color(0xE6080D12), Offset(left, top), Size(pw, ph), CornerRadius(3.dp.toPx()))
                drawRoundRect(color.copy(alpha = if (selected) 0.85f else 0.35f), Offset(left, top), Size(pw, ph), CornerRadius(3.dp.toPx()), style = Stroke(1.dp.toPx()))
                monoPaint.textSize = 8.5.dp.toPx()
                monoPaint.textAlign = Paint.Align.LEFT
                monoPaint.color = android.graphics.Color.argb(255, (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())
                drawContext.canvas.nativeCanvas.drawText(t.number, left + 6.dp.toPx(), top + ph * 0.73f, monoPaint)
            }
        }

        // 读数条
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xB3080D12))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BasicText("本地推演", style = textStyle(p.goldSoft, 9, FontWeight.SemiBold))
            BasicText(
                "卫星底图 · $zoomText · 拖动平移 / 双指缩放",
                style = textStyle(Color.White.copy(alpha = 0.85f), 9)
            )
        }

        // 缩放按钮
        Column(
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.End
        ) {
            SmallMapButton("＋") {
                val v = view ?: return@SmallMapButton
                val sz = canvasSize
                if (sz.width > 0) {
                    view = SatelliteMath.zoomView(v, 1.0, sz.width / 2.0, sz.height / 2.0, sz.width.toDouble(), sz.height.toDouble())
                }
            }
            SmallMapButton("－") {
                val v = view ?: return@SmallMapButton
                val sz = canvasSize
                if (sz.width > 0) {
                    view = SatelliteMath.zoomView(v, -1.0, sz.width / 2.0, sz.height / 2.0, sz.width.toDouble(), sz.height.toDouble())
                }
            }
            SmallMapButton("全览") {
                if (canvasSize.width > 0) view = fitView(canvasSize)
            }
        }

        // 状态
        BasicText(
            statusText,
            style = textStyle(Color.White.copy(alpha = 0.78f), 9),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 8.dp, bottom = 22.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0x99080D12))
                .padding(horizontal = 7.dp, vertical = 3.dp)
        )

        // Esri 署名（显式保留）
        BasicText(
            SatelliteMath.ATTRIBUTION,
            style = textStyle(Color.White.copy(alpha = 0.82f), 8),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0x88080D12))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SmallMapButton(label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .clip(shape)
            .background(Color(0xCC0B1016))
            .border(1.dp, p.gold.copy(alpha = 0.45f), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(label, style = textStyle(p.goldSoft, 11, FontWeight.SemiBold))
    }
}

private fun hitTestSatellite(
    view: MapView, sz: IntSize, route: DemoRoute, board: AppStore.DemoBoard, nowMin: Double,
    tap: Offset, scope: androidx.compose.ui.unit.Density
): String? {
    val threshold = with(scope) { 24.dp.toPx() }
    val W = sz.width.toDouble()
    val H = sz.height.toDouble()
    val stationPx = route.stations.map { st ->
        val (x, y) = SatelliteMath.latLonToScreen(st.lat, st.lon, view, W, H)
        Offset(x.toFloat(), y.toFloat())
    }
    var best: String? = null
    var bestD = Float.MAX_VALUE
    for (t in route.trains) {
        val delay = board.delays[t.id] ?: 0
        val info = LocalDemoRules.trainPositionInfo(t, nowMin, delay) ?: continue
        val p: Offset = if (info.phase == "running" && info.from in stationPx.indices && info.to in stationPx.indices) {
            val a = stationPx[info.from]; val b = stationPx[info.to]
            Offset(a.x + (b.x - a.x) * info.progress, a.y + (b.y - a.y) * info.progress)
        } else stationPx.getOrNull(info.idx) ?: continue
        val d = hypot(tap.x - p.x, tap.y - p.y)
        if (d < bestD) { bestD = d; best = t.id }
    }
    return if (bestD <= threshold) best else null
}
