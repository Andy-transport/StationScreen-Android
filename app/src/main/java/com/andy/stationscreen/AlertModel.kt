package com.andy.stationscreen

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

// MARK: - 05 列车预警数据模型（对齐网站 site/geo_satellite_model.js v1.10.0 与 app.js 05 / ALERTS）

data class GeoCoord(val lat: Double, val lon: Double)

/// 站点坐标文件 rail_geo_data.js（station-screen.rail-geo-data.v1）的本地解析结果。
class RailGeoData(
    val stations: Map<String, GeoCoord>,
    val lineDistances: Map<String, Map<String, IntArray>>,
    val builtAt: String,
    val fromCache: Boolean,
    val loadedAtMs: Long
)

/// 运行时直拉 rail_geo_data.js：下载到 .tmp → 流式解析校验 → 原子替换 filesDir/rail_geo_data.js。
class RailGeoRepository(context: Context) {

    companion object {
        const val RAIL_GEO_URL = ApiClient.BASE_URL + "/site/rail_geo_data.js"
        private const val CACHE_NAME = "rail_geo_data.js"
        private const val MIN_VALID_BYTES = 300_000L
        private val MARK_META = "export const RAIL_GEO_META = ".toByteArray(Charsets.UTF_8)
        private val MARK_STATIONS = "export const RAIL_STATION_GEO = ".toByteArray(Charsets.UTF_8)
        private val MARK_DISTANCES = "export const RAIL_LINE_DISTANCES = ".toByteArray(Charsets.UTF_8)
    }

    private val cacheFile = File(context.applicationContext.filesDir, CACHE_NAME)
    private val tmpFile = File(context.applicationContext.filesDir, "$CACHE_NAME.tmp")

    fun hasCache(): Boolean = cacheFile.exists() && cacheFile.length() > MIN_VALID_BYTES

    fun cacheSizeBytes(): Long = if (cacheFile.exists()) cacheFile.length() else 0L

    suspend fun loadCache(): RailGeoData? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (!hasCache()) return@withContext null
        try {
            parseFile(cacheFile, fromCache = true)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun refresh(onProgress: (downloaded: Long, total: Long) -> Unit): RailGeoData =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            download(tmpFile, onProgress)
            val data = parseFile(tmpFile, fromCache = false)
            if (cacheFile.exists()) cacheFile.delete()
            if (!tmpFile.renameTo(cacheFile)) {
                tmpFile.copyTo(cacheFile, overwrite = true)
                tmpFile.delete()
            }
            data
        }

    private fun download(dest: File, onProgress: (Long, Long) -> Unit) {
        val connection: HttpURLConnection = try {
            URL(RAIL_GEO_URL).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw ApiException("站坐标数据地址无效")
        }
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.useCaches = false
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Accept", "application/javascript, text/javascript, */*")
            connection.setRequestProperty("Cache-Control", "no-cache")
            val code = try {
                connection.responseCode
            } catch (e: SocketTimeoutException) {
                throw ApiException("请求超时，请检查网络或稍后重试")
            } catch (e: UnknownHostException) {
                throw ApiException("无法连接车站数据服务器")
            } catch (e: java.net.ConnectException) {
                throw ApiException("无法连接车站数据服务器")
            } catch (e: java.io.IOException) {
                throw ApiException("网络不可用，请检查网络连接")
            }
            if (code !in 200..299) throw ApiException("站坐标数据返回 HTTP $code")
            val total = connection.contentLengthLong
            var read = 0L
            var lastReport = 0L
            val buffer = ByteArray(32 * 1024)
            try {
                connection.inputStream.use { input ->
                    if (dest.exists()) dest.delete()
                    FileOutputStream(dest).use { out ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            read += n
                            val now = System.currentTimeMillis()
                            if (now - lastReport >= 150) {
                                lastReport = now
                                try { onProgress(read, total) } catch (_: Exception) {}
                            }
                        }
                        out.flush()
                    }
                }
            } catch (e: java.io.IOException) {
                throw ApiException("下载中断：${e.message ?: "网络异常"}")
            }
            try { onProgress(read, total) } catch (_: Exception) {}
            if (read < MIN_VALID_BYTES) throw ApiException("站坐标数据不完整（仅 $read 字节）")
        } finally {
            connection.disconnect()
        }
    }

    private fun parseFile(file: File, fromCache: Boolean): RailGeoData {
        FileInputStream(file).use { fis ->
            val input = BufferedInputStream(fis, 64 * 1024)
            var builtAt = ""
            if (scanTo(input, MARK_META)) {
                val metaBuf = ByteArrayOutputStream()
                var prev = -1
                while (true) {
                    val b = input.read()
                    if (b < 0) break
                    metaBuf.write(b)
                    if (prev == '}'.code && b == ';'.code) break
                    prev = b
                }
                try {
                    val metaText = metaBuf.toString("UTF-8").trim().trimEnd(';')
                    builtAt = JSONObject(metaText).optString("builtAt", "")
                } catch (_: Exception) {
                }
            }
            if (!scanTo(input, MARK_STATIONS)) throw ApiException("站坐标数据格式异常：缺少 RAIL_STATION_GEO")
            val stations = HashMap<String, GeoCoord>(4096)
            val reader = JsonReader(InputStreamReader(input, Charsets.UTF_8))
            try {
                reader.beginObject()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    var lat = Double.NaN
                    var lon = Double.NaN
                    if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                        reader.beginArray()
                        var idx = 0
                        while (reader.hasNext()) {
                            val v = when (reader.peek()) {
                                JsonToken.NUMBER -> reader.nextDouble()
                                JsonToken.STRING -> reader.nextString().toDoubleOrNull() ?: Double.NaN
                                JsonToken.NULL -> { reader.nextNull(); Double.NaN }
                                else -> { reader.skipValue(); Double.NaN }
                            }
                            if (idx == 0) lat = v else if (idx == 1) lon = v
                            idx++
                        }
                        reader.endArray()
                    } else {
                        reader.skipValue()
                    }
                    if (lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) {
                        stations[name] = GeoCoord(lat, lon)
                    }
                }
                reader.endObject()
            } catch (e: Exception) {
                throw ApiException("站坐标数据解析失败：${e.message ?: "格式错误"}")
            }
            if (stations.isEmpty()) throw ApiException("站坐标数据为空")

            val distances = HashMap<String, Map<String, IntArray>>(600)
            if (scanTo(input, MARK_DISTANCES)) {
                try {
                    val r2 = JsonReader(InputStreamReader(input, Charsets.UTF_8))
                    r2.beginObject()
                    while (r2.hasNext()) {
                        val lineName = r2.nextName()
                        if (r2.peek() != JsonToken.BEGIN_OBJECT) { r2.skipValue(); continue }
                        val table = HashMap<String, IntArray>(128)
                        r2.beginObject()
                        while (r2.hasNext()) {
                            val trainNo = r2.nextName()
                            if (r2.peek() != JsonToken.BEGIN_ARRAY) { r2.skipValue(); continue }
                            r2.beginArray()
                            val list = ArrayList<Int>(32)
                            while (r2.hasNext()) {
                                when (r2.peek()) {
                                    JsonToken.NUMBER -> list.add(r2.nextInt())
                                    JsonToken.NULL -> { r2.nextNull(); list.add(RailDataRules.NONE) }
                                    JsonToken.STRING -> list.add(r2.nextString().toIntOrNull() ?: RailDataRules.NONE)
                                    else -> { r2.skipValue(); list.add(RailDataRules.NONE) }
                                }
                            }
                            r2.endArray()
                            table[trainNo] = list.toIntArray()
                        }
                        r2.endObject()
                        distances[lineName] = table
                    }
                    r2.endObject()
                } catch (_: Exception) {
                    // 里程表是增强字段：解析失败不影响站坐标预警。
                }
            }
            return RailGeoData(stations, distances, builtAt, fromCache, System.currentTimeMillis())
        }
    }

    private fun scanTo(input: InputStream, marker: ByteArray): Boolean {
        var matched = 0
        while (true) {
            val b = input.read()
            if (b < 0) return false
            val c = b.toByte()
            if (c == marker[matched]) {
                matched++
                if (matched == marker.size) return true
            } else {
                matched = if (c == marker[0]) 1 else 0
            }
        }
    }
}

// MARK: - 纯规则：距离 / 阈值 / 缺站坐标估算 / 在途插值 / 扫描

data class GeoEstimateStats(
    var stations: Int = 0,
    var known: Int = 0,
    var interpolate: Int = 0,
    var extrapolate: Int = 0,
    var anchor: Int = 0,
    var estimated: Int = 0,
    var missing: Int = 0
)

class GeoEntry(
    val name: String,
    val index: Int,
    val lat: Double,
    val lon: Double,
    val estimated: Boolean,
    val method: String
)

class AlertGeoEstimate(
    val entries: Array<GeoEntry?>,
    val points: List<GeoEntry>,
    val stats: GeoEstimateStats
)

class AlertStop(val si: Int, val arr: Double, val dep: Double)

class AlertTrain(
    val trainNo: String,
    val rawNo: String,
    val stops: List<AlertStop>,
    val first: Double,
    val last: Double,
    val originStation: String?,
    val destinationStation: String?
)

data class AlertEstimateDef(
    val lat1: Double, val lon1: Double, val lat2: Double, val lon2: Double
)

/// 估算出的在途 / 停站列车位置（全部为按北京时间对离线时刻的线性插值估算）。
class AlertPosition(
    val trainNo: String,
    val rawTrainNo: String,
    val lineName: String,
    val lineType: String,
    val phase: String,
    val stopIndex: Int,
    val stationName: String?,
    val fromName: String?,
    val toName: String?,
    val arr: Double,
    val dep: Double,
    val fromDep: Double,
    val toArr: Double,
    val progress: Double,
    val lat: Double,
    val lon: Double,
    val fromCoord: GeoCoord?,
    val toCoord: GeoCoord?,
    val coordEstimated: Boolean,
    val estimateMethod: String,
    val atMin: Double,
    val baseMin: Double,
    val originStation: String?,
    val destinationStation: String?,
    val distanceKm: Double
)

class AlertStats {
    var lines: Int = 0
    var trainRows: Int = 0
    var rawTrainRows: Int = 0
    var variantsMerged: Int = 0
    var inTransit: Int = 0
    var estimable: Int = 0
    var missingCoord: Int = 0
    var uniqueTrains: Int = 0
    var estimatedCoordRows: Int = 0
    var knownStations: Int = 0
    var estimatedStations: Int = 0
    var interpolateStations: Int = 0
    var extrapolateStations: Int = 0
    var anchorStations: Int = 0
    var missingStations: Int = 0
    var estimatedLines: Int = 0
    var missingLines: Int = 0
}

class AlertLineGroup(
    val lineName: String,
    val lineType: String,
    val positions: List<AlertPosition>,
    val minDistanceKm: Double,
    val nearest: AlertPosition,
    val rank: Int
)

class AlertFullScan(
    val nowMs: Long,
    val baseMin: Double,
    val stats: AlertStats,
    val positions: List<AlertPosition>,
    val dataLines: Int,
    val dataRows: Int,
    val dataRawRows: Int
)

class AlertScanResult(
    val nowMs: Long,
    val warnKm: Double,
    val stats: AlertStats,
    val positions: List<AlertPosition>,
    val hits: List<AlertPosition>,
    val nearest: AlertPosition?,
    val lineGroups: List<AlertLineGroup>,
    val dataLines: Int,
    val dataRows: Int,
    val dataRawRows: Int
)

class AlertSceneMarker(
    val trainNo: String,
    val lat: Double,
    val lon: Double,
    val lineName: String,
    val phase: String,
    val distanceKm: Double,
    val inThreshold: Boolean,
    val isNearest: Boolean,
    val rank: Int,
    val segFrom: GeoCoord?,
    val segTo: GeoCoord?
)

class AlertSatelliteScene(
    val origin: GeoCoord,
    val warnKm: Double,
    val markers: List<AlertSceneMarker>,
    val shownCount: Int,
    val totalHits: Int,
    val totalPositions: Int,
    val nearest: AlertPosition?,
    val outsideOnly: Boolean,
    val circle: List<GeoCoord>,
    val bounds: List<GeoCoord>
)

object AlertRules {

    const val EARTH_R = 6371.0088
    const val MAX_MARKERS = 80
    const val DEFAULT_WARN_KM = 5.0
    const val MIN_WARN_KM = 0.5
    const val MAX_WARN_KM = 100.0
    val TIME_OFFSETS = doubleArrayOf(-1440.0, 0.0, 1440.0, 2880.0)

    val PRESET_WARN_KM = listOf(1.0, 5.0, 10.0, 20.0)

    const val WARN_MSG_DEFAULT = "范围 0.5–100 km，步长 0.5；输入后按回车或移开焦点确认"

    fun finiteLatLon(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() && lat >= -90.0 && lat <= 90.0 && lon >= -180.0 && lon <= 180.0

    fun normalizeWarnKm(value: Double?): Double {
        if (value == null || !value.isFinite()) return DEFAULT_WARN_KM
        val clamped = value.coerceIn(MIN_WARN_KM, MAX_WARN_KM)
        return round(clamped * 2.0) / 2.0
    }

    fun alertWarnText(v: Double): String {
        if (!v.isFinite()) return "5"
        val r = round(v * 100.0) / 100.0
        return if (abs(r - floor(r)) < 1e-9) r.toInt().toString() else String.format(Locale.US, "%.1f", r)
    }

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val rad = Math.PI / 180.0
        val dLat = rad * (lat2 - lat1)
        val dLon = rad * (lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(rad * lat1) * cos(rad * lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2.0 * EARTH_R * asin(min(1.0, sqrt(a)))
    }

    /// 缺站坐标按线路站序估算（对齐 geoLineEstimatedCoords）。
    fun geoLineEstimatedCoords(line: RailLine, geo: Map<String, GeoCoord>): AlertGeoEstimate {
        val stations = line.stations
        val n = stations.size
        val entries = arrayOfNulls<GeoEntry>(n)
        val knownIdx = ArrayList<Int>()
        for (i in 0 until n) {
            val pair = geo[stations[i]]
            if (pair != null && finiteLatLon(pair.lat, pair.lon)) {
                entries[i] = GeoEntry(stations[i], i, pair.lat, pair.lon, false, "known")
                knownIdx.add(i)
            }
        }
        val stats = GeoEstimateStats()
        stats.stations = n
        stats.known = knownIdx.size

        fun markMissing(i: Int) {
            entries[i] = GeoEntry(stations[i], i, Double.NaN, Double.NaN, false, "missing")
            stats.missing += 1
        }

        fun fill(i: Int, lat: Double, lon: Double, method: String) {
            if (!finiteLatLon(lat, lon)) {
                markMissing(i)
                return
            }
            entries[i] = GeoEntry(stations[i], i, lat, lon, true, method)
            when (method) {
                "interpolate" -> stats.interpolate += 1
                "extrapolate" -> stats.extrapolate += 1
                "anchor" -> stats.anchor += 1
            }
        }

        if (knownIdx.isEmpty()) {
            for (i in 0 until n) markMissing(i)
        } else if (knownIdx.size == 1) {
            val a = entries[knownIdx[0]]!!
            for (i in 0 until n) {
                if (entries[i] == null) fill(i, a.lat, a.lon, "anchor")
            }
        } else {
            for (i in 0 until n) {
                if (entries[i] != null) continue
                var prev = -1
                var next = -1
                for (k in knownIdx) {
                    if (k < i) prev = k else if (k > i) { next = k; break }
                }
                if (prev >= 0 && next >= 0) {
                    val a = entries[prev]!!
                    val b = entries[next]!!
                    val t = (i - prev).toDouble() / (next - prev).toDouble()
                    fill(i, a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t, "interpolate")
                } else if (next >= 0) {
                    val k1 = next
                    val k2 = knownIdx[1]
                    val a = entries[k1]!!
                    val b = entries[k2]!!
                    val t = (k1 - i).toDouble() / (k2 - k1).toDouble()
                    fill(i, a.lat + (a.lat - b.lat) * t, a.lon + (a.lon - b.lon) * t, "extrapolate")
                } else {
                    val k2 = prev
                    val k1 = knownIdx[knownIdx.size - 2]
                    val a = entries[k2]!!
                    val b = entries[k1]!!
                    val t = (i - k2).toDouble() / (k2 - k1).toDouble()
                    fill(i, a.lat + (a.lat - b.lat) * t, a.lon + (a.lon - b.lon) * t, "extrapolate")
                }
            }
        }
        stats.estimated = stats.interpolate + stats.extrapolate + stats.anchor
        val points = ArrayList<GeoEntry>(n)
        for (e in entries) {
            if (e != null && e.method != "missing" && finiteLatLon(e.lat, e.lon)) points.add(e)
        }
        return AlertGeoEstimate(entries, points, stats)
    }

    fun estimateMethodLabel(method: String): String = when (method) {
        "known" -> "OSM 近似坐标"
        "interpolate" -> "站序线性插值"
        "extrapolate" -> "站序线性外推"
        "anchor" -> "贴靠唯一已知站"
        "missing" -> "无法估算"
        "mixed" -> "已知 + 站序估算补全"
        else -> "估算"
    }

    /// 把 line.displayTrains 的 flat 三元组解析成停站（对齐 geoParsedTrains / geoStopsFromFlat）。
    fun parseTrains(line: RailLine): List<AlertTrain> {
        val stations = line.stations
        val out = ArrayList<AlertTrain>(line.displayTrains.size)
        for (t in line.displayTrains) {
            val f = t.flat
            val stops = ArrayList<AlertStop>(f.size / 3)
            var k = 0
            while (k + 2 < f.size) {
                val si = f[k]
                val aRaw = f[k + 1]
                val dRaw = f[k + 2]
                val a = if (aRaw == RailDataRules.NONE) Double.NaN else aRaw.toDouble()
                val d = if (dRaw == RailDataRules.NONE) Double.NaN else dRaw.toDouble()
                if (a.isNaN() && d.isNaN()) { k += 3; continue }
                if (si < 0) { k += 3; continue }
                val arr = if (a.isNaN()) d else a
                val dep = if (d.isNaN()) a else d
                stops.add(AlertStop(si, arr, dep))
                k += 3
            }
            if (stops.isEmpty()) continue
            var lastDep = Double.NEGATIVE_INFINITY
            for (s in stops) if (s.dep > lastDep) lastDep = s.dep
            val firstSi = stops.first().si
            val lastSi = stops.last().si
            out.add(
                AlertTrain(
                    trainNo = t.code,
                    rawNo = t.rawNo,
                    stops = stops,
                    first = stops.first().arr,
                    last = lastDep,
                    originStation = stations.getOrNull(firstSi),
                    destinationStation = stations.getOrNull(lastSi)
                )
            )
        }
        return out
    }

    private class Located(
        val missing: Boolean,
        val phase: String,
        val stopIndex: Int,
        val stationName: String?,
        val fromName: String?,
        val toName: String?,
        val arr: Double,
        val dep: Double,
        val fromDep: Double,
        val toArr: Double,
        val progress: Double,
        val lat: Double,
        val lon: Double,
        val fromCoord: GeoCoord?,
        val toCoord: GeoCoord?,
        val coordEstimated: Boolean,
        val estimateMethod: String
    )

    private fun pointAt(estimate: AlertGeoEstimate, stations: Array<String>, index: Int): GeoEntry? {
        val e = estimate.entries.getOrNull(index) ?: return null
        if (e.method == "missing" || !finiteLatLon(e.lat, e.lon)) return null
        return e
    }

    /// 在途 / 停站定位（对齐 geoLocateTrainAt）。
    private fun locateTrain(
        stops: List<AlertStop>, nowMin: Double, stations: Array<String>, estimate: AlertGeoEstimate
    ): Located? {
        val first = stops.first()
        val last = stops.last()
        if (nowMin < first.arr || nowMin > last.dep) return null
        for (i in stops.indices) {
            val s = stops[i]
            if (nowMin >= s.arr && nowMin <= s.dep) {
                val name = stations.getOrNull(s.si)
                val pt = pointAt(estimate, stations, s.si)
                if (pt == null) {
                    return Located(
                        true, "dwell", i, name, null, null, s.arr, s.dep, 0.0, 0.0, 0.0,
                        Double.NaN, Double.NaN, null, null, false, "missing"
                    )
                }
                return Located(
                    false, "dwell", i, name, null, null, s.arr, s.dep, 0.0, 0.0, 0.0,
                    pt.lat, pt.lon, null, null, pt.estimated, pt.method
                )
            }
        }
        for (i in 0 until stops.size - 1) {
            val from = stops[i]
            val to = stops[i + 1]
            if (!(to.arr > from.dep) || !(nowMin > from.dep && nowMin < to.arr)) continue
            val fromName = stations.getOrNull(from.si)
            val toName = stations.getOrNull(to.si)
            val p1 = pointAt(estimate, stations, from.si)
            val p2 = pointAt(estimate, stations, to.si)
            val progress = (nowMin - from.dep) / (to.arr - from.dep)
            if (p1 == null || p2 == null) {
                return Located(
                    true, "running", i, null, fromName, toName, 0.0, 0.0, from.dep, to.arr, progress,
                    Double.NaN, Double.NaN, null, null, false, "missing"
                )
            }
            val c1 = GeoCoord(p1.lat, p1.lon)
            val c2 = GeoCoord(p2.lat, p2.lon)
            val method = if (p1.method == p2.method) p1.method
            else if (p1.estimated || p2.estimated) "mixed" else "known"
            val lat = c1.lat + (c2.lat - c1.lat) * progress
            val lon = c1.lon + (c2.lon - c1.lon) * progress
            return Located(
                false, "running", i, null, fromName, toName, 0.0, 0.0, from.dep, to.arr, progress,
                lat, lon, c1, c2, p1.estimated || p2.estimated, method
            )
        }
        return null
    }

    /// 全国扫描（对齐 geoScanAt，含估算统计与同车次去重）。
    fun scanAll(
        nowMs: Long, data: RailData, geo: RailGeoData, origin: GeoCoord
    ): AlertFullScan {
        val baseMin = BoardRules.bjMinuteOfDay(nowMs)
        val stats = AlertStats()
        stats.lines = data.lines.size
        val positions = ArrayList<AlertPosition>(2048)
        var dataRows = 0
        var dataRawRows = 0
        for (line in data.lines) {
            val estimate = AlertEngine.estimateFor(line, geo)
            val es = estimate.stats
            stats.knownStations += es.known
            stats.estimatedStations += es.estimated
            stats.interpolateStations += es.interpolate
            stats.extrapolateStations += es.extrapolate
            stats.anchorStations += es.anchor
            stats.missingStations += es.missing
            if (es.estimated > 0) stats.estimatedLines += 1
            if (es.missing > 0) stats.missingLines += 1
            val trains = AlertEngine.trainsFor(line)
            stats.trainRows += trains.size
            stats.rawTrainRows += line.rawTrains.size
            dataRows += trains.size
            dataRawRows += line.rawTrains.size
            val stations = line.stations
            for (t in trains) {
                var hit: Located? = null
                var hitMin = 0.0
                for (off in TIME_OFFSETS) {
                    val cand = baseMin + off
                    if (cand < t.first || cand > t.last) continue
                    val found = locateTrain(t.stops, cand, stations, estimate)
                    if (found != null) {
                        hit = found
                        hitMin = cand
                        break
                    }
                }
                if (hit == null) continue
                stats.inTransit += 1
                if (hit.missing) {
                    stats.missingCoord += 1
                    continue
                }
                stats.estimable += 1
                if (hit.coordEstimated) stats.estimatedCoordRows += 1
                val dist = haversineKm(origin.lat, origin.lon, hit.lat, hit.lon)
                positions.add(
                    AlertPosition(
                        trainNo = t.trainNo, rawTrainNo = t.rawNo, lineName = line.name, lineType = line.type,
                        phase = hit.phase, stopIndex = hit.stopIndex, stationName = hit.stationName,
                        fromName = hit.fromName, toName = hit.toName,
                        arr = hit.arr, dep = hit.dep, fromDep = hit.fromDep, toArr = hit.toArr,
                        progress = hit.progress, lat = hit.lat, lon = hit.lon,
                        fromCoord = hit.fromCoord, toCoord = hit.toCoord,
                        coordEstimated = hit.coordEstimated, estimateMethod = hit.estimateMethod,
                        atMin = hitMin, baseMin = baseMin,
                        originStation = t.originStation, destinationStation = t.destinationStation,
                        distanceKm = dist
                    )
                )
            }
        }
        stats.variantsMerged = max(0, stats.rawTrainRows - stats.trainRows)
        positions.sortBy { it.distanceKm }
        val seen = HashSet<String>()
        val deduped = ArrayList<AlertPosition>(positions.size)
        for (p in positions) {
            if (seen.add(p.trainNo)) deduped.add(p)
        }
        stats.uniqueTrains = seen.size
        return AlertFullScan(nowMs, baseMin, stats, deduped, data.lines.size, dataRows, dataRawRows)
    }

    fun groupHits(hits: List<AlertPosition>): List<AlertLineGroup> {
        val byLine = LinkedHashMap<String, MutableList<AlertPosition>>()
        for (p in hits) {
            if (!p.distanceKm.isFinite()) continue
            val name = p.lineName.ifEmpty { "未标注线路" }
            byLine.getOrPut(name) { ArrayList() }.add(p)
        }
        val groups = ArrayList<AlertLineGroup>(byLine.size)
        for ((name, list) in byLine) {
            list.sortWith(compareBy<AlertPosition> { it.distanceKm }.thenBy { it.trainNo })
            val nearest = list.first()
            groups.add(AlertLineGroup(name, nearest.lineType, list, nearest.distanceKm, nearest, 0))
        }
        groups.sortWith(compareBy<AlertLineGroup> { it.minDistanceKm }.thenBy { it.lineName })
        return groups.mapIndexed { idx, g ->
            AlertLineGroup(g.lineName, g.lineType, g.positions, g.minDistanceKm, g.nearest, idx + 1)
        }
    }

    /// 球面圆采样（对齐 geoCirclePoints，仅用于绘制阈值圆范围，不参与距离判定）。
    fun geoCirclePoints(lat: Double, lon: Double, radiusKm: Double, steps: Int = 64): List<GeoCoord> {
        if (!finiteLatLon(lat, lon) || !(radiusKm > 0)) return emptyList()
        val n = max(8, min(256, if (steps > 0) steps else 64))
        val rad = Math.PI / 180.0
        val phi1 = lat * rad
        val lambda1 = lon * rad
        val delta = radiusKm / EARTH_R
        val out = ArrayList<GeoCoord>(n)
        for (i in 0 until n) {
            val theta = i.toDouble() / n * Math.PI * 2.0
            val phi2 = asin(sin(phi1) * cos(delta) + cos(phi1) * sin(delta) * cos(theta))
            val lambda2 = lambda1 + atan2(
                sin(theta) * sin(delta) * cos(phi1),
                cos(delta) - sin(phi1) * sin(phi2)
            )
            var lon2 = lambda2 / rad
            lon2 = ((lon2 + 540.0) % 360.0 + 360.0) % 360.0 - 180.0
            out.add(GeoCoord(phi2 / rad, lon2))
        }
        return out
    }

    /// 05 预警卫星图场景（对齐 alertSatelliteScene）。
    fun alertSatelliteScene(
        positions: List<AlertPosition>, origin: GeoCoord?, warnKm: Double, focusTrainNo: String = "", maxMarkers: Int = MAX_MARKERS
    ): AlertSatelliteScene? {
        val o = origin?.takeIf { finiteLatLon(it.lat, it.lon) } ?: return null
        if (!(warnKm > 0)) return null
        val valid = positions.filter { finiteLatLon(it.lat, it.lon) && it.distanceKm.isFinite() }
        val hits = valid.filter { it.distanceKm <= warnKm + 1e-9 }.sortedBy { it.distanceKm }
        val nearest = valid.minByOrNull { it.distanceKm }
        val picked = (if (hits.isNotEmpty()) hits.toMutableList() else mutableListOf<AlertPosition>()).apply {
            if (hits.isEmpty() && nearest != null) add(nearest)
        }
        if (focusTrainNo.isNotEmpty()) {
            val i = picked.indexOfFirst { it.trainNo == focusTrainNo }
            if (i > 0) {
                val item = picked.removeAt(i)
                picked.add(0, item)
            }
        }
        val cap = max(1, min(200, if (maxMarkers > 0) maxMarkers else MAX_MARKERS))
        val shown = picked.take(cap)
        val markers = shown.mapIndexed { rank, p ->
            val seg = if (p.phase == "running" && p.fromCoord != null && p.toCoord != null &&
                finiteLatLon(p.fromCoord.lat, p.fromCoord.lon) && finiteLatLon(p.toCoord.lat, p.toCoord.lon)
            ) p.fromCoord to p.toCoord else null
            AlertSceneMarker(
                trainNo = p.trainNo, lat = p.lat, lon = p.lon, lineName = p.lineName, phase = p.phase,
                distanceKm = p.distanceKm, inThreshold = hits.any { it === p },
                isNearest = nearest != null && nearest === p, rank = rank,
                segFrom = seg?.first, segTo = seg?.second
            )
        }
        val circle = geoCirclePoints(o.lat, o.lon, warnKm, 72)
        val bounds = ArrayList<GeoCoord>(markers.size * 3 + circle.size / 6 + 2)
        bounds.add(o)
        for (m in markers) {
            bounds.add(GeoCoord(m.lat, m.lon))
            if (m.segFrom != null && m.segTo != null) {
                bounds.add(m.segFrom)
                bounds.add(m.segTo)
            }
        }
        var i = 0
        while (i < circle.size) {
            bounds.add(circle[i])
            i += 6
        }
        return AlertSatelliteScene(
            origin = o, warnKm = warnKm, markers = markers, shownCount = shown.size,
            totalHits = hits.size, totalPositions = valid.size, nearest = nearest,
            outsideOnly = hits.isEmpty(), circle = circle, bounds = bounds
        )
    }

    /// 估算速度（km/h）：两站直线位移 / 计划运行时分（仅量级估算，不是实际速度）。
    fun speedKmh(p: AlertPosition): Double? {
        if (p.phase != "running") return 0.0
        val mins = p.toArr - p.fromDep
        if (!(mins > 0) || p.fromCoord == null || p.toCoord == null) return null
        return haversineKm(p.fromCoord.lat, p.fromCoord.lon, p.toCoord.lat, p.toCoord.lon) / mins * 60.0
    }

    /// 估算里程（km）：按路路通离线停站累计 distanceKm 在区间内线性插值。
    fun estimatedKm(p: AlertPosition, geo: RailGeoData?): Double? {
        val table = geo?.lineDistances?.get(p.lineName) ?: return null
        val arr = table[p.rawTrainNo] ?: table[p.trainNo] ?: return null
        fun v(idx: Int): Double? {
            if (idx < 0 || idx >= arr.size) return null
            val x = arr[idx]
            if (x == RailDataRules.NONE) return null
            return x.toDouble()
        }
        val a = v(p.stopIndex) ?: return null
        if (p.phase == "dwell") return a
        val b = v(p.stopIndex + 1) ?: return null
        return a + (b - a) * p.progress
    }

    fun dmsPart(v: Double, pos: String, neg: String): String {
        val a = abs(v)
        var deg = floor(a).toInt()
        var min = (a - deg) * 60.0
        if (min >= 59.9995) {
            min = 0.0
            deg += 1
        }
        return "${deg}°${String.format(Locale.US, "%.3f", min)}′${if (v < 0) neg else pos}"
    }

    fun dmsText(lat: Double, lon: Double): String =
        "${dmsPart(lat, "N", "S")} ${dmsPart(lon, "E", "W")}"

    fun clockLabel(m: Double): String {
        if (!m.isFinite()) return "—"
        val n = m.toInt()
        val day = Math.floorDiv(n, 1440)
        val wrapped = ((n % 1440) + 1440) % 1440
        val label = String.format(Locale.US, "%02d:%02d", wrapped / 60, wrapped % 60)
        if (day <= 0) return label
        return "$label${if (day == 1) "（次日）" else "（+$day 日）"}"
    }

    /// 方向：接口无方向字段，按车次号末位奇偶推断（偶上行 / 奇下行）。
    fun directionLabel(trainNo: String): String {
        val lastDigit = trainNo.trim().lastOrNull { it.isDigit() }?.digitToIntOrNull() ?: return "—"
        return if (lastDigit % 2 == 0) "上行" else "下行"
    }

    fun directionArrow(label: String): String = when (label) {
        "上行" -> "↑"
        "下行" -> "↓"
        else -> "—"
    }

    fun dataCounts(data: RailData?): Pair<Int, Int> {
        if (data == null) return 0 to 0
        var rows = 0
        var raw = 0
        for (line in data.lines) {
            rows += line.displayTrains.size
            raw += line.rawTrains.size
        }
        return rows to raw
    }
}

/// 扫描缓存：按 RailLine 缓存解析后的停站与缺站估算；按 秒|lat|lon|atMs 缓存全量扫描。
object AlertEngine {
    private val trainCache = WeakHashMap<RailLine, List<AlertTrain>>()
    private val estimateCache = WeakHashMap<RailLine, Pair<RailGeoData, AlertGeoEstimate>>()
    private var fullKey = ""
    private var fullCache: AlertFullScan? = null

    @Synchronized
    fun trainsFor(line: RailLine): List<AlertTrain> {
        trainCache[line]?.let { return it }
        val parsed = AlertRules.parseTrains(line)
        trainCache[line] = parsed
        return parsed
    }

    @Synchronized
    fun estimateFor(line: RailLine, geo: RailGeoData): AlertGeoEstimate {
        val hit = estimateCache[line]
        if (hit != null && hit.first === geo) return hit.second
        val model = AlertRules.geoLineEstimatedCoords(line, geo.stations)
        estimateCache[line] = Pair(geo, model)
        return model
    }

    @Synchronized
    fun scan(nowMs: Long, data: RailData, geo: RailGeoData, origin: GeoCoord, warnKm: Double): AlertScanResult {
        val key = "${nowMs / 1000}|${origin.lat}|${origin.lon}"
        var full = fullCache
        if (full == null || fullKey != key) {
            full = AlertRules.scanAll(nowMs, data, geo, origin)
            fullKey = key
            fullCache = full
        }
        val hits = full.positions.filter { it.distanceKm <= warnKm + 1e-9 }
        return AlertScanResult(
            nowMs = nowMs, warnKm = warnKm, stats = full.stats, positions = full.positions,
            hits = hits, nearest = full.positions.firstOrNull(),
            lineGroups = AlertRules.groupHits(hits),
            dataLines = full.dataLines, dataRows = full.dataRows, dataRawRows = full.dataRawRows
        )
    }

    @Synchronized
    fun invalidate() {
        fullKey = ""
        fullCache = null
    }
}
