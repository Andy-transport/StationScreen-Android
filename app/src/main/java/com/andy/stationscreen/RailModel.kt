package com.andy.stationscreen

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// MARK: - 全国铁路运行图数据模型（对齐网站 site/rail_data.js 的 station-screen.rail-data.v1）

class RailMeta(
    val builtAt: String,
    val dataVersion: String,
    val source: String,
    val note: String,
    val defaultLine: String,
    val lines: Int,
    val high: Int,
    val normal: Int,
    val mixed: Int,
    val drawableLines: Int,
    val noStopLines: Int,
    val trains: Int,
    val typeLabels: Map<String, String>
)

/// 原始车次行：车次号可能带末尾变体字母（如 G1001B / Z126/Z127B）。
class RailRawTrain(val rawNo: String, val flat: IntArray)

/// 显示车次（已按 displayTrainNo 合并时刻变体）：code 为对外车次号，rawNo 为原表车次名。
class RailDisplayTrain(val code: String, val flat: IntArray, val rawNo: String)

@Immutable
class RailTimeDomain(val min: Int, val max: Int, val start: Int, val end: Int, val span: Int)

@Stable
class RailLine(
    val name: String,
    val type: String,
    val km: Int,
    val stationCount: Int,
    val allStationCount: Int,
    val trainCount: Int,
    val refCount: Int,
    val stations: Array<String>,
    val rawTrains: List<RailRawTrain>
) {
    /** 合并时刻变体后的显示车次（同一显示车次优先保留原表无后缀那行，否则取首次出现的行）。 */
    val displayTrains: List<RailDisplayTrain> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val picked = LinkedHashMap<String, RailDisplayTrain>()
        for (t in rawTrains) {
            val code = RailDataRules.displayTrainNo(t.rawNo)
            if (code.isEmpty()) continue
            val prev = picked[code]
            if (prev == null || (t.rawNo == code && prev.rawNo != code)) {
                picked[code] = RailDisplayTrain(code, t.flat, t.rawNo)
            }
        }
        picked.values.toList()
    }

    /** 时间域：取全表所有车次（含变体）flat 中下标 1 起全部时间值（与网页 railTimeDomain 完全一致）。 */
    val timeDomain: RailTimeDomain by lazy(LazyThreadSafetyMode.PUBLICATION) {
        var mn = Int.MAX_VALUE
        var mx = Int.MIN_VALUE
        for (t in rawTrains) {
            val f = t.flat
            var i = 1
            while (i < f.size) {
                val v = f[i]
                if (v != RailDataRules.NONE) {
                    if (v < mn) mn = v
                    if (v > mx) mx = v
                }
                i += 1
            }
        }
        if (mn == Int.MAX_VALUE || mx == Int.MIN_VALUE) { mn = 0; mx = 1440 }
        val start = max(0, floor((mn - 20) / 60.0).toInt() * 60)
        val end = max(start + 180, ceil((mx + 20) / 60.0).toInt() * 60)
        RailTimeDomain(mn, mx, start, end, end - start)
    }

    val drawable: Boolean get() = trainCount > 0 && stations.size >= 2
}

class RailData(
    val meta: RailMeta,
    val lines: List<RailLine>,
    val index: Map<String, Int>,
    val fromCache: Boolean,
    val loadedAtMs: Long
)

object RailDataFormat {
    /** "2026-12-27T17:46:12+08:00" → "2026-12-27 17:46" */
    fun builtAtText(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return "—"
        val t = s.replace('T', ' ')
        return if (t.length >= 16) t.substring(0, 16) else t
    }

    fun sizeText(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.2f MB", bytes / 1048576.0)
        bytes >= 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

// MARK: - 纯规则（显示车次 / 时间标签 / 状态 / 几何 / 命中）

object RailDataRules {
    /** 缺失时刻的哨兵值（原表个别行可能缺到达或发车）。 */
    const val NONE = Int.MIN_VALUE

    private val VARIANT_SUFFIX = Regex("(\\d)[A-Z]$")

    /** 去掉路路通车次末尾的单个大写变体字母（如 G1001B→G1001、Z126/Z127B→Z126/Z127）。 */
    fun displayTrainNo(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return s
        return VARIANT_SUFFIX.replace(s, "$1")
    }

    fun typeLabel(type: String, labels: Map<String, String>? = null): String {
        labels?.get(type)?.let { if (it.isNotEmpty()) return it }
        return when (type) {
            "high" -> "高速"
            "normal" -> "普速"
            "mixed" -> "普高共线"
            else -> "线路"
        }
    }

    fun pad2(n: Int): String = if (n in 0..9) "0$n" else "$n"

    /** 时刻标签：≥24:00 显示「次日 HH:mm」。 */
    fun clockLabel(m: Int): String {
        val total = m
        val day = Math.floorDiv(total, 1440)
        val v = ((total % 1440) + 1440) % 1440
        val hm = "${pad2(v / 60)}:${pad2(v % 60)}"
        return if (day > 0) "次日 $hm" else hm
    }

    /** 纵轴时刻标签：连续小时（24:00、25:00…32:00 表示跨零点次日）。 */
    fun axisClock(m: Int): String = "${pad2(m / 60)}:${pad2(((m % 60) + 60) % 60)}"

    fun stopCount(flat: IntArray): Int = flat.size / 3

    fun stopIdx(flat: IntArray, k: Int): Int = flat[k * 3]

    fun stopArr(flat: IntArray, k: Int): Int = flat[k * 3 + 1]

    fun stopDep(flat: IntArray, k: Int): Int = flat[k * 3 + 2]

    fun firstTime(flat: IntArray, delay: Int): Int {
        val a = stopArr(flat, 0)
        val d = stopDep(flat, 0)
        val t = if (d != NONE) d else a
        return if (t == NONE) 0 else t + delay
    }

    fun lastTime(flat: IntArray, delay: Int): Int {
        val n = stopCount(flat)
        if (n <= 0) return 0
        val a = stopArr(flat, n - 1)
        val d = stopDep(flat, n - 1)
        val t = if (a != NONE) a else d
        return if (t == NONE) 0 else t + delay
    }

    /** 方向：末站索引 ≥ 首站索引为下行，否则上行（对齐网页）。 */
    fun direction(flat: IntArray): String {
        val n = stopCount(flat)
        if (n < 2) return "—"
        return if (stopIdx(flat, n - 1) >= stopIdx(flat, 0)) "下行" else "上行"
    }

    data class State(val key: String, val label: String, val colorKey: String)

    fun trainState(flat: IntArray, nowMin: Double, delay: Int): State {
        val firstT = firstTime(flat, delay).toDouble()
        val lastT = lastTime(flat, delay).toDouble()
        if (nowMin < firstT - 30) return State("waiting", "待发", "blue")
        if (nowMin < firstT) return State("waiting", "候车", "blue")
        if (nowMin >= lastT) return State("arrived", "已到达", "gray")
        val n = stopCount(flat)
        for (k in 0 until n) {
            val a = stopArr(flat, k)
            val d = stopDep(flat, k)
            if (a == NONE) continue
            val start = a + delay
            val end = (if (d != NONE) d else a) + delay
            if (nowMin >= start && nowMin < end) return State("stopped", "停站中", "cyan")
        }
        return State("running", "在途", "green")
    }

    /**
     * 在途位置插值：站序（可为小数）。nowMin 不在首末时间点之间返回 null。
     * scratch: siScratch/tScratch 至少能容纳 2*stopCount 个点。
     */
    fun stationAtNow(flat: IntArray, nowMin: Double, delay: Int, siScratch: FloatArray, tScratch: DoubleArray): Double? {
        var count = 0
        var i = 0
        while (i + 2 < flat.size) {
            val si = flat[i]
            val a = flat[i + 1]
            val d = flat[i + 2]
            if (a != NONE) {
                if (count < siScratch.size) { siScratch[count] = si.toFloat(); tScratch[count] = (a + delay).toDouble(); count++ }
            }
            if (d != NONE && d != a) {
                if (count < siScratch.size) { siScratch[count] = si.toFloat(); tScratch[count] = (d + delay).toDouble(); count++ }
            }
            i += 3
        }
        if (count < 2) return null
        if (nowMin < tScratch[0] || nowMin > tScratch[count - 1]) return null
        for (k in 0 until count - 1) {
            val p = tScratch[k]
            val q = tScratch[k + 1]
            if (nowMin < p || nowMin > q) continue
            if (q == p) return siScratch[k].toDouble()
            val f = (nowMin - p) / (q - p)
            return siScratch[k] + (siScratch[k + 1] - siScratch[k]) * f
        }
        return siScratch[count - 1].toDouble()
    }

    /** 站序抽稀步长（对齐网页 labelEvery）。 */
    fun labelEvery(sx0: Float, sx1: Float, plotW: Float, narrow: Boolean): Int {
        val perLabel = max(5, floor(plotW / (if (narrow) 44f else 58f)).toInt())
        return max(1, ceil((sx1 - sx0 + 1f) / perLabel).toInt())
    }

    /** 时间刻度步长（对齐网页 stepChoices）。 */
    fun timeTickStep(spanT: Float, narrow: Boolean): Int {
        val rawStep = spanT / (if (narrow) 7f else 9f)
        val choices = intArrayOf(10, 15, 20, 30, 60, 120, 180, 240, 360, 480, 720)
        for (c in choices) if (c >= rawStep) return c
        return 720
    }
}

// MARK: - 视图几何（对齐网页 railGeometry）

data class RailGeometry(
    val W: Float,
    val H: Float,
    val narrow: Boolean,
    val padL: Float,
    val padR: Float,
    val padT: Float,
    val padB: Float,
    val plotW: Float,
    val plotH: Float,
    val plotBottom: Float,
    val zoom: Float,
    val n: Int,
    val cx: Float,
    val cy: Double,
    val sx0: Float,
    val sx1: Float,
    val t0: Double,
    val t1: Double,
    val domStart: Int,
    val domEnd: Int,
    val spanFull: Int
) {
    fun xAt(si: Float): Float = padL + (si - sx0) / (sx1 - sx0) * plotW
    fun yAt(m: Double): Float = (padT + (m - t0) / (t1 - t0) * plotH).toFloat()
}

@Stable
class RailViewState(zoom: Float = 1f, follow: Boolean = true) {
    var zoom by androidx.compose.runtime.mutableStateOf(zoom.coerceIn(1f, 12f))
    var follow by androidx.compose.runtime.mutableStateOf(follow)
    var cx by androidx.compose.runtime.mutableStateOf<Float?>(null)
    var cy by androidx.compose.runtime.mutableStateOf<Double?>(null)

    fun resetForLine(zoom: Float, follow: Boolean) {
        this.zoom = zoom.coerceIn(1f, 12f)
        this.follow = follow
        cx = null
        cy = null
    }
}

object RailGeometryRules {
    fun compute(
        line: RailLine,
        zoomIn: Float,
        follow: Boolean,
        cxIn: Float?,
        cyIn: Double?,
        nowMin: Double,
        narrow: Boolean
    ): RailGeometry {
        val dom = line.timeDomain
        val n = line.stations.size
        val W = if (narrow) 430f else 1120f
        val H = if (narrow) 620f else 566f
        val padL = if (narrow) 10f else 26f
        val padR = if (narrow) 48f else 64f
        val padT = 20f
        val padB = if (narrow) 52f else 46f
        val plotW = W - padL - padR
        val plotH = H - padT - padB
        val plotBottom = padT + plotH
        val zoom = zoomIn.coerceIn(1f, 12f)
        val spanS = (n - 1) / zoom
        val spanT = dom.span / zoom
        var cx = cxIn ?: (n - 1) / 2f
        var cy = cyIn ?: (dom.start + dom.end) / 2.0
        if (zoom <= 1.0001f) {
            cx = (n - 1) / 2f
            cy = (dom.start + dom.end) / 2.0
        } else {
            if (follow) cy = nowMin
            cx = cx.coerceIn(spanS / 2f, n - 1 - spanS / 2f)
            cy = cy.coerceIn(dom.start + spanT / 2.0, dom.end - spanT / 2.0)
        }
        val sx0 = cx - spanS / 2f
        val sx1 = cx + spanS / 2f
        val t0 = cy - spanT / 2.0
        val t1 = cy + spanT / 2.0
        return RailGeometry(
            W = W, H = H, narrow = narrow, padL = padL, padR = padR, padT = padT, padB = padB,
            plotW = plotW, plotH = plotH, plotBottom = plotBottom,
            zoom = zoom, n = n, cx = cx, cy = cy, sx0 = sx0, sx1 = sx1, t0 = t0, t1 = t1,
            domStart = dom.start, domEnd = dom.end, spanFull = dom.span
        )
    }
}

// MARK: - 仓库（下载 / 缓存 / 流式解析）

class RailDataRepository(context: Context) {

    companion object {
        const val RAIL_DATA_URL = ApiClient.BASE_URL + "/site/rail_data.js"
        private const val CACHE_NAME = "rail_data.js"
        private const val MIN_VALID_BYTES = 200_000L
        private val MARK_META = "export const RAIL_META = ".toByteArray(Charsets.UTF_8)
        private val MARK_LINES = "export const RAIL_LINES = ".toByteArray(Charsets.UTF_8)
    }

    private val cacheFile = File(context.applicationContext.filesDir, CACHE_NAME)
    private val tmpFile = File(context.applicationContext.filesDir, "$CACHE_NAME.tmp")

    fun hasCache(): Boolean = cacheFile.exists() && cacheFile.length() > MIN_VALID_BYTES

    fun cacheSizeBytes(): Long = if (cacheFile.exists()) cacheFile.length() else 0L

    suspend fun loadCache(): RailData? = withContext(Dispatchers.IO) {
        if (!hasCache()) return@withContext null
        try {
            parseFile(cacheFile, fromCache = true)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 下载最新 rail_data.js 到临时文件 → 解析校验 → 原子替换缓存。
     * @param onProgress 每 ~150ms 在主线程回调（已下载字节，总字节，总长未知时为 -1）
     */
    suspend fun refresh(onProgress: (downloaded: Long, total: Long) -> Unit): RailData = withContext(Dispatchers.IO) {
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
        val connection: HttpURLConnection
        try {
            connection = URL(RAIL_DATA_URL).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw ApiException("运行图数据地址无效")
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

            if (code !in 200..299) {
                val err = try {
                    connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }?.take(120) ?: ""
                } catch (_: Exception) { "" }
                throw ApiException(if (err.isEmpty()) "运行图数据返回 HTTP $code" else "$err（HTTP $code）")
            }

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
            if (read < MIN_VALID_BYTES) throw ApiException("运行图数据不完整（仅 $read 字节）")
        } finally {
            connection.disconnect()
        }
    }

    // MARK: 流式解析

    private fun parseFile(file: File, fromCache: Boolean): RailData {
        FileInputStream(file).use { fis ->
            val input = BufferedInputStream(fis, 64 * 1024)
            if (!scanTo(input, MARK_META)) throw ApiException("运行图数据格式异常：缺少 RAIL_META")
            val metaBuf = ByteArrayOutputStream()
            var prev = -1
            while (true) {
                val b = input.read()
                if (b < 0) break
                metaBuf.write(b)
                if (prev == '}'.code && b == ';'.code) break
                prev = b
            }
            val metaText = metaBuf.toString("UTF-8").trim().trimEnd(';')
            val meta = parseMeta(JSONObject(metaText))

            if (!scanTo(input, MARK_LINES)) throw ApiException("运行图数据格式异常：缺少 RAIL_LINES")
            val reader = JsonReader(InputStreamReader(input, Charsets.UTF_8))
            val pool = HashMap<String, String>(8192)
            val lines = ArrayList<RailLine>(700)
            try {
                reader.beginArray()
                while (reader.hasNext()) {
                    lines.add(readLine(reader, pool))
                }
                reader.endArray()
            } catch (e: Exception) {
                throw ApiException("运行图数据解析失败：${e.message ?: "格式错误"}")
            }
            if (lines.isEmpty()) throw ApiException("运行图数据为空")
            val index = HashMap<String, Int>(lines.size * 2)
            lines.forEachIndexed { i, l -> index[l.name] = i }
            return RailData(meta, lines, index, fromCache, System.currentTimeMillis())
        }
    }

    private fun parseMeta(o: JSONObject): RailMeta {
        val counts = o.optJSONObject("counts") ?: JSONObject()
        val labelsObj = o.optJSONObject("typeLabels") ?: JSONObject()
        val labels = HashMap<String, String>()
        for (k in labelsObj.keys()) {
            val v = labelsObj.optString(k, "")
            if (v.isNotEmpty()) labels[k] = v
        }
        if (!labels.containsKey("high")) labels["high"] = "高速"
        if (!labels.containsKey("normal")) labels["normal"] = "普速"
        if (!labels.containsKey("mixed")) labels["mixed"] = "普高共线"
        return RailMeta(
            builtAt = o.optString("builtAt", ""),
            dataVersion = o.optString("dataVersion", ""),
            source = o.optString("source", ""),
            note = o.optString("note", ""),
            defaultLine = o.optString("defaultLine", "京沪高速线"),
            lines = counts.optInt("lines", 0),
            high = counts.optInt("high", 0),
            normal = counts.optInt("normal", 0),
            mixed = counts.optInt("mixed", 0),
            drawableLines = counts.optInt("drawableLines", 0),
            noStopLines = counts.optInt("noStopLines", 0),
            trains = counts.optInt("trains", 0),
            typeLabels = labels
        )
    }

    private fun readLine(reader: JsonReader, pool: HashMap<String, String>): RailLine {
        var name = ""
        var type = "normal"
        var km = 0
        var stationCount = 0
        var allStationCount = 0
        var trainCount = 0
        var refCount = 0
        var stations: Array<String> = emptyArray()
        var trains: List<RailRawTrain> = emptyList()
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "name" -> name = intern(pool, reader.nextString())
                "type" -> type = reader.nextString()
                "km" -> km = readInt(reader)
                "stationCount" -> stationCount = readInt(reader)
                "allStationCount" -> allStationCount = readInt(reader)
                "trainCount" -> trainCount = readInt(reader)
                "refCount" -> refCount = readInt(reader)
                "stations" -> {
                    val list = ArrayList<String>(64)
                    reader.beginArray()
                    while (reader.hasNext()) {
                        if (reader.peek() == JsonToken.NULL) { reader.nextNull(); list.add("") }
                        else list.add(intern(pool, reader.nextString()))
                    }
                    reader.endArray()
                    stations = list.toTypedArray()
                }
                "trains" -> trains = readTrains(reader, pool)
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return RailLine(
            name = name.ifEmpty { "未命名线路" },
            type = type,
            km = km,
            stationCount = stationCount,
            allStationCount = allStationCount,
            trainCount = trainCount,
            refCount = refCount,
            stations = stations,
            rawTrains = trains
        )
    }

    private fun readTrains(reader: JsonReader, pool: HashMap<String, String>): List<RailRawTrain> {
        val out = ArrayList<RailRawTrain>(64)
        reader.beginArray()
        while (reader.hasNext()) {
            var rawNo = ""
            var flat: IntArray = IntArray(0)
            reader.beginArray()
            var field = 0
            while (reader.hasNext()) {
                if (field == 0) {
                    rawNo = when (reader.peek()) {
                        JsonToken.STRING -> intern(pool, reader.nextString())
                        JsonToken.NULL -> { reader.nextNull(); "" }
                        JsonToken.NUMBER -> reader.nextString()
                        else -> { reader.skipValue(); "" }
                    }
                } else if (field == 1) {
                    flat = readIntArray(reader)
                } else {
                    reader.skipValue()
                }
                field++
            }
            reader.endArray()
            if (rawNo.isNotEmpty() && flat.isNotEmpty()) out.add(RailRawTrain(rawNo, flat))
        }
        reader.endArray()
        return out
    }

    private fun readIntArray(reader: JsonReader): IntArray {
        val list = ArrayList<Int>(24)
        reader.beginArray()
        while (reader.hasNext()) {
            when (reader.peek()) {
                JsonToken.NUMBER -> list.add(reader.nextInt())
                JsonToken.NULL -> { reader.nextNull(); list.add(RailDataRules.NONE) }
                JsonToken.STRING -> list.add(reader.nextString().toIntOrNull() ?: RailDataRules.NONE)
                else -> { reader.skipValue(); list.add(RailDataRules.NONE) }
            }
        }
        reader.endArray()
        return list.toIntArray()
    }

    private fun readInt(reader: JsonReader): Int = when (reader.peek()) {
        JsonToken.NUMBER -> reader.nextInt()
        JsonToken.STRING -> reader.nextString().toIntOrNull() ?: 0
        JsonToken.NULL -> { reader.nextNull(); 0 }
        else -> { reader.skipValue(); 0 }
    }

    private fun intern(pool: HashMap<String, String>, s: String): String {
        val existing = pool[s]
        if (existing != null) return existing
        pool[s] = s
        return s
    }

    /** 逐字节读取直到遇到 marker（无回退；marker 首字节不在内部重复出现，用于 ASCII 标记安全）。 */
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
