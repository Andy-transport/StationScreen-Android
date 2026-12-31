package com.andy.stationscreen

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.max

class AppStore(context: Context, private val scope: CoroutineScope) {

    enum class Mode(val eyebrow: String, val title: String, val subtitle: String, val tabTitle: String) {
        INFO(
            "01 / INFORMATION", "车站信息", "非官方 12306 小程序接口代理 · 不含正晚点", "信息"
        ),
        BOARD(
            "02 / SHOWBOARD", "车站大屏", "左列上行 · 右列下行 · 1 小时内检票 / 候车优先（本地推断）", "大屏"
        ),
        TIMETABLE(
            "03 / TIMETABLE", "列车运行时刻", "全国铁路运行图 · 路路通离线包（非官方、非实时）· 虚拟推演时钟", "时刻"
        ),
        POSITION(
            "04 / POSITION", "列车位置", "本地演示推演位置 · 线路示意 / 卫星底图（非真实定位）", "位置"
        ),
        ALERTS(
            "05 / ALERTS", "列车预警",
            "全国离线时刻 × 站坐标：已知近似坐标来自 OSM，缺站坐标按线路站序估算补全；按当前北京时间估算在途列车位置，再与设备软件定位做 haversine 直线距离筛选。全部为估算，非实测、非实时、非官方、非保证；仅点击后定位一次、坐标仅内存；可开启后台持续定位与常驻通知（尽力而为，不保证各品牌胶囊/灵动岛）。",
            "预警"
        ),
        SETTINGS(
            "CONFIGURATION", "设置", "主题配色 · 字号与动效 · 广播与预警偏好 · 离线数据 · 重置", "设置"
        );

        val isDemo: Boolean get() = this == TIMETABLE || this == POSITION || this == ALERTS
    }

    /// 03 全国铁路运行图的独立存档（线名 / 选中车次 / 晚点；缩放与跟随另存于 KEY_RAIL_VIEW）。
    data class RailBoard(
        val line: String = "",
        val selected: String = "",
        val delays: Map<String, Int> = emptyMap()
    )

    /// 03 / 04 各自的独立副本：车站、线路、选中车次、晚点、虚拟时钟、缩放 / 底图模式互不联动。
    data class DemoBoard(
        val station: String = "fengtai",
        val routeId: String = "fg_highspeed",
        val selected: String = "D967",
        val zoom: Float = 1f,
        val delays: Map<String, Int> = emptyMap(),
        val speed: Int = 1,
        val running: Boolean = true,
        val baseMs: Long = System.currentTimeMillis(),
        val epochMs: Long = System.currentTimeMillis(),
        val mapMode: String = "schematic"
    )

    enum class DemoKind { TIMETABLE, POSITION }

    enum class Scope(val title: String) {
        ALL("全部"), ORIGIN("始发"), TERMINAL("终到"), THROUGH("经停")
    }

    data class StationSlot(
        val payload: TrainsResponse? = null,
        val error: String = "",
        val loading: Boolean = false,
        val lastAttemptMs: Long? = null
    )

    data class DirectoryInfo(
        val loading: Boolean = false,
        val loaded: Boolean = false,
        val count: Int = 2,
        val sourceName: String = "内置两站（全国目录尚未读取）",
        val fetchedAt: String = "",
        val sha256: String = "",
        val error: String = ""
    )

    data class ResolvedCounts(
        val total: Int,
        val originating: Int,
        val terminating: Int,
        val through: Int,
        val withPlatform: Int,
        val missingPlatform: Int
    )

    companion object {
        const val REFRESH_INTERVAL_MS = 45_000L
        const val RETRY_INTERVAL_MS = 12_000L
        const val STATION_SEARCH_LIMIT = 60
        private const val KEY_STATION = "stationscreen.station"
        private const val KEY_APPEARANCE = "stationscreen.appearance"
        private const val KEY_INTRO = "stationscreen.intro"
        private const val KEY_DEMO_TIMETABLE = "stationscreen.demo.timetable"
        private const val KEY_DEMO_POSITION = "stationscreen.demo.position"
        private const val KEY_RAIL_BOARD = "stationscreen.rail.board"
        private const val KEY_RAIL_VIEW = "stationscreen.rail.view"
        private const val KEY_ALERT_WARN = "stationscreen.alert.warnKm"
        private const val KEY_THEME = "stationscreen.theme"
        private const val KEY_FONT_SCALE = "stationscreen.fontScale"
        private const val KEY_REDUCE_MOTION = "stationscreen.reduceMotion"
        private const val KEY_NEWYEAR_BAR = "stationscreen.newYearBar"
        private const val KEY_VOICE_CHIME = "stationscreen.voice.chime"
        private const val PREFS = "stationscreen"
        val SPEEDS = listOf(1, 10, 60, 300)
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val api = ApiClient()
    private val appContext = context.applicationContext
    private val railRepo by lazy { RailDataRepository(context.applicationContext) }
    private val geoRepo by lazy { RailGeoRepository(context.applicationContext) }

    // MARK: - 05 列车预警（运行时拉取 rail_geo_data.js + 本机软件定位仅内存 + 阈值偏好持久化）
    /// 站坐标文件 rail_geo_data.js 的解析结果；null 表示尚未就绪。
    var railGeo by mutableStateOf<RailGeoData?>(null)
        private set
    var railGeoLoading by mutableStateOf(false)
        private set
    var railGeoError by mutableStateOf("")
        private set
    var railGeoCacheNotice by mutableStateOf("")
        private set
    var railGeoProgressBytes by mutableLongStateOf(0L)
        private set
    var railGeoProgressTotal by mutableLongStateOf(-1L)
        private set
    private var railGeoJob: kotlinx.coroutines.Job? = null

    /// 预警阈值（0.5–100 km，步长 0.5，默认 5）；唯一持久化到 SharedPreferences 的 05 偏好。
    var alertWarnKm by mutableStateOf(
        AlertRules.normalizeWarnKm(prefs.getFloat(KEY_ALERT_WARN, AlertRules.DEFAULT_WARN_KM.toFloat()).toDouble())
    )
        private set
    /// 本机软件定位结果：仅内存，离开 / 清除即清空，不写 SharedPreferences。
    var alertFix by mutableStateOf<AlertFix?>(null)
        private set
    /// idle / requesting / ok / denied / timeout / unavailable / error
    var alertGeoStatus by mutableStateOf("idle")
        private set
    var alertGeoMessage by mutableStateOf("")
        private set
    var alertScan by mutableStateOf<AlertScanResult?>(null)
        private set
    var alertScanning by mutableStateOf(false)
        private set
    var alertMonitorOn by mutableStateOf(AlertMonitorService.running)
        private set
    var alertMonitorStarting by mutableStateOf(false)
        private set
    var alertMonitorMessage by mutableStateOf("")
        private set
    private var alertScanJob: kotlinx.coroutines.Job? = null
    private val alertLocationClient by lazy { AlertLocationClient(appContext) }

    init {
        if (AlertMonitorService.running) {
            AlertMonitorService.lastFix?.let { alertFix = it; alertGeoStatus = "ok" }
        }
        AlertMonitorService.onFix = { fix ->
            alertFix = fix
            alertGeoStatus = "ok"
            alertGeoMessage = ""
            AlertEngine.invalidate()
            rescanAlerts()
        }
        AlertMonitorService.onRunningChanged = { on ->
            alertMonitorOn = on
            alertMonitorStarting = false
            if (on) {
                alertMonitorMessage = ""
                AlertMonitorService.lastFix?.let { if (alertFix == null) { alertFix = it; alertGeoStatus = "ok" } }
            } else {
                alertMonitorMessage = "后台监测已停止"
            }
        }
    }
    private val railViewHandler = Handler(Looper.getMainLooper())
    private var railViewZoom = 1f
    private var railViewFollow = true
    private var railViewLoaded = false
    private val railViewSaveRunnable = Runnable {
        try {
            prefs.edit().putString(
                KEY_RAIL_VIEW,
                JSONObject().put("zoom", railViewZoom.toDouble()).put("follow", railViewFollow).toString()
            ).apply()
        } catch (_: Exception) {
        }
    }

    /// 01 车站信息「车站语音播报」：本地推算时刻 + 云端合成 + 原生 MediaPlayer 播放。
    val voice = VoiceAnnouncer(context, scope)

    var mode by mutableStateOf(Mode.INFO)

    // MARK: - 03 / 04 本地演示板块（独立副本）
    /// 03 全新安装的默认虚拟时钟：与网站一致，从当天 08:10:00 起跑。
    private fun freshTimetableDefault(): DemoBoard {
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("GMT+8"))
        cal.set(java.util.Calendar.HOUR_OF_DAY, 8)
        cal.set(java.util.Calendar.MINUTE, 10)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return DemoBoard(baseMs = cal.timeInMillis, epochMs = System.currentTimeMillis())
    }

    var timetable by mutableStateOf(loadDemoBoard(KEY_DEMO_TIMETABLE, freshTimetableDefault()))
        private set
    var position by mutableStateOf(
        loadDemoBoard(KEY_DEMO_POSITION, DemoBoard(mapMode = "schematic"))
    )
        private set
    /// 虚拟时钟驱动出的当前时刻（毫秒），每秒由 tick 更新。
    var timetableNowMs by mutableLongStateOf(timetable.baseMs)
        private set
    var positionNowMs by mutableLongStateOf(position.baseMs)
        private set

    // MARK: - 03 全国铁路运行图（路路通离线包 rail_data.js）
    /// 已选线路 / 车次 / 晚点（独立存档）。
    var railBoard by mutableStateOf(loadRailBoard())
        private set
    /// 解析后的全国线路数据；null 表示尚未就绪（此时 03 回退原有本地演示）。
    var railData by mutableStateOf<RailData?>(null)
        private set
    var railLoading by mutableStateOf(false)
        private set
    /// 最近一次网络刷新失败原因（使用缓存时仍保留显示）。
    var railError by mutableStateOf("")
        private set
    /// 使用本地缓存时的提示（如「网络刷新失败，继续使用本地缓存」）。
    var railCacheNotice by mutableStateOf("")
        private set
    var railProgressBytes by mutableLongStateOf(0L)
        private set
    var railProgressTotal by mutableLongStateOf(-1L)
        private set
    private var railJob: kotlinx.coroutines.Job? = null
    /// 运行图 2× 等缩放时的横向拖动中心（分钟，内存态）。
    var timetableCenterMin by mutableStateOf<Double?>(null)
        private set

    var stations by mutableStateOf(Station.quickFallback)
    var directory by mutableStateOf(DirectoryInfo())
    /// 19 项铁路局选站数据（18 局 + 未归属）：随包 assets/bureau_data.json，启动后于 IO 线程解析。
    var bureauData by mutableStateOf<BureauData?>(null)
        private set
    /// 当前展开的铁路局：null = 自动跟随当前站所属局；"" = 已收起；其余为局名。
    var bureauOpen by mutableStateOf<String?>(null)
        private set
    var bureauCity by mutableStateOf("")
        private set
    var bureauQuery by mutableStateOf("")
        private set
    var selectedStationId by mutableStateOf(
        prefs.getString(KEY_STATION, null)?.takeIf { it.isNotEmpty() } ?: "fengtai"
    )
    val slots = mutableStateMapOf<String, StationSlot>()
    var nowMs by mutableLongStateOf(System.currentTimeMillis())

    /// 秒级 `nowMs` 的「分钟桶」（对齐到分钟边界）：分钟级派生（车次状态、大屏车次模型、日期）只订阅它，
    /// 每分钟最多重组一次，不跟着每秒走时抖动。
    var nowMinuteMs by mutableLongStateOf(System.currentTimeMillis().let { it - it % 60_000L })
        private set
    var pagerAnchorMs by mutableLongStateOf(System.currentTimeMillis())
    var showPicker by mutableStateOf(false)
    var showSettings by mutableStateOf(false)
    var infoQuery by mutableStateOf("")
    var infoScope by mutableStateOf(Scope.ALL)
    var infoHidePast by mutableStateOf(false)
    var boardSide by mutableStateOf(BoardRules.Direction.UP)
    var appearance by mutableStateOf(AppearanceMode.from(prefs.getString(KEY_APPEARANCE, null)))
        private set
    var introEnabled by mutableStateOf(prefs.getBoolean(KEY_INTRO, true))
        private set

    /// 主题配色（11 套，全 App 生效，持久化到 stationscreen.theme）。
    var theme by mutableStateOf(
        ThemeOption.fromRaw(prefs.getString(KEY_THEME, null)) ?: ThemeOption.fromLegacy(prefs.getString(KEY_APPEARANCE, null))
    )
        private set
    /// 界面字号倍率 0.9–1.3（全局缩放 sp 字号）。
    var fontScale by mutableStateOf(
        prefs.getFloat(KEY_FONT_SCALE, 1f).coerceIn(0.9f, 1.3f)
    )
        private set
    var reduceMotion by mutableStateOf(prefs.getBoolean(KEY_REDUCE_MOTION, false))
        private set
    var newYearBarEnabled by mutableStateOf(prefs.getBoolean(KEY_NEWYEAR_BAR, true))
        private set
    /// 发车提醒提示音偏好：normal 正常 / chime 仅发车铃 / off 关闭。
    var voiceChime by mutableStateOf(prefs.getString(KEY_VOICE_CHIME, "normal") ?: "normal")
        private set
    /// 设置页「前往 05 列车预警」/快捷跳转的待切页请求，由 Root 的 Pager 消费。
    var pendingTab by mutableStateOf<Mode?>(null)
        private set

    private var didStart = false

    // MARK: - 派生状态

    val currentStation: Station
        get() = stations.firstOrNull { it.id == selectedStationId } ?: Station.quickFallback[0]

    val currentSlot: StationSlot
        get() = slots[selectedStationId] ?: StationSlot()

    val quickStations: List<Station>
        get() = listOf("fengtai", "harbin").mapNotNull { id -> stations.firstOrNull { it.id == id } }

    val isCurrentStationQuick: Boolean
        get() = selectedStationId in Station.quickIds

    // MARK: - 生命周期与定时器

    fun start() {
        if (didStart) return
        didStart = true
        scope.launch {
            loadDirectory()
            refreshTrains(force = false)
        }
        scope.launch {
            if (bureauData == null) {
                val loaded = runCatching { withContext(Dispatchers.IO) { BureauData.load(appContext) } }.getOrNull()
                if (loaded != null) bureauData = loaded
            }
        }
    }

    /// 回到前台时立即校时并检查是否需要刷新。
    fun onResume() {
        tick(System.currentTimeMillis())
        scope.launch { refreshTrains(force = false) }
    }

    // MARK: - 03 运行时刻全国运行图：加载 / 刷新 / 状态

    private fun loadRailBoard(): RailBoard {
        val raw = prefs.getString(KEY_RAIL_BOARD, null) ?: return RailBoard()
        return try {
            val o = JSONObject(raw)
            val delays = mutableMapOf<String, Int>()
            val dj = o.optJSONObject("delays")
            if (dj != null) {
                for (k in dj.keys()) {
                    val v = dj.optInt(k, 0)
                    if (v > 0) delays[k] = v
                }
            }
            RailBoard(
                line = o.optString("line", ""),
                selected = o.optString("selected", ""),
                delays = delays
            )
        } catch (_: Exception) {
            RailBoard()
        }
    }

    private fun persistRailBoard(board: RailBoard) {
        try {
            val o = JSONObject()
            o.put("line", board.line)
            o.put("selected", board.selected)
            o.put("delays", JSONObject().also { d -> board.delays.forEach { (k, v) -> d.put(k, v) } })
            prefs.edit().putString(KEY_RAIL_BOARD, o.toString()).apply()
        } catch (_: Exception) {
        }
    }

    private fun updateRailBoard(next: RailBoard) {
        railBoard = next
        persistRailBoard(next)
    }

    /// 03 缩放 / 跟随的初始值（单独保存，不参与每秒重组）。
    fun railViewInitial(): Pair<Float, Boolean> {
        if (!railViewLoaded) {
            railViewLoaded = true
            try {
                val raw = prefs.getString(KEY_RAIL_VIEW, null)
                if (!raw.isNullOrEmpty()) {
                    val o = JSONObject(raw)
                    railViewZoom = o.optDouble("zoom", 1.0).toFloat().coerceIn(1f, 12f)
                    railViewFollow = o.optBoolean("follow", true)
                }
            } catch (_: Exception) {
            }
        }
        return Pair(railViewZoom, railViewFollow)
    }

    /// 缩放 / 跟随变化时防抖写入 SharedPreferences（300ms）。
    fun saveRailView(zoom: Float, follow: Boolean) {
        railViewZoom = zoom.coerceIn(1f, 12f)
        railViewFollow = follow
        railViewLoaded = true
        railViewHandler.removeCallbacks(railViewSaveRunnable)
        railViewHandler.postDelayed(railViewSaveRunnable, 300)
    }

    /// 首次进入 03 时开始加载：先读本地缓存立即显示，再尝试网络刷新。
    fun railEnsureLoaded() {
        if (railJob?.isActive == true) return
        if (railData != null && railError.isEmpty()) return
        startRailLoad(initial = railData == null)
    }

    /// 「刷新数据」/「重试」：强制从服务器重新下载。
    fun railRefresh() {
        if (railJob?.isActive == true) return
        startRailLoad(initial = railData == null)
    }

    private fun startRailLoad(initial: Boolean) {
        railLoading = true
        railError = ""
        railProgressBytes = 0L
        railProgressTotal = -1L
        railJob = scope.launch {
            try {
                if (railData == null) {
                    val cached = railRepo.loadCache()
                    if (cached != null) {
                        railData = cached
                        railCacheNotice = "已载入本地缓存，正在检查更新…"
                        AlertEngine.invalidate()
                    }
                }
                val fresh = railRepo.refresh { downloaded, total ->
                    scope.launch {
                        railProgressBytes = downloaded
                        railProgressTotal = total
                    }
                }
                railData = fresh
                railCacheNotice = ""
                railError = ""
                AlertEngine.invalidate()
                if (mode == Mode.ALERTS) rescanAlerts()
            } catch (e: Exception) {
                val msg = e.message ?: "加载失败"
                if (railData != null) {
                    railError = "网络刷新失败：$msg"
                    railCacheNotice = "继续使用本地缓存（${RailDataFormat.builtAtText(railData?.meta?.builtAt ?: "")}）"
                } else {
                    railError = msg
                    railCacheNotice = ""
                }
            } finally {
                railLoading = false
            }
        }
    }

    /// 切换线路：选中该线第一条显示车次，清空晚点，缩放/跟随复位（由界面同步 view 状态）。
    fun railSelectLine(name: String) {
        val data = railData ?: return
        val idx = data.index[name] ?: return
        val line = data.lines[idx]
        val first = line.displayTrains.firstOrNull()?.code ?: ""
        updateRailBoard(RailBoard(line = line.name, selected = first, delays = emptyMap()))
        saveRailView(1f, true)
    }

    fun railSelectTrain(code: String) {
        val b = railBoard
        if (b.selected == code || code.isEmpty()) return
        updateRailBoard(b.copy(selected = code))
    }

    fun railDelayTrain(code: String, mins: Int = 10) {
        if (code.isEmpty()) return
        val b = railBoard
        val delays = b.delays.toMutableMap()
        delays[code] = (delays[code] ?: 0) + mins
        updateRailBoard(b.copy(delays = delays, selected = code))
    }

    fun railClearDelay(code: String) {
        if (code.isEmpty()) return
        val b = railBoard
        val delays = b.delays.toMutableMap()
        delays.remove(code)
        updateRailBoard(b.copy(delays = delays, selected = code))
    }

    /// 每秒由界面时钟驱动：更新时间、触发 45 秒自动刷新 / 12 秒失败重试 / 20 秒翻页。
    fun tick(now: Long) {
        nowMs = now
        val minute = now - now % 60_000L
        if (minute != nowMinuteMs) nowMinuteMs = minute
        timetableNowMs = demoNowMs(timetable, now)
        positionNowMs = demoNowMs(position, now)
        autoRefreshIfNeeded()
        if (mode == Mode.INFO) {
            voice.onTick(currentSlot.payload, selectedStationId, now)
        }
        if (mode == Mode.ALERTS) alertTick(now)
    }

    // MARK: - 05 列车预警：站坐标加载 / 本机定位 / 阈值 / 扫描 / 后台监测

    fun railGeoEnsureLoaded() {
        if (railGeoJob?.isActive == true) return
        if (railGeo != null && railGeoError.isEmpty()) return
        startRailGeoLoad(initial = railGeo == null)
    }

    fun railGeoRefresh() {
        if (railGeoJob?.isActive == true) return
        startRailGeoLoad(initial = railGeo == null)
    }

    private fun startRailGeoLoad(initial: Boolean) {
        railGeoLoading = true
        railGeoError = ""
        railGeoProgressBytes = 0L
        railGeoProgressTotal = -1L
        railGeoJob = scope.launch {
            try {
                if (railGeo == null) {
                    val cached = geoRepo.loadCache()
                    if (cached != null) {
                        railGeo = cached
                        railGeoCacheNotice = "已载入本地缓存，正在检查更新…"
                        AlertEngine.invalidate()
                    }
                }
                val fresh = geoRepo.refresh { downloaded, total ->
                    scope.launch {
                        railGeoProgressBytes = downloaded
                        railGeoProgressTotal = total
                    }
                }
                railGeo = fresh
                railGeoCacheNotice = ""
                railGeoError = ""
                AlertEngine.invalidate()
                alertScan = null
                rescanAlerts()
            } catch (e: Exception) {
                val msg = e.message ?: "加载失败"
                if (railGeo != null) {
                    railGeoError = "网络刷新失败：$msg"
                    railGeoCacheNotice = "继续使用本地缓存（${RailDataFormat.builtAtText(railGeo?.builtAt ?: "")}）"
                } else {
                    railGeoError = msg
                    railGeoCacheNotice = ""
                }
            } finally {
                railGeoLoading = false
            }
        }
    }

    fun railCacheBytes(): Long = railRepo.cacheSizeBytes()

    fun railGeoCacheBytes(): Long = geoRepo.cacheSizeBytes()

    val alertLocated: Boolean
        get() = alertGeoStatus == "ok" && alertFix != null

    fun alertTick(now: Long) {
        if (alertLocated && railData != null && railGeo != null) {
            val scan = alertScan
            if (scan == null || scan.nowMs / 1000 != now / 1000 || scan.warnKm != alertWarnKm) rescanAlerts(now)
        }
    }

    /// 重新扫描：全量扫描结果由 AlertEngine 按 秒|坐标 缓存，阈值变化只重新过滤。
    fun rescanAlerts(now: Long = System.currentTimeMillis()) {
        val data = railData ?: return
        val geo = railGeo ?: return
        val fix = alertFix ?: run { alertScan = null; return }
        if (alertScanJob?.isActive == true) return
        alertScanning = true
        val warn = alertWarnKm
        alertScanJob = scope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    AlertEngine.scan(now, data, geo, GeoCoord(fix.lat, fix.lon), warn)
                } catch (_: Exception) {
                    null
                }
            }
            alertScanning = false
            if (result != null && fix === alertFix) {
                alertScan = result
                if (alertMonitorOn || AlertMonitorService.running) updateMonitorSummary(result)
            }
        }
    }

    private fun updateMonitorSummary(scan: AlertScanResult) {
        val warnTxt = AlertRules.alertWarnText(scan.warnKm)
        val hit = scan.hits.firstOrNull()
        val nearest = scan.nearest
        val text = when {
            hit != null -> String.format(
                java.util.Locale.US,
                "阈值 %s km 内命中 %d 趟 · 最近 %s 次（%s）%.2f km · 估算 · 非实时",
                warnTxt, scan.hits.size, hit.trainNo, hit.lineName, hit.distanceKm
            )
            nearest != null -> String.format(
                java.util.Locale.US,
                "阈值 %s km 内暂无命中 · 最近 %s 次 %.2f km（阈值外）· 估算 · 非实时",
                warnTxt, nearest.trainNo, nearest.distanceKm
            )
            else -> "阈值 $warnTxt km · 当前无可估算在途车次 · 估算 · 非实时"
        }
        AlertMonitorService.updateSummary(appContext, text)
    }

    /// 用户点击「获取软件定位」后只请求一次（权限由界面先通过系统弹窗申请）。
    fun requestAlertLocation() {
        if (alertGeoStatus == "requesting") return
        alertGeoStatus = "requesting"
        alertGeoMessage = ""
        alertLocationClient.requestOnce { fix, status ->
            if (fix != null) {
                alertFix = fix
                alertGeoStatus = "ok"
                alertGeoMessage = ""
                AlertEngine.invalidate()
                alertScan = null
                rescanAlerts()
            } else {
                alertFix = null
                alertScan = null
                alertGeoStatus = status
                alertGeoMessage = when (status) {
                    "denied" -> "定位授权被拒绝：需要允许定位权限才能按距离筛选。"
                    "timeout" -> "定位超时：12 秒内未取得设备定位，请到开阔处重试。"
                    "unavailable" -> "设备暂不可用：GPS 与网络定位均未开启。"
                    else -> "定位失败"
                }
            }
        }
    }

    fun markAlertPermissionDenied() {
        alertFix = null
        alertScan = null
        alertGeoStatus = "denied"
        alertGeoMessage = "定位授权被拒绝：需要允许定位权限才能按距离筛选。"
    }

    fun clearAlertLocation() {
        alertLocationClient.cancel()
        if (alertMonitorOn || AlertMonitorService.running || alertMonitorStarting) stopAlertMonitor()
        alertFix = null
        alertGeoStatus = "idle"
        alertGeoMessage = ""
        alertScan = null
        AlertEngine.invalidate()
        AlertMonitorService.updateSummary(appContext, "已清除定位")
    }

    fun setAlertWarnKm(value: Double): Double {
        val w = AlertRules.normalizeWarnKm(value)
        alertWarnKm = w
        prefs.edit().putFloat(KEY_ALERT_WARN, w.toFloat()).apply()
        rescanAlerts()
        return w
    }

    fun startAlertMonitor() {
        if (alertMonitorOn || alertMonitorStarting) return
        if (!AlertMonitorService.hasLocationPermission(appContext)) {
            alertMonitorMessage = "需要先授予定位权限。"
            return
        }
        alertMonitorStarting = true
        alertMonitorMessage = ""
        val ok = AlertMonitorService.start(appContext)
        if (!ok) {
            alertMonitorStarting = false
            alertMonitorMessage = "无法启动后台监测（系统限制）。"
        }
    }

    fun stopAlertMonitor() {
        alertMonitorStarting = false
        AlertMonitorService.stop(appContext)
        alertMonitorOn = false
        alertMonitorMessage = "后台监测已停止"
    }

    fun toggleAlertMonitor() {
        if (alertMonitorOn || alertMonitorStarting) stopAlertMonitor() else startAlertMonitor()
    }

    // MARK: - 设置：主题 / 字号 / 减少动效 / 提示音偏好

    fun updateTheme(value: ThemeOption) {
        theme = value
        prefs.edit().putString(KEY_THEME, value.raw).apply()
    }

    fun updateFontScale(value: Float) {
        fontScale = value.coerceIn(0.9f, 1.3f)
        prefs.edit().putFloat(KEY_FONT_SCALE, fontScale).apply()
    }

    fun updateReduceMotion(value: Boolean) {
        reduceMotion = value
        prefs.edit().putBoolean(KEY_REDUCE_MOTION, value).apply()
    }

    fun updateNewYearBar(value: Boolean) {
        newYearBarEnabled = value
        prefs.edit().putBoolean(KEY_NEWYEAR_BAR, value).apply()
    }

    fun updateVoiceChime(value: String) {
        voiceChime = value
        prefs.edit().putString(KEY_VOICE_CHIME, value).apply()
    }

    fun requestTab(mode: Mode) {
        pendingTab = mode
    }

    fun clearPendingTab() {
        pendingTab = null
    }

    // MARK: - 各板块独立重置

    fun resetSection(mode: Mode) {
        when (mode) {
            Mode.INFO -> {
                infoQuery = ""
                infoScope = Scope.ALL
                infoHidePast = false
                refreshAction()
            }
            Mode.BOARD -> {
                boardSide = BoardRules.Direction.UP
                pagerAnchorMs = System.currentTimeMillis()
            }
            Mode.TIMETABLE -> {
                val data = railData
                val name = data?.meta?.defaultLine?.takeIf { it.isNotEmpty() } ?: "京沪高速线"
                val idx = data?.index?.get(name) ?: 0
                val line = data?.lines?.getOrNull(idx)
                val first = line?.displayTrains?.firstOrNull()?.code ?: ""
                updateRailBoard(RailBoard(line = line?.name ?: name, selected = first, delays = emptyMap()))
                saveRailView(1f, true)
                timetableCenterMin = null
            }
            Mode.POSITION -> {
                applyDemo(DemoKind.POSITION, DemoBoard(mapMode = "schematic"))
            }
            Mode.ALERTS -> {
                alertWarnKm = AlertRules.DEFAULT_WARN_KM
                prefs.edit().putFloat(KEY_ALERT_WARN, AlertRules.DEFAULT_WARN_KM.toFloat()).apply()
                clearAlertLocation()
                AlertEngine.invalidate()
            }
            Mode.SETTINGS -> {}
        }
    }

    // MARK: - 03 / 04 本地演示板块：独立状态与虚拟时钟

    private fun demoNowMs(board: DemoBoard, hostNow: Long): Long =
        board.baseMs + if (board.running) (hostNow - board.epochMs) * board.speed.toLong() else 0L

    fun demoBoard(kind: DemoKind): DemoBoard = if (kind == DemoKind.TIMETABLE) timetable else position

    private fun loadDemoBoard(key: String, fallback: DemoBoard): DemoBoard {
        val raw = prefs.getString(key, null) ?: return fallback
        return try {
            val o = JSONObject(raw)
            val station = o.optString("station", fallback.station)
                .takeIf { it in LocalDemo.stationOrder } ?: fallback.station
            val routes = LocalDemo.routesFor(station)
            val routeId = o.optString("routeId", routes.first().id)
                .takeIf { id -> routes.any { it.id == id } } ?: routes.first().id
            val route = LocalDemo.routeFor(station, routeId)
            val selected = o.optString("selected", route.trains.first().id)
                .takeIf { id -> route.trains.any { it.id == id } } ?: route.trains.first().id
            val delays = mutableMapOf<String, Int>()
            val dj = o.optJSONObject("delays")
            if (dj != null) {
                for (k in dj.keys()) {
                    val v = dj.optInt(k, 0)
                    if (v > 0) delays[k] = v
                }
            }
            val speed = o.optInt("speed", 1).takeIf { it in SPEEDS } ?: 1
            val baseMs = o.optLong("baseMs", System.currentTimeMillis())
            val epochMs = o.optLong("epochMs", System.currentTimeMillis())
            val mapMode = if (o.optString("mapMode", "schematic") == "satellite") "satellite" else "schematic"
            val zoom = o.optDouble("zoom", 1.0).toFloat().let { z ->
                when {
                    z >= 1.9f -> 2f
                    z >= 1.4f -> 1.5f
                    else -> 1f
                }
            }
            return DemoBoard(
                station = station, routeId = routeId, selected = selected, zoom = zoom,
                delays = delays, speed = speed, running = o.optBoolean("running", true),
                baseMs = baseMs, epochMs = epochMs, mapMode = mapMode
            )
        } catch (_: Exception) {
            fallback
        }
    }

    private fun persistDemo(kind: DemoKind, board: DemoBoard) {
        try {
            val o = JSONObject()
            o.put("station", board.station)
            o.put("routeId", board.routeId)
            o.put("selected", board.selected)
            o.put("zoom", board.zoom.toDouble())
            o.put("delays", JSONObject().also { d -> board.delays.forEach { (k, v) -> d.put(k, v) } })
            o.put("speed", board.speed)
            o.put("running", board.running)
            o.put("baseMs", board.baseMs)
            o.put("epochMs", board.epochMs)
            o.put("mapMode", board.mapMode)
            val key = if (kind == DemoKind.TIMETABLE) KEY_DEMO_TIMETABLE else KEY_DEMO_POSITION
            prefs.edit().putString(key, o.toString()).apply()
        } catch (_: Exception) {
        }
    }

    private fun applyDemo(kind: DemoKind, next: DemoBoard, hostNow: Long = System.currentTimeMillis()) {
        val updated = if (next.running) next.copy(baseMs = next.baseMs, epochMs = next.epochMs) else next
        if (kind == DemoKind.TIMETABLE) {
            timetable = updated
            timetableNowMs = demoNowMs(updated, hostNow)
        } else {
            position = updated
            positionNowMs = demoNowMs(updated, hostNow)
        }
        persistDemo(kind, updated)
    }

    /// 当前虚拟时刻（不依赖每秒 tick，动作发生时即时结算）。
    fun demoNow(kind: DemoKind): Long {
        val host = System.currentTimeMillis()
        return if (kind == DemoKind.TIMETABLE) demoNowMs(timetable, host) else demoNowMs(position, host)
    }

    fun toggleDemoClock(kind: DemoKind) {
        val b = demoBoard(kind)
        val host = System.currentTimeMillis()
        val next = if (b.running) {
            b.copy(baseMs = demoNowMs(b, host), running = false)
        } else {
            b.copy(epochMs = host, running = true)
        }
        applyDemo(kind, next, host)
    }

    fun setDemoSpeed(kind: DemoKind, speed: Int) {
        val b = demoBoard(kind)
        val host = System.currentTimeMillis()
        val next = b.copy(baseMs = demoNowMs(b, host), speed = speed, epochMs = host)
        applyDemo(kind, next, host)
    }

    fun jumpDemoClock(kind: DemoKind, hh: Int, mm: Int) {
        if (hh !in 0..23 || mm !in 0..59) return
        val b = demoBoard(kind)
        val host = System.currentTimeMillis()
        val nowVirtual = demoNowMs(b, host)
        val target = LocalDemoRules.jumpToClock(nowVirtual, hh, mm)
        val next = b.copy(baseMs = target, epochMs = host, running = true)
        applyDemo(kind, next, host)
    }

    fun setDemoStation(kind: DemoKind, stationId: String) {
        if (stationId !in LocalDemo.stationOrder) return
        val b = demoBoard(kind)
        if (b.station == stationId) return
        val route = LocalDemo.routesFor(stationId).first()
        val next = b.copy(
            station = stationId, routeId = route.id,
            selected = route.trains.first().id,
            delays = emptyMap(), zoom = 1f
        )
        if (kind == DemoKind.TIMETABLE) timetableCenterMin = null
        applyDemo(kind, next, System.currentTimeMillis())
    }

    fun setDemoRoute(kind: DemoKind, routeId: String) {
        val b = demoBoard(kind)
        val route = LocalDemo.routeFor(b.station, routeId)
        if (route.id == b.routeId) return
        val next = b.copy(routeId = route.id, selected = route.trains.first().id, delays = emptyMap())
        if (kind == DemoKind.TIMETABLE) timetableCenterMin = null
        applyDemo(kind, next, System.currentTimeMillis())
    }

    fun selectDemoTrain(kind: DemoKind, trainId: String) {
        val b = demoBoard(kind)
        if (b.selected == trainId) return
        applyDemo(kind, b.copy(selected = trainId), System.currentTimeMillis())
    }

    fun setTimetableZoom(zoom: Float) {
        val b = timetable
        timetableCenterMin = null
        applyDemo(DemoKind.TIMETABLE, b.copy(zoom = zoom), System.currentTimeMillis())
    }

    fun updateTimetableCenterMin(min: Double?) {
        timetableCenterMin = min
    }

    fun setPositionMapMode(mode: String) {
        val b = position
        val normalized = if (mode == "satellite") "satellite" else "schematic"
        if (b.mapMode == normalized) return
        applyDemo(DemoKind.POSITION, b.copy(mapMode = normalized), System.currentTimeMillis())
    }

    fun delayDemoTrain(kind: DemoKind, trainId: String, mins: Int = 10) {
        val b = demoBoard(kind)
        val delays = b.delays.toMutableMap()
        delays[trainId] = (delays[trainId] ?: 0) + mins
        applyDemo(kind, b.copy(delays = delays, selected = trainId), System.currentTimeMillis())
    }

    fun clearDemoDelay(kind: DemoKind, trainId: String) {
        val b = demoBoard(kind)
        val delays = b.delays.toMutableMap()
        delays.remove(trainId)
        applyDemo(kind, b.copy(delays = delays, selected = trainId), System.currentTimeMillis())
    }

    private fun autoRefreshIfNeeded() {
        val slot = currentSlot
        if (slot.loading) return
        val last = slot.lastAttemptMs
        if (last != null) {
            val interval = if (slot.error.isEmpty()) REFRESH_INTERVAL_MS else RETRY_INTERVAL_MS
            if (nowMs - last < interval) return
        }
        scope.launch { refreshTrains(force = false) }
    }

    fun switchMode(newMode: Mode) {
        val previous = mode
        if (newMode == Mode.BOARD && mode != Mode.BOARD) {
            pagerAnchorMs = System.currentTimeMillis()
        }
        if ((newMode == Mode.INFO) != (previous == Mode.INFO)) {
            // 离开或返回 01 车站信息：停止当前播报并重新计时（对齐网页端 armedAt 行为）。
            voice.rearm()
        }
        if (newMode == Mode.ALERTS) {
            if (previous != Mode.ALERTS) {
                railEnsureLoaded()
                railGeoEnsureLoaded()
            }
            rescanAlerts()
        }
        if (newMode == Mode.SETTINGS) showSettings = false
        mode = newMode
    }

    fun updateAppearance(value: AppearanceMode) {
        appearance = value
        prefs.edit().putString(KEY_APPEARANCE, value.raw).apply()
    }

    /// 启动动画（550W 片头）开关，默认开启；仅冷启动时生效。
    fun updateIntroEnabled(value: Boolean) {
        introEnabled = value
        prefs.edit().putBoolean(KEY_INTRO, value).apply()
    }

    // MARK: - 全国车站目录

    suspend fun loadDirectory() {
        if (directory.loading) return
        directory = directory.copy(loading = true)
        try {
            val response = withContext(Dispatchers.IO) { api.fetchStations() }
            if (response.stations.isEmpty()) {
                throw ApiException(response.error ?: "车站目录为空")
            }
            val list = response.stations.toMutableList()
            // 目录中若缺失 fengtai / harbin（快捷站），用内置两站兜底补齐。
            for (quick in Station.quickFallback) {
                if (list.none { it.id == quick.id }) list.add(0, quick)
            }
            stations = list
            directory = DirectoryInfo(
                loading = false,
                loaded = true,
                count = response.count ?: list.size,
                sourceName = response.sourceName ?: "12306 车站名称字典快照",
                fetchedAt = response.fetchedAt ?: "",
                sha256 = response.sha256 ?: "",
                error = if (response.fallback) "全国车站目录快照不可用，已回退内置两站快捷" else ""
            )
            if (stations.none { it.id == selectedStationId }) {
                selectStation("fengtai", refresh = false)
            }
        } catch (e: Exception) {
            directory = DirectoryInfo(
                loading = false,
                loaded = true,
                count = stations.size,
                sourceName = "内置两站（全国目录不可用）",
                error = e.message ?: "读取车站目录失败"
            )
        }
    }

    // MARK: - 车次数据

    suspend fun refreshTrains(force: Boolean) {
        val id = selectedStationId
        val existing = slots[id] ?: StationSlot()
        if (existing.loading) return
        val last = existing.lastAttemptMs
        if (!force && last != null) {
            val interval = if (existing.error.isEmpty()) REFRESH_INTERVAL_MS else RETRY_INTERVAL_MS
            if (System.currentTimeMillis() - last < interval) return
        }
        slots[id] = existing.copy(loading = true, lastAttemptMs = System.currentTimeMillis())

        try {
            val response = withContext(Dispatchers.IO) { api.fetchTrains(id) }
            val updated = slots[id] ?: StationSlot()
            if (!response.ok) {
                throw ApiException(response.error ?: "车次接口返回错误")
            }
            val returned = response.station?.id ?: ""
            if (returned.isNotEmpty() && returned != id) {
                throw ApiException("车次接口返回的车站与请求不一致")
            }
            slots[id] = updated.copy(loading = false, payload = response, error = "")
        } catch (e: Exception) {
            val updated = slots[id] ?: StationSlot()
            slots[id] = updated.copy(loading = false, error = e.message ?: "读取车次失败")
        }
    }

    /// 立即强制刷新当前车站（「立即刷新」/「重新加载」按钮）。
    fun refreshAction() {
        scope.launch { refreshTrains(force = true) }
    }

    fun selectStation(id: String, refresh: Boolean = true) {
        if (id.isEmpty()) return
        selectedStationId = id
        prefs.edit().putString(KEY_STATION, id).apply()
        pagerAnchorMs = System.currentTimeMillis()
        showPicker = false
        voice.rearm()
        if (refresh) {
            scope.launch { refreshTrains(force = false) }
        }
    }

    // MARK: - 按 19 铁路局选站（v1.0.14）

    /// 当前站所属铁路局简称（未知归「未归属」）。
    val currentBureau: String
        get() = bureauData?.bureauOf(selectedStationId)
            ?: when (selectedStationId) {
                "harbin" -> "哈尔滨局"
                "fengtai" -> "北京局"
                else -> "未归属"
            }

    /// 实际展开的铁路局（null → 跟随当前站所属局；"" → 收起）。
    val openBureau: String
        get() = bureauOpen ?: currentBureau

    fun pickBureau(name: String) {
        val current = openBureau
        bureauOpen = if (current == name) "" else name
        bureauCity = ""
        bureauQuery = ""
    }

    fun pickBureauCity(name: String) {
        bureauCity = if (bureauCity == name) "" else name
    }

    fun collapseBureau() {
        bureauOpen = ""
    }

    fun updateBureauQuery(value: String) {
        bureauQuery = value
    }

    /// 某铁路局辖区的车站（按城市顺序 → 站序号排序；带城市 / 关键词筛选；不编造车站）。
    fun bureauStations(bureau: String): List<Station> {
        val data = bureauData ?: return emptyList()
        val rec = data.record(bureau) ?: return emptyList()
        val cityOrder = rec.cities.withIndex().associate { it.value.name to it.index }
        val q = bureauQuery.trim().lowercase().replace(" ", "")
        val city = bureauCity
        val rows = mutableListOf<Pair<Station, Int>>()
        for (station in stations) {
            if (data.bureauOf(station.id) != bureau) continue
            if (city.isNotEmpty() && station.city != city) continue
            var rank = 0
            if (q.isNotEmpty()) {
                rank = searchRank(station, q)
                if (rank >= 99) continue
            }
            rows.add(station to rank)
        }
        return rows.sortedWith(
            compareBy<Pair<Station, Int>> { it.second }
                .thenBy { cityOrder[it.first.city] ?: 9999 }
                .thenBy { it.first.index }
                .thenBy { it.first.id }
        ).map { it.first }
    }

    // MARK: - 01 车站信息筛选

    fun filteredTrains(payload: TrainsResponse): List<Train> {
        var rows = payload.trains
        rows = when (infoScope) {
            Scope.ALL -> rows
            Scope.ORIGIN -> rows.filter { it.originAtStation }
            Scope.TERMINAL -> rows.filter { it.terminatesAtStation }
            Scope.THROUGH -> rows.filter { !it.originAtStation && !it.terminatesAtStation }
        }
        if (infoHidePast) {
            val dateKey = payload.date
            // 用分钟桶：筛选结果每分钟最多变一次，避免每秒重算整张列表。
            val current = nowMinuteMs
            rows = rows.filter { train ->
                val key = BoardRules.trainStatus(train, dateKey, current).key
                key != "departed" && key != "arrived"
            }
        }
        val query = infoQuery.trim().lowercase()
        if (query.isNotEmpty()) {
            rows = rows.filter { train ->
                val fields = listOf(
                    train.trainNo,
                    train.origin ?: "",
                    train.destination ?: "",
                    train.type,
                    train.platform ?: ""
                )
                fields.any { it.lowercase().contains(query) }
            }
        }
        return rows
    }

    fun resolvedCounts(payload: TrainsResponse): ResolvedCounts {
        val trains = payload.trains
        val total = payload.counts?.total ?: trains.size
        val originating = payload.counts?.originating ?: trains.count { it.originAtStation }
        val terminating = payload.counts?.terminating ?: trains.count { it.terminatesAtStation }
        val through = payload.counts?.through ?: trains.count { !it.originAtStation && !it.terminatesAtStation }
        val withPlatform = payload.counts?.withPlatform ?: trains.count { !(it.platform ?: "").isEmpty() }
        val missingPlatform = payload.counts?.missingPlatform ?: max(0, total - withPlatform)
        return ResolvedCounts(total, originating, terminating, through, withPlatform, missingPlatform)
    }

    // MARK: - 全国车站搜索（站名 / 拼音 / 缩写 / 电报码 / id）

    fun searchStations(rawQuery: String): List<Station> {
        val query = rawQuery.trim().lowercase().replace(" ", "")
        if (query.isEmpty()) return emptyList()
        val ranked = mutableListOf<Pair<Station, Int>>()
        for (station in stations) {
            val rank = searchRank(station, query)
            if (rank < 99) ranked.add(station to rank)
        }
        ranked.sortWith(
            compareBy<Pair<Station, Int>> { it.second }
                .thenBy { it.first.index }
                .thenBy { it.first.id }
        )
        return ranked.take(STATION_SEARCH_LIMIT).map { it.first }
    }

    private fun searchRank(station: Station, query: String): Int {
        val fields = listOf(
            station.id, station.code, station.name, station.full,
            station.pinyin, station.shortPinyin, station.searchAbbr
        )
        var best = 99
        for (raw in fields) {
            val value = raw.lowercase()
            if (value.isEmpty()) continue
            when {
                value == query -> best = minOf(best, 0)
                value.startsWith(query) -> best = minOf(best, 1)
                value.contains(query) -> best = minOf(best, 2)
            }
        }
        val city = station.city.lowercase()
        if (city.isNotEmpty() && city.contains(query)) {
            best = minOf(best, 3)
        }
        return best
    }

    // MARK: - 文案辅助

    fun nextRefreshText(slot: StationSlot): String {
        val last = slot.lastAttemptMs ?: return "—"
        val interval = if (slot.error.isEmpty()) REFRESH_INTERVAL_MS else RETRY_INTERVAL_MS
        val remaining = max(0, ceil((interval - (nowMs - last)) / 1000.0).toInt())
        return "$remaining 秒"
    }

    fun ageText(payload: TrainsResponse): String {
        val ms = payload.fetchedAtMs ?: return "—"
        val seconds = max(0, ((nowMs - ms) / 1000.0).toInt())
        if (seconds < 60) return "$seconds 秒前"
        return "${seconds / 60} 分钟前"
    }

    fun fetchedClockText(payload: TrainsResponse): String {
        payload.fetchedAtMs?.let { return BoardRules.bjClockText(it.toLong()) }
        val raw = payload.fetchedAt
        if (!raw.isNullOrEmpty()) return raw
        return "—"
    }
}
