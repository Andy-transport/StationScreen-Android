package com.andy.stationscreen

import android.Manifest
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt

/// 05 列车预警（对齐网站 #/alerts）：
/// 全国离线时刻 × 站坐标（已知 OSM 近似 + 缺站按线路站序估算补全）→ 按北京时间插值在途列车 →
/// 与本机设备软件定位做 haversine 直线距离筛选；页面内预警 + 可选后台前景服务常驻通知。
/// 全部为估算：非实测、非实时、非官方、非保证。
@Composable
fun AlertScreen(store: AppStore) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(Unit) {
        store.railEnsureLoaded()
        store.railGeoEnsureLoaded()
    }

    var pendingMonitorStart by remember { mutableStateOf(false) }
    var pendingLocationRequest by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        store.startAlertMonitor()
    }
    fun startMonitorFlow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !AlertMonitorService.hasNotificationPermission(context)) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            store.startAlertMonitor()
        }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val granted = res[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            res[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (pendingMonitorStart) {
            pendingMonitorStart = false
            if (granted) startMonitorFlow() else store.startAlertMonitor()
        } else if (pendingLocationRequest) {
            pendingLocationRequest = false
            if (granted) store.requestAlertLocation() else store.markAlertPermissionDenied()
        }
    }

    fun requestLocationFlow() {
        if (store.alertGeoStatus == "requesting") return
        if (AlertMonitorService.hasLocationPermission(context)) {
            store.requestAlertLocation()
        } else {
            pendingLocationRequest = true
            permLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    fun toggleMonitorFlow(on: Boolean) {
        if (!on) {
            store.stopAlertMonitor()
            return
        }
        if (AlertMonitorService.hasLocationPermission(context)) {
            pendingMonitorStart = false
            startMonitorFlow()
        } else {
            pendingMonitorStart = true
            permLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    val warnKm = store.alertWarnKm
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = BottomNavContentClearance + navBottom),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            AppTopBar(store, AppStore.Mode.ALERTS, showStationSwitch = false, showClock = false)
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
        }

        // 状态条：当前阈值药丸 + 站坐标数据刷新入口
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(p.gold.copy(alpha = if (p.isDark) 0.16f else 0.12f))
                    .border(1.dp, p.gold.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                BasicText(
                    "预警估算 · 最多 ${AlertRules.alertWarnText(warnKm)} km",
                    style = textStyle(p.goldSoft, 11, FontWeight.SemiBold)
                )
            }
            Spacer(Modifier.weight(1f))
            GlassButton(
                onClick = { store.railGeoRefresh() },
                tone = GlassTone.NEUTRAL
            ) {
                GlyphIcon(Glyph.REFRESH, p.textSecondary, 12.dp)
                BasicText(
                    if (store.railGeoLoading) "站坐标刷新中…" else "刷新站坐标",
                    style = textStyle(p.textSecondary, 11, FontWeight.SemiBold)
                )
            }
        }

        AlertGeoPanel(store, onRequest = { requestLocationFlow() })
        AlertMonitorPanel(store, onToggle = { toggleMonitorFlow(it) })
        AlertWarnPanel(store)
        AlertResultsSection(store)
        AlertSatellitePanel(store)

        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionTitle("诚实边界")
                BasicText(
                    "① 时刻来自路路通离线包，没有开行日期校验，不代表当日实际开行，也不反映临时停运 / 加开 / 调度调整；\n" +
                        "② 已知站坐标来自 OSM 公开近似数据（@railroute-ts/china，ODbL-1.0），不是精确线路走向；\n" +
                        "③ 本机坐标是设备软件定位（需授权、可能误差数百米到数公里），不是官方定位；\n" +
                        "④ 已知近似站坐标来自 OSM，缺站坐标按线路站序估算补全（两已知站之间线性插值 / 首尾沿最近两个已知站方向线性外推 / 仅 1 个已知坐标的线路贴靠该点；整条线路无已知坐标或外推越界的不估算），估算非实测、非官方；列车位置、速度、里程、区间均为按当前北京时间（${BoardRules.bjClockText(store.nowMs)}）线性插值估算，不是实时列车位置，非官方、非保证；\n" +
                        "⑤ 手机独立版仅在点击后请求一次设备软件定位；开启「后台预警监测」后由 location 类型前台服务持续定位并尽力通过低打扰常驻通知展示摘要；常驻通知、锁屏、各品牌胶囊/灵动岛与国产 ROM 后台存活均未真机验证、不保证，系统强停应用或回收则停止；拒绝通知仍可能后台监测，届时无通知可显示；不发送远程推送；\n" +
                        "⑥ 机车 / 车底、配属离线数据无字段，显示「—」，不编造；\n" +
                        "⑦ 预警卫星图：底图来自 Esri World Imagery 公开影像（需联网，离线会明示降级）；图上叠加全国铁路线虚拟示意（按路路通线路站序连站，已知坐标来自 OSM，缺站坐标按与 04 相同的站序估算补全，非实测轨迹、非官方）、用户主动授权后的设备软件定位点、阈值圆、命中列车点与估算区间连线；支持单指拖动、双指缩放与按钮缩放，逐秒刷新只更新覆盖层且不重置用户视图。用户点只存在本页内存，点线圆均按计划时刻与近似 / 估算站坐标推算，不是实时列车定位、不是官方调度范围；未定位时不画用户点、不画任何列车。",
                    style = textStyle(p.textSecondary, 11)
                )
            }
        }
    }
}

// MARK: - 本机坐标（设备软件定位）

@Composable
private fun AlertGeoPanel(store: AppStore, onRequest: () -> Unit) {
    val p = LocalPalette.current
    val fix = store.alertFix
    val ok = store.alertLocated && fix != null
    val requesting = store.alertGeoStatus == "requesting"
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(
                "SOFTWARE GEOLOCATION · CLICK ONLY · MEMORY ONLY",
                style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.8f)
            )
            BasicText("本机坐标（设备软件定位）", style = textStyle(p.textPrimary, 16, FontWeight.Bold))
            BasicText(
                "只在点击后请求一次设备软件定位（Android 原生 LocationManager：GPS / 网络定位，非高精度、12 秒超时、不使用缓存位置）；不自动请求、不在后台定位。坐标只存在内存，不写入存档，离开「05 列车预警」、刷新或点「清除定位」立即清空。开启「后台预警监测」后由原生位置前台服务持续定位（可随时关闭）。",
                style = textStyle(p.textSecondary, 11)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassButton(
                    onClick = { if (!requesting) onRequest() },
                    tone = GlassTone.SELECTED
                ) {
                    if (requesting) {
                        RingSpinner(p.gold, 13.dp, 1.6.dp)
                    } else {
                        GlyphIcon(Glyph.PIN, p.goldSoft, 13.dp)
                    }
                    BasicText(
                        if (requesting) "定位中…" else if (ok) "重新获取软件定位" else "获取软件定位",
                        style = textStyle(p.goldSoft, 12, FontWeight.SemiBold)
                    )
                }
                if (ok) {
                    GlassButton(onClick = { store.clearAlertLocation() }) {
                        BasicText("清除定位", style = textStyle(p.textSecondary, 12, FontWeight.SemiBold))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText(
                    alertGeoStatusLabel(store.alertGeoStatus),
                    style = textStyle(if (ok) p.green else p.textPrimary, 12, FontWeight.SemiBold)
                )
                if (store.alertGeoStatus == "idle") {
                    BasicText(" · 尚未请求定位", style = textStyle(p.textSecondary, 11))
                }
                if (ok && fix != null && fix.source == "native") {
                    BasicText(
                        " · 原生${if (fix.fromBackground) "后台" else "前台"}定位${if (fix.provider.isNotEmpty()) "（${fix.provider}）" else ""}",
                        style = textStyle(p.textSecondary, 11)
                    )
                }
            }
            if (store.alertGeoMessage.isNotEmpty()) {
                BasicText(
                    store.alertGeoMessage,
                    style = textStyle(if (ok) p.textSecondary else p.demoOrange(), 11, FontWeight.Medium)
                )
            }
            if (ok && fix != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.panelRaised)
                        .border(1.dp, p.border, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GeoFact("本机坐标（设备软件定位）", String.format(java.util.Locale.US, "%.5f, %.5f", fix.lat, fix.lon), Modifier.weight(1f))
                        GeoFact("设备返回精度", fix.accuracy?.let { "约 ±${it.roundToInt()} 米" } ?: "设备未返回", Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GeoFact("取得时间（北京时间）", BoardRules.bjClockText(fix.atMs), Modifier.weight(1f))
                        GeoFact(
                            "定位来源",
                            if (fix.source == "native") "原生后台监测${if (fix.fromBackground) "（后台回传）" else "（前台回传）"}" else "点击后一次定位",
                            Modifier.weight(1f)
                        )
                    }
                    BasicText(
                        "这是设备软件定位（系统 / 网络定位，精度取决于设备与环境，可能误差数百米到数公里）；不是官方定位，也不代表你所在的车站。",
                        style = textStyle(p.textMuted, 10)
                    )
                }
            }
        }
    }
}

private fun alertGeoStatusLabel(status: String): String = when (status) {
    "idle" -> "未定位"
    "requesting" -> "定位中…"
    "ok" -> "已定位"
    "unsupported" -> "环境不支持定位"
    "insecure" -> "需要安全上下文"
    "denied" -> "授权被拒绝"
    "timeout" -> "定位超时"
    "unavailable" -> "设备暂不可用"
    "error" -> "定位失败"
    else -> "未定位"
}

@Composable
private fun GeoFact(label: String, value: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        BasicText(label, style = textStyle(p.textMuted, 9))
        BasicText(value, style = textStyle(p.textPrimary, 11, FontWeight.Medium))
    }
}

// MARK: - 后台预警通知

@Composable
private fun AlertMonitorPanel(store: AppStore, onToggle: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val on = store.alertMonitorOn
    val pending = store.alertMonitorStarting
    val hasLoc = remember(store.alertMonitorOn, store.alertGeoStatus) { AlertMonitorService.hasLocationPermission(context) }
    val hasNotif = remember(store.alertMonitorOn) { AlertMonitorService.hasNotificationPermission(context) }
    val statusText = when {
        on -> "运行中 · 原生位置前台服务正在尽力获取定位"
        pending -> "授权 / 启动中…"
        store.alertMonitorMessage.isNotEmpty() -> store.alertMonitorMessage
        else -> "已关闭 · 仅页内预警"
    }
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(
                        "BACKGROUND ALERT NOTIFICATION · ANDROID FOREGROUND",
                        style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.8f)
                    )
                    BasicText("后台预警通知", style = textStyle(p.textPrimary, 16, FontWeight.Bold))
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (on) p.gold.copy(alpha = 0.22f) else p.panelRaised)
                        .border(1.dp, if (on) p.gold.copy(alpha = 0.55f) else p.border, RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { if (!pending) onToggle(!on) }
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BasicText(
                        if (on) "已开启" else if (pending) "等待中" else "已关闭",
                        style = textStyle(if (on) p.goldSoft else p.textSecondary, 11, FontWeight.SemiBold)
                    )
                    Box(
                        modifier = Modifier
                            .width(30.dp)
                            .height(17.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (on) p.gold.copy(alpha = 0.55f) else p.border)
                            .padding(2.dp),
                        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
                    ) {
                        Box(
                            Modifier
                                .size(13.dp)
                                .clip(CircleShape)
                                .background(if (on) p.goldSoft else p.textMuted)
                        )
                    }
                }
            }
            BasicText(
                "常驻通知栏 · 锁屏显示 · 系统胶囊 / 原子岛（尽力而为）：授权后由系统位置前台服务持续定位，应用进入后台仍按时上报估算命中摘要。需保持后台运行；各品牌胶囊 / 灵动岛并非统一接口，不保证显示；拒绝通知仍可能后台监测，拒绝定位则不会启动。系统强制停止应用或系统回收时服务会停止。",
                style = textStyle(p.textSecondary, 11)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.panelRaised)
                    .border(1.dp, p.border, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GeoFact("运行状态", statusText, Modifier.weight(1f))
                    GeoFact("定位权限", if (hasLoc) "已授权" else "未授权", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GeoFact(
                        "通知权限 / 显示",
                        if (!hasNotif) "被拒或已关闭 · 无法显示" else if (on) "已授权 · 常驻通知" else "已授权 / 以开关为准",
                        Modifier.weight(1f)
                    )
                    GeoFact("提醒方式", "本地常驻通知 · 无远程推送", Modifier.weight(1f))
                }
            }
            BasicText(
                "后台定位依赖定位 + 通知权限与系统前台服务策略；不申请 ACCESS_BACKGROUND_LOCATION，不接入厂商私有 SDK，不保证锁屏或各品牌“灵动岛 / 原子岛 / 流体云”展示。本页与通知只给离线估算摘要，非实时、非官方。坐标仅内存，不写存档。",
                style = textStyle(p.textMuted, 10)
            )
        }
    }
}

// MARK: - 预警阈值

@Composable
private fun AlertWarnPanel(store: AppStore) {
    val p = LocalPalette.current
    val focusManager = LocalFocusManager.current
    val warnKm = store.alertWarnKm
    var input by remember { mutableStateOf(AlertRules.alertWarnText(warnKm)) }
    var msg by remember { mutableStateOf(AlertRules.WARN_MSG_DEFAULT) }
    var msgWarn by remember { mutableStateOf(false) }
    var wasFocused by remember { mutableStateOf(false) }
    LaunchedEffect(warnKm) { input = AlertRules.alertWarnText(warnKm) }

    fun commit() {
        val raw = input.trim()
        val prev = store.alertWarnKm
        val n = raw.toDoubleOrNull()
        var w = prev
        var text: String
        if (raw.isEmpty()) {
            input = AlertRules.alertWarnText(prev)
            text = "阈值不能为空，已恢复为当前生效的 ${AlertRules.alertWarnText(prev)} km。"
            msgWarn = true
        } else if (n == null) {
            input = AlertRules.alertWarnText(prev)
            text = "「$raw」不是有效数字，已恢复为当前生效的 ${AlertRules.alertWarnText(prev)} km。"
            msgWarn = true
        } else {
            w = store.setAlertWarnKm(n)
            input = AlertRules.alertWarnText(w)
            text = when {
                n < AlertRules.MIN_WARN_KM -> "低于下限，已钳制为 0.5 km。"
                n > AlertRules.MAX_WARN_KM -> "高于上限，已钳制为 100 km。"
                abs(w - n) > 1e-9 -> "已按 0.5 km 步长规整为 ${AlertRules.alertWarnText(w)} km。"
                else -> "已按 ${AlertRules.alertWarnText(w)} km 阈值重算。"
            }
            msgWarn = false
        }
        store.setAlertWarnKm(w)
        msg = text
    }

    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(
                "THRESHOLD · 0.5–100 KM · STEP 0.5",
                style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.8f)
            )
            BasicText("预警阈值", style = textStyle(p.textPrimary, 16, FontWeight.Bold))
            BasicText(
                "按「本机软件定位 ↔ 估算列车位置」的 haversine 直线距离筛选：≤ 阈值入列（含恰好等于边界），＞ 阈值移出，按距离升序。默认 5 km；只把阈值偏好保存在本机存档，不保存任何定位坐标。",
                style = textStyle(p.textSecondary, 11)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (v in AlertRules.PRESET_WARN_KM) {
                    val active = abs(warnKm - v) < 1e-9
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (active) p.gold.copy(alpha = if (p.isDark) 0.24f else 0.16f) else p.panelRaised)
                            .border(1.dp, if (active) p.gold.copy(alpha = 0.60f) else p.border, RoundedCornerShape(50))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    val w = store.setAlertWarnKm(v)
                                    input = AlertRules.alertWarnText(w)
                                    msg = "已把预警阈值设为 ${AlertRules.alertWarnText(w)} km，并就地重算预警结果。"
                                    msgWarn = false
                                }
                            )
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            "${AlertRules.alertWarnText(v)} km",
                            style = textStyle(if (active) p.goldSoft else p.textSecondary, 11, FontWeight.SemiBold)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BasicText("自定义阈值", style = textStyle(p.textMuted, 11))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.panelRaised)
                        .border(1.dp, p.borderStrong.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    BasicTextField(
                        value = input,
                        onValueChange = { raw ->
                            input = raw
                            val n = raw.trim().toDoubleOrNull()
                            when {
                                raw.isBlank() -> {
                                    msg = "请输入 0.5–100 之间的数字；当前生效阈值不变，失焦或回车后恢复为当前值。"
                                    msgWarn = true
                                }
                                n == null -> {
                                    msg = "不是有效数字；当前生效阈值不变，失焦或回车后恢复为当前值。"
                                    msgWarn = true
                                }
                                n < AlertRules.MIN_WARN_KM || n > AlertRules.MAX_WARN_KM -> {
                                    msg = "超出范围 0.5–100 km；当前生效阈值不变，失焦或回车后钳制到边界。"
                                    msgWarn = true
                                }
                                else -> {
                                    val w = store.setAlertWarnKm(n)
                                    msg = if (abs(w - n) > 1e-9) {
                                        "已按 ${AlertRules.alertWarnText(w)} km 就地重算（输入框保留你的输入，回车 / 失焦后规整为 ${AlertRules.alertWarnText(w)}）。"
                                    } else {
                                        "已按 ${AlertRules.alertWarnText(w)} km 就地重算。"
                                    }
                                    msgWarn = false
                                }
                            }
                        },
                        singleLine = true,
                        textStyle = textStyle(p.textPrimary, 13, FontWeight.SemiBold, mono = true),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(p.gold),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            commit()
                            focusManager.clearFocus()
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { st ->
                                if (st.isFocused) wasFocused = true
                                else if (wasFocused) {
                                    wasFocused = false
                                    commit()
                                }
                            }
                    )
                }
                BasicText("km", style = textStyle(p.textSecondary, 12, FontWeight.SemiBold))
            }
            BasicText(
                msg,
                style = textStyle(if (msgWarn) p.demoOrange() else p.textSecondary, 10)
            )
        }
    }
}

// MARK: - 预警结果

@Composable
private fun AlertResultsSection(store: AppStore) {
    val p = LocalPalette.current
    val railData = store.railData
    val geo = store.railGeo
    if (railData == null || geo == null) {
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(
                    "ALERT LIST · OFFLINE DATA",
                    style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.8f)
                )
                val loading = store.railLoading || store.railGeoLoading
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (loading) RingSpinner(p.gold, 18.dp, 2.dp) else GlyphIcon(Glyph.WARNING, p.demoOrange(), 18.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(
                            if (loading) "正在加载全国离线数据…" else "离线数据尚未就绪",
                            style = textStyle(p.textPrimary, 14, FontWeight.SemiBold)
                        )
                        BasicText(
                            "列车预警需要 rail_data.js（全国离线时刻，约 3.4 MB）与 rail_geo_data.js（OSM 近似站坐标，约 1.7 MB）；首次进入自动下载并缓存到应用私有目录。",
                            style = textStyle(p.textSecondary, 11)
                        )
                    }
                }
                if (store.railData == null && store.railError.isNotEmpty()) {
                    BasicText("rail_data.js：${store.railError}", style = textStyle(p.demoOrange(), 11))
                }
                if (store.railGeo == null && store.railGeoError.isNotEmpty()) {
                    BasicText("rail_geo_data.js：${store.railGeoError}", style = textStyle(p.demoOrange(), 11))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (store.railData == null) {
                        GlassButton(onClick = { store.railRefresh() }, tone = GlassTone.SELECTED) {
                            BasicText(if (store.railLoading) "运行图加载中…" else "重试加载运行图", style = textStyle(p.goldSoft, 12, FontWeight.SemiBold))
                        }
                    }
                    if (store.railGeo == null) {
                        GlassButton(onClick = { store.railGeoRefresh() }, tone = GlassTone.SELECTED) {
                            BasicText(if (store.railGeoLoading) "站坐标加载中…" else "重试加载站坐标", style = textStyle(p.goldSoft, 12, FontWeight.SemiBold))
                        }
                    }
                }
                if (store.railGeoLoading && store.railGeoProgressBytes > 0L) {
                    val bytes = store.railGeoProgressBytes
                    val total = store.railGeoProgressTotal
                    BasicText(
                        if (total > 0L) "站坐标下载 ${bytes * 100 / total}% · ${RailDataFormat.sizeText(bytes)} / ${RailDataFormat.sizeText(total)}"
                        else "站坐标下载 · ${RailDataFormat.sizeText(bytes)}",
                        style = textStyle(p.gold, 11, FontWeight.Medium, mono = true)
                    )
                }
            }
        }
        return
    }

    val counts = remember(railData) { AlertRules.dataCounts(railData) }
    val linesCount = railData.lines.size
    val rowsCount = counts.first
    val rawRowsCount = counts.second
    val warnKm = store.alertWarnKm
    val warnTxt = AlertRules.alertWarnText(warnKm)

    if (!store.alertLocated) {
        val emptyStats = AlertStats().apply {
            lines = linesCount
            trainRows = rowsCount
        }
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(
                            "ALERT LIST · WAITING FOR LOCATION",
                            style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.8f)
                        )
                        BasicText("尚未定位，暂无预警结果", style = textStyle(p.textPrimary, 18, FontWeight.Bold))
                    }
                    AlertCountBadge("00")
                }
                BasicText(
                    "页内预警需要你主动点击上方「获取软件定位」才会计算。未定位时不读取位置、不推算车次，也不会用任何演示站坐标代替。",
                    style = textStyle(p.textSecondary, 11)
                )
                AlertCoverageGrid(emptyStats, null, warnKm, located = false, linesCount = linesCount, rowsCount = rowsCount)
                BasicText(
                    "全国离线数据已就绪（$linesCount 条线路 / 原表 $rawRowsCount 条车次行，合并同一车次的时刻变体后 $rowsCount 个显示车次）；取得设备软件定位后，会按当前北京时间逐线插值并筛选 ≤ $warnTxt km 的估算车次。没有坐标就没有“距你多远”，最近距离显示为「—」。",
                    style = textStyle(p.textMuted, 10)
                )
            }
        }
        return
    }

    val scan = store.alertScan
    if (scan == null) {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RingSpinner(p.gold, 18.dp, 2.dp)
                BasicText("正在扫描全国离线时刻…", style = textStyle(p.textSecondary, 12))
            }
        }
        return
    }

    val clockText = BoardRules.bjClockText(store.nowMs)
    if (scan.hits.isEmpty()) {
        val nearest = scan.nearest
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(
                            "ALERT LIST · NO HITS ≤ $warnTxt KM",
                            style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.8f)
                        )
                        BasicText("阈值 $warnTxt km 内暂无预警列车", style = textStyle(p.textPrimary, 18, FontWeight.Bold))
                    }
                    AlertCountBadge("00")
                }
                BasicText(
                    "按当前北京时间 $clockText 对全国离线时刻扫描：在途（计划）${scan.stats.inTransit} 行、可估算 ${scan.stats.estimable} 个（其中 ${scan.stats.estimatedCoordRows} 个用到按站序估算补全的站坐标）、仍缺坐标跳过 ${scan.stats.missingCoord} 行；缺站坐标按线路站序估算补全 ${scan.stats.estimatedStations} 站（插值 / 外推 / 贴靠），仍无法估算 ${scan.stats.missingStations} 站；同车次号已按距离最近去重（去重后 ${scan.stats.uniqueTrains} 个）。",
                    style = textStyle(p.textSecondary, 11)
                )
                AlertCoverageGrid(scan.stats, nearest, warnKm, located = true, linesCount = linesCount, rowsCount = rowsCount)
                BasicText(
                    if (nearest != null) {
                        "目前最近的可估算车次是 ${nearest.trainNo} 次（${nearest.lineName}），直线约 ${String.format(java.util.Locale.US, "%.2f", nearest.distanceKm)} km（高于 $warnTxt km 阈值，未入列）。调度调整、临时停运、加开列车都不会反映在这份离线数据里；可放低阈值或稍后重试，但结果始终是估算。"
                    } else {
                        "当前北京时间没有可估算的在途车次（停站 / 运行段两端站都需要已知或按站序估算补全的坐标）。调度调整、临时停运、加开列车都不会反映在这份离线数据里；可放低阈值或稍后重试，但结果始终是估算。"
                    },
                    style = textStyle(p.textMuted, 10)
                )
            }
        }
        return
    }

    val groups = scan.lineGroups
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(
                        "ALERT LIST · ≤ $warnTxt KM · ${groups.size} 条线路 · ${scan.hits.size} 趟",
                        style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.8f)
                    )
                    BasicText("距你 ≤ $warnTxt km 的在途估算列车", style = textStyle(p.textPrimary, 18, FontWeight.Bold))
                }
                AlertCountBadge(String.format(java.util.Locale.US, "%02d", scan.hits.size))
            }
            BasicText(
                "先列离你最近的铁路（线路），再按各线最近一趟的 haversine 直线距离依次列出；阈值 $warnTxt km 内的多条线路全部显示各自线路信息（含恰好等于边界），超过阈值移出。北京时间 $clockText · 同车次号取距离最近的一条。",
                style = textStyle(p.textSecondary, 11)
            )
            AlertCoverageGrid(scan.stats, scan.nearest, warnKm, located = true, linesCount = linesCount, rowsCount = rowsCount)
            for (g in groups) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            BasicText(
                                if (g.rank == 1) "最近铁路 · 优先展示" else "线路 ${g.rank}",
                                style = textStyle(p.gold, 9, FontWeight.SemiBold, mono = true, letterSpacing = 0.8f)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                BasicText(g.lineName, style = textStyle(p.textPrimary, 15, FontWeight.Bold))
                                if (g.lineType.isNotEmpty()) {
                                    BasicText(
                                        RailDataRules.typeLabel(g.lineType, railData.meta.typeLabels),
                                        style = textStyle(p.textSecondary, 10, FontWeight.Medium)
                                    )
                                }
                            }
                        }
                        BasicText(
                            "${g.positions.size} 趟 · 最近 ${String.format(java.util.Locale.US, "%.2f", g.minDistanceKm)} km",
                            style = textStyle(p.textSecondary, 10, FontWeight.SemiBold)
                        )
                    }
                    for (pos in g.positions) {
                        AlertCard(pos, warnKm, clockText, geo)
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertCountBadge(text: String) {
    val p = LocalPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(p.gold.copy(alpha = if (p.isDark) 0.18f else 0.12f))
            .border(1.dp, p.gold.copy(alpha = 0.50f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(text, style = textStyle(p.goldSoft, 16, FontWeight.Bold, mono = true))
    }
}

@Composable
private fun AlertCoverageGrid(
    stats: AlertStats?, nearest: AlertPosition?, warnKm: Double, located: Boolean,
    linesCount: Int, rowsCount: Int
) {
    val p = LocalPalette.current
    val nearestTxt = when {
        !located -> "—（未定位）"
        nearest != null -> {
            val tail = if (nearest.distanceKm <= warnKm + 1e-9) "（已入列）" else "（高于 ${AlertRules.alertWarnText(warnKm)} km 阈值，未入列）"
            "${nearest.trainNo} 次 · ${nearest.lineName} · ${String.format(java.util.Locale.US, "%.2f", nearest.distanceKm)} km$tail"
        }
        else -> "—（无可估算车次）"
    }
    val items = listOf(
        "扫描线路" to (stats?.lines?.takeIf { it > 0 }?.toString() ?: linesCount.toString()),
        "车次（去重显示）" to (stats?.trainRows?.takeIf { it > 0 }?.toString() ?: rowsCount.toString()),
        "在途（计划）" to (stats?.inTransit?.toString() ?: "—"),
        "可估算车次行" to (stats?.estimable?.toString() ?: "—"),
        "其中用估算站坐标" to (stats?.estimatedCoordRows?.toString() ?: "—"),
        "缺坐标仍跳过（无法估算）" to (stats?.missingCoord?.toString() ?: "—"),
        "估算补全站" to (stats?.estimatedStations?.toString() ?: "—"),
        "无法估算站（整线无锚或越界）" to (stats?.missingStations?.toString() ?: "—"),
        "同车次去重后" to (stats?.uniqueTrains?.toString() ?: "—"),
        "最近可估算车次（直线距离）" to nearestTxt
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (pair in items.chunked(2)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (it in pair) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(p.panelRaised)
                            .border(1.dp, p.border, RoundedCornerShape(9.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        BasicText(it.first, style = textStyle(p.textMuted, 9))
                        BasicText(it.second, style = textStyle(p.textPrimary, 11, FontWeight.SemiBold))
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AlertCard(p: AlertPosition, warnKm: Double, clockText: String, geo: RailGeoData) {
    val pal = LocalPalette.current
    val isDwell = p.phase == "dwell"
    val dirLabel = AlertRules.directionLabel(p.trainNo)
    val speed = AlertRules.speedKmh(p)
    val km = AlertRules.estimatedKm(p, geo)
    val speedText = if (speed == null) "—" else "${speed.roundToInt()} km/h" + (if (isDwell) "（估算 · 停站）" else "（估算）")
    val kmText = if (km == null) "—" else String.format(java.util.Locale.US, "%.1f km", km) + "（估算）"
    val where = if (isDwell) "${p.stationName ?: "—"} 站" else "${p.fromName ?: "—"} → ${p.toName ?: "—"}"
    val plan = if (isDwell) "${AlertRules.clockLabel(p.arr)}–${AlertRules.clockLabel(p.dep)}" else "${AlertRules.clockLabel(p.fromDep)} → ${AlertRules.clockLabel(p.toArr)}"
    val phaseText = if (isDwell) "停站中" else "运行中 ${(p.progress * 100).roundToInt()}%"
    val coordHtml = AlertRules.dmsText(p.lat, p.lon) + if (p.coordEstimated) "（${AlertRules.estimateMethodLabel(p.estimateMethod)}，非实测）" else ""
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(pal.panelRaised)
            .border(1.dp, pal.border, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    BasicText(p.trainNo, style = textStyle(pal.textPrimary, 19, FontWeight.Bold, mono = true))
                    BasicText("次", style = textStyle(pal.textSecondary, 10))
                }
                BasicText(
                    "$dirLabel${AlertRules.directionArrow(dirLabel)} · ${p.lineName}",
                    style = textStyle(pal.textSecondary, 11, FontWeight.Medium)
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(pal.gold.copy(alpha = 0.16f))
                        .border(1.dp, pal.gold.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    BasicText("估算 · 非实时", style = textStyle(pal.goldSoft, 9, FontWeight.SemiBold))
                }
                BasicText("北京时间 $clockText", style = textStyle(pal.textMuted, 9, mono = true))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(
                    "距你 ${String.format(java.util.Locale.US, "%.2f", p.distanceKm)} km",
                    style = textStyle(pal.goldSoft, 15, FontWeight.Bold)
                )
                BasicText("预警阈值 ${AlertRules.alertWarnText(warnKm)} km", style = textStyle(pal.textSecondary, 10))
            }
            BasicText(
                "haversine 直线距离（非铁路线路里程）· 接口无方向字段，按车次号末位奇偶推断",
                style = textStyle(pal.textMuted, 9)
            )
        }
        // 9 项 KV 网格（3 列 × 3 行）
        val kv = listOf(
            "机车 / 车底" to "—",
            "配属" to "—",
            "估算速度" to speedText,
            "估算里程" to kmText,
            "路线" to p.lineName,
            "估算坐标" to coordHtml,
            "区间" to where,
            "计划时刻" to plan,
            "停站状态" to phaseText
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in kv.chunked(3)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, value) in row) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(pal.panel)
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            BasicText(label, style = textStyle(pal.textMuted, 8))
                            BasicText(value, style = textStyle(pal.textPrimary, 10, FontWeight.Medium))
                        }
                    }
                }
            }
        }
        BasicText(
            "路路通离线时刻无开行日期校验，不代表当日实际开行；已知站坐标为 OSM 近似（ODbL），缺站坐标按线路站序估算补全（估算非实测、非官方）。位置 / 速度 / 里程均为按计划时刻的估算，不是实时列车位置；非官方、非保证。手机独立版仅本地低打扰常驻通知（尽力而为、未真机验证），不发送远程推送。",
            style = textStyle(pal.textMuted, 9)
        )
    }
}

// MARK: - 预警卫星图 · 估算位置

@Composable
private fun AlertSatellitePanel(store: AppStore) {
    val p = LocalPalette.current
    val geo = store.railGeo
    val railData = store.railData
    val fix = store.alertFix
    val located = store.alertLocated && fix != null

    var network by remember { mutableStateOf<List<List<GeoCoord>>>(emptyList()) }
    var networkStats by remember { mutableStateOf<GeoEstimateStats?>(null) }
    LaunchedEffect(railData, geo) {
        if (railData != null && geo != null) {
            val res = withContext(Dispatchers.Default) {
                val lines = ArrayList<List<GeoCoord>>(700)
                val total = GeoEstimateStats()
                for (line in railData.lines) {
                    val e = AlertEngine.estimateFor(line, geo)
                    total.stations += e.stats.stations
                    total.known += e.stats.known
                    total.interpolate += e.stats.interpolate
                    total.extrapolate += e.stats.extrapolate
                    total.anchor += e.stats.anchor
                    total.estimated += e.stats.estimated
                    total.missing += e.stats.missing
                    var cur = ArrayList<GeoCoord>(16)
                    val entries = e.entries
                    for (entry in entries) {
                        if (entry == null || entry.method == "missing" || !AlertRules.finiteLatLon(entry.lat, entry.lon)) {
                            if (cur.size >= 2) lines.add(cur)
                            cur = ArrayList(16)
                        } else {
                            cur.add(GeoCoord(entry.lat, entry.lon))
                        }
                    }
                    if (cur.size >= 2) lines.add(cur)
                }
                Pair(lines, total)
            }
            network = res.first
            networkStats = res.second
        }
    }

    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(
                        "ALERT SATELLITE · APPROXIMATE · NOT LIVE",
                        style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.8f)
                    )
                    BasicText("预警卫星图 · 估算位置", style = textStyle(p.textPrimary, 16, FontWeight.Bold))
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(p.gold.copy(alpha = 0.16f))
                        .border(1.dp, p.gold.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    BasicText("估算 · 非实时", style = textStyle(p.goldSoft, 9, FontWeight.SemiBold))
                }
            }

            if (!located) {
                BasicText(
                    "尚未取得设备软件定位。定位前不绘制用户点，也不显示任何“附近的列车”；只有主动点击「获取软件定位」后，才会把阈值内的估算列车位置画到卫星图上。",
                    style = textStyle(p.textSecondary, 11)
                )
                return@Column
            }

            val scan = store.alertScan
            val warnKm = store.alertWarnKm
            val scene = remember(scan, fix, warnKm) {
                scan?.let { s ->
                    AlertRules.alertSatelliteScene(
                        s.positions, fix?.let { GeoCoord(it.lat, it.lon) }, warnKm,
                        maxMarkers = AlertRules.MAX_MARKERS
                    )
                }
            }
            if (scene == null) {
                BasicText(
                    "当前没有可估算的在途列车位置，无法绘制卫星图上的列车点。",
                    style = textStyle(p.textSecondary, 11)
                )
                return@Column
            }

            val warnTxt = AlertRules.alertWarnText(scene.warnKm)
            BasicText(
                if (scene.outsideOnly) {
                    "底图是公开的 Esri World Imagery 卫星影像，其上叠加全国铁路线虚拟示意（缺站坐标按线路站序估算补全，估算非实测、非官方）与圆点、连线和阈值圆（均为估算），不是铁路实测轨迹、不是实时定位，也不是官方范围。阈值 $warnTxt km 内暂无命中，图中仅以空心点显示阈值外最近的可估算车次。"
                } else {
                    "底图是公开的 Esri World Imagery 卫星影像，其上叠加全国铁路线虚拟示意（缺站坐标按线路站序估算补全，估算非实测、非官方）与圆点、连线和阈值圆（均为估算），不是铁路实测轨迹、不是实时定位，也不是官方范围。阈值 $warnTxt km 内命中 ${scene.totalHits} 个车次，图上最多显示 ${AlertRules.MAX_MARKERS} 个（焦点/最近优先）。"
                },
                style = textStyle(p.textSecondary, 11)
            )
            networkStats?.let { ns ->
                BasicText(
                    "全国 ${railData?.lines?.size ?: 0} 条线路：已知近似站坐标 ${ns.known} 站，缺站坐标按线路站序估算补全 ${ns.estimated} 站（插值 ${ns.interpolate} / 外推 ${ns.extrapolate} / 贴靠 ${ns.anchor}），仍无法估算 ${ns.missing} 站（整线无已知坐标或越界）不绘制。估算非实测、非官方。",
                    style = textStyle(p.textMuted, 10)
                )
            }

            AlertSatelliteMap(scene, scan, network)

            // 图例
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LegendRow(p.gold.copy(alpha = 0.55f), "全国铁路线（缺站按站序估算补全；虚拟示意，非实测轨迹）", dashed = false)
                LegendRow(Color(0xFFFFD166), "你的设备软件定位（估算范围圆心）", dot = true)
                LegendRow(p.green, "阈值内命中列车的估算位置", dot = true)
                LegendRow(Color.White, "阈值外最近车次（仅无命中时显示）", dot = true, hollow = true)
                LegendRow(p.cyan, "估算区间 / 虚拟连线", dashed = true)
                LegendRow(p.gold, "haversine 阈值圆（估算范围）", dashed = false, ring = true)
            }
            BasicText(
                "卫星图与上方列表使用同一次定位、同一份扫描结果；点只表示计划时刻插值的大概位置，可能有较大误差。全国线以 OSM 近似站坐标为已知锚点，缺站坐标按线路站序估算补全（非实测、非官方），整条线路无已知坐标的不绘制。地图支持单指拖动、双指缩放与按钮缩放，每秒只更新估算覆盖层；底图需联网（离线时显示降级提示）。坐标只在内存，不写存档。",
                style = textStyle(p.textMuted, 10)
            )
        }
    }
}

@Composable
private fun LegendRow(color: Color, label: String, dot: Boolean = false, dashed: Boolean = false, hollow: Boolean = false, ring: Boolean = false) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(14.dp, 10.dp)) {
            val cy = size.height / 2f
            when {
                dot -> {
                    if (hollow) {
                        drawCircle(Color(0xCC080D12), radius = 4.dp.toPx(), center = Offset(size.width / 2f, cy))
                        drawCircle(color, radius = 3.2.dp.toPx(), center = Offset(size.width / 2f, cy), style = Stroke(1.3.dp.toPx()))
                    } else {
                        drawCircle(color, radius = 3.4.dp.toPx(), center = Offset(size.width / 2f, cy))
                    }
                }
                ring -> drawCircle(color.copy(alpha = 0.9f), radius = 4.dp.toPx(), center = Offset(size.width / 2f, cy), style = Stroke(1.2.dp.toPx()))
                else -> drawLine(
                    color, Offset(0f, cy), Offset(size.width, cy),
                    strokeWidth = 1.6.dp.toPx(),
                    pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4f, 3f), 0f) else null
                )
            }
        }
        BasicText(label, style = textStyle(p.textSecondary, 10))
    }
}

@Composable
private fun AlertSatelliteMap(scene: AlertSatelliteScene, scan: AlertScanResult?, network: List<List<GeoCoord>>) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val density = LocalDensity.current
    var view by remember { mutableStateOf<MapView?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val bitmaps = remember { mutableStateMapOf<String, ImageBitmap>() }
    val failed = remember { mutableStateMapOf<String, Boolean>() }
    var fitWarn by remember { mutableStateOf(-1.0) }
    var fitOrigin by remember { mutableStateOf<GeoCoord?>(null) }
    var selectedTrain by remember { mutableStateOf("") }

    val viewState = rememberUpdatedState(view)
    val sceneState = rememberUpdatedState(scene)

    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.BOLD) }
    }
    val monoPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("monospace", Typeface.BOLD) }
    }

    fun fitView(sz: IntSize): MapView {
        val padX = with(density) { 24.dp.toPx() }.toDouble()
        val padY = with(density) { 26.dp.toPx() }.toDouble()
        val pts = sceneState.value.bounds.map { it.lat to it.lon }
        return SatelliteMath.fitBounds(pts, sz.width.toDouble(), sz.height.toDouble(), padX, padY)
    }

    LaunchedEffect(scene.warnKm, scene.origin, canvasSize) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return@LaunchedEffect
        val o = scene.origin
        val farMoved = fitOrigin != null && AlertRules.haversineKm(fitOrigin!!.lat, fitOrigin!!.lon, o.lat, o.lon) > 50.0
        if (view == null || fitWarn != scene.warnKm || farMoved) {
            view = fitView(canvasSize)
            fitWarn = scene.warnKm
            fitOrigin = o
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
    val statusText = when {
        curView == null -> "正在准备卫星影像…"
        bitmaps.isNotEmpty() -> "卫星影像已加载 · 叠加层为估算（非实时）"
        failed.isNotEmpty() -> "卫星底图暂不可用（离线或网络受限）· 仅显示估算叠加层"
        else -> "卫星影像加载中…"
    }
    val zoomText = curView?.let { SatelliteMath.zoomLabel(it.zoom) } ?: "z—"

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.34f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0E141B))
            .border(1.dp, p.border, RoundedCornerShape(12.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val v = viewState.value ?: return@detectTapGestures
                        val sz = canvasSize
                        if (sz.width <= 0) return@detectTapGestures
                        val sc = sceneState.value
                        val threshold = with(density) { 24.dp.toPx() }
                        var best = ""
                        var bestD = Float.MAX_VALUE
                        for (m in sc.markers) {
                            val (x, y) = SatelliteMath.latLonToScreen(m.lat, m.lon, v, sz.width.toDouble(), sz.height.toDouble())
                            val d = hypot(tap.x - x.toFloat(), tap.y - y.toFloat())
                            if (d < bestD) {
                                bestD = d
                                best = m.trainNo
                            }
                        }
                        if (bestD <= threshold) selectedTrain = if (selectedTrain == best) "" else best
                    }
                }
                .pointerInput(Unit) {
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
            val sc = sceneState.value

            // 1. Esri 瓦片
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

            // 2. 全国铁路线虚拟示意（按估算站序连站；非实测轨迹）
            val railColor = p.gold
            for (line in network) {
                val path = Path()
                var hasPoint = false
                for (pt in line) {
                    val (x, y) = SatelliteMath.latLonToScreen(pt.lat, pt.lon, v, W.toDouble(), H.toDouble())
                    val fx = x.toFloat()
                    val fy = y.toFloat()
                    if (fx < -120f || fx > W + 120f || fy < -120f || fy > H + 120f) {
                        hasPoint = false
                        continue
                    }
                    if (!hasPoint) path.moveTo(fx, fy) else path.lineTo(fx, fy)
                    hasPoint = true
                }
                drawPath(path, railColor.copy(alpha = 0.30f), style = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            // 3. 阈值圆
            if (sc.circle.size > 2) {
                val path = Path()
                sc.circle.forEachIndexed { i, pt ->
                    val (x, y) = SatelliteMath.latLonToScreen(pt.lat, pt.lon, v, W.toDouble(), H.toDouble())
                    if (i == 0) path.moveTo(x.toFloat(), y.toFloat()) else path.lineTo(x.toFloat(), y.toFloat())
                }
                path.close()
                drawPath(path, railColor.copy(alpha = 0.08f))
                drawPath(
                    path, railColor.copy(alpha = 0.85f),
                    style = Stroke(width = 1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f))
                )
            }

            // 4. 估算区间连线
            for (m in sc.markers) {
                val a = m.segFrom ?: continue
                val b = m.segTo ?: continue
                val (x1, y1) = SatelliteMath.latLonToScreen(a.lat, a.lon, v, W.toDouble(), H.toDouble())
                val (x2, y2) = SatelliteMath.latLonToScreen(b.lat, b.lon, v, W.toDouble(), H.toDouble())
                drawLine(
                    p.cyan.copy(alpha = 0.65f),
                    Offset(x1.toFloat(), y1.toFloat()), Offset(x2.toFloat(), y2.toFloat()),
                    strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round
                )
            }

            // 5. 命中 / 最近车次点 + 标签
            for (m in sc.markers) {
                val (x, y) = SatelliteMath.latLonToScreen(m.lat, m.lon, v, W.toDouble(), H.toDouble())
                val o = Offset(x.toFloat(), y.toFloat())
                val color = when {
                    !m.inThreshold -> Color.White
                    m.isNearest -> Color(0xFFFFD166)
                    else -> p.green
                }
                val selected = m.trainNo == selectedTrain
                if (selected) drawCircle(color.copy(alpha = 0.28f), radius = 11.dp.toPx(), center = o)
                if (m.inThreshold) {
                    drawCircle(Color(0xE6080D12), radius = 6.dp.toPx(), center = o)
                    drawCircle(color, radius = 4.dp.toPx(), center = o)
                } else {
                    drawCircle(Color(0xCC080D12), radius = 6.dp.toPx(), center = o)
                    drawCircle(color, radius = 4.dp.toPx(), center = o, style = Stroke(1.4.dp.toPx()))
                }
                // 标签
                val label = m.trainNo
                monoPaint.textSize = 8.5.dp.toPx()
                monoPaint.textAlign = Paint.Align.LEFT
                val tw = monoPaint.measureText(label)
                val pw = tw + 10.dp.toPx()
                val ph = 14.dp.toPx()
                var left = o.x + 7.dp.toPx()
                if (left + pw > W - 2.dp.toPx()) left = o.x - 7.dp.toPx() - pw
                val top = (o.y - ph - 4.dp.toPx()).coerceIn(2.dp.toPx(), H - ph - 2.dp.toPx())
                drawRoundRect(Color(0xE6080D12), Offset(left, top), Size(pw, ph), CornerRadius(3.dp.toPx()))
                drawRoundRect(
                    color.copy(alpha = if (selected) 0.9f else 0.5f),
                    Offset(left, top), Size(pw, ph), CornerRadius(3.dp.toPx()),
                    style = Stroke(1.dp.toPx())
                )
                monoPaint.color = android.graphics.Color.rgb(
                    (color.red * 255).roundToInt().coerceIn(0, 255),
                    (color.green * 255).roundToInt().coerceIn(0, 255),
                    (color.blue * 255).roundToInt().coerceIn(0, 255)
                )
                drawContext.canvas.nativeCanvas.drawText(label, left + 5.dp.toPx(), top + ph * 0.73f, monoPaint)
            }

            // 6. 用户定位点（仅定位后绘制）
            val (ux, uy) = SatelliteMath.latLonToScreen(sc.origin.lat, sc.origin.lon, v, W.toDouble(), H.toDouble())
            val uo = Offset(ux.toFloat(), uy.toFloat())
            drawCircle(Color(0xFFFFD166).copy(alpha = 0.18f), radius = 14.dp.toPx(), center = uo)
            drawCircle(Color(0xE6080D12), radius = 7.dp.toPx(), center = uo)
            drawCircle(Color.White, radius = 4.2.dp.toPx(), center = uo)
            drawCircle(Color(0xFFFFD166), radius = 7.dp.toPx(), center = uo, style = Stroke(1.6.dp.toPx()))
            paint.textSize = 9.dp.toPx()
            paint.textAlign = Paint.Align.CENTER
            paint.color = android.graphics.Color.WHITE
            val labelY = (uo.y - 13.dp.toPx()).coerceIn(12.dp.toPx(), H - 4.dp.toPx())
            drawRoundRect(
                Color(0xCC080D12), Offset(uo.x - 26.dp.toPx(), labelY - 10.dp.toPx()),
                Size(52.dp.toPx(), 13.dp.toPx()), CornerRadius(3.dp.toPx())
            )
            drawContext.canvas.nativeCanvas.drawText("你的位置", uo.x, labelY, paint)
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
            BasicText("估算 · 非实时", style = textStyle(p.goldSoft, 9, FontWeight.SemiBold))
            BasicText("卫星底图 · $zoomText · 拖动平移 / 双指缩放", style = textStyle(Color.White.copy(alpha = 0.85f), 9))
        }

        // 缩放控件
        Column(
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.End
        ) {
            MapCtrlButton("＋") {
                val v = view ?: return@MapCtrlButton
                val sz = canvasSize
                if (sz.width > 0) {
                    view = SatelliteMath.zoomView(v, 1.0, sz.width / 2.0, sz.height / 2.0, sz.width.toDouble(), sz.height.toDouble())
                }
            }
            MapCtrlButton("－") {
                val v = view ?: return@MapCtrlButton
                val sz = canvasSize
                if (sz.width > 0) {
                    view = SatelliteMath.zoomView(v, -1.0, sz.width / 2.0, sz.height / 2.0, sz.width.toDouble(), sz.height.toDouble())
                }
            }
            MapCtrlButton("全览") {
                if (canvasSize.width > 0) {
                    view = fitView(canvasSize)
                    fitWarn = scene.warnKm
                    fitOrigin = scene.origin
                }
            }
        }

        // 状态
        BasicText(
            statusText,
            style = textStyle(Color.White.copy(alpha = 0.80f), 9),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 8.dp, bottom = 20.dp)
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

    // 选中的估算列车信息
    val selPos = scan?.positions?.firstOrNull { it.trainNo == selectedTrain }
    if (selPos != null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(p.panelRaised)
                .border(1.dp, p.border, RoundedCornerShape(10.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText("${selPos.trainNo} 次", style = textStyle(p.goldSoft, 14, FontWeight.Bold, mono = true))
                BasicText(selPos.lineName, style = textStyle(p.textPrimary, 12, FontWeight.SemiBold))
                BasicText(
                    if (selPos.phase == "dwell") "停站中" else "运行中 ${(selPos.progress * 100).roundToInt()}%",
                    style = textStyle(p.cyan, 10, FontWeight.SemiBold)
                )
                Spacer(Modifier.weight(1f))
                BasicText("距你 ${String.format(java.util.Locale.US, "%.2f", selPos.distanceKm)} km", style = textStyle(p.textSecondary, 11, FontWeight.SemiBold))
            }
            BasicText(
                "始发 ${selPos.originStation ?: "—"} → 终到 ${selPos.destinationStation ?: "—"} · 当前区间 ${if (selPos.phase == "dwell") "${selPos.stationName ?: "—"} 站" else "${selPos.fromName ?: "—"} → ${selPos.toName ?: "—"}"}",
                style = textStyle(p.textSecondary, 10)
            )
            BasicText(
                "估算坐标 ${AlertRules.dmsText(selPos.lat, selPos.lon)}（${AlertRules.estimateMethodLabel(selPos.estimateMethod)}，非实测、非实时）",
                style = textStyle(p.textMuted, 10)
            )
        }
    }
}

@Composable
private fun MapCtrlButton(label: String, onClick: () -> Unit) {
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
