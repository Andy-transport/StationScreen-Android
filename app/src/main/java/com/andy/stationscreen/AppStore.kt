package com.andy.stationscreen

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.max

class AppStore(context: Context, private val scope: CoroutineScope) {

    enum class Mode(val eyebrow: String, val title: String, val subtitle: String, val tabTitle: String) {
        INFO(
            "01 / STATION LIVE", "车站信息", "非官方 12306 小程序接口代理 · 不含正晚点", "车站信息"
        ),
        BOARD(
            "02 / SHOWBOARD", "车站大屏", "左列上行 · 右列下行 · 1 小时内检票 / 候车优先（本地推断）", "车站大屏"
        )
    }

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
        private const val PREFS = "stationscreen"
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val api = ApiClient()

    var mode by mutableStateOf(Mode.INFO)
    var stations by mutableStateOf(Station.quickFallback)
    var directory by mutableStateOf(DirectoryInfo())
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
    }

    /// 回到前台时立即校时并检查是否需要刷新。
    fun onResume() {
        tick(System.currentTimeMillis())
        scope.launch { refreshTrains(force = false) }
    }

    /// 每秒由界面时钟驱动：更新时间、触发 45 秒自动刷新 / 12 秒失败重试 / 20 秒翻页。
    fun tick(now: Long) {
        nowMs = now
        val minute = now - now % 60_000L
        if (minute != nowMinuteMs) nowMinuteMs = minute
        autoRefreshIfNeeded()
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
        if (newMode == Mode.BOARD && mode != Mode.BOARD) {
            pagerAnchorMs = System.currentTimeMillis()
        }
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
        if (refresh) {
            scope.launch { refreshTrains(force = false) }
        }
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
