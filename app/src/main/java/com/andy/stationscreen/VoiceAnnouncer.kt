package com.andy.stationscreen

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/// 试听弹窗的快照：打开时按当时的 payload / 北京时间算出 4 个场景的推算事件。
data class VoiceDialogState(
    val train: Train,
    val events: List<VoiceEvent>
)

/// 车站语音播报：本地按计划时刻推算 + 云端 /api/announcements/synthesize 合成 WAV + 原生 MediaPlayer 播放。
/// 状态与网页端 voiceRuntime / setVoiceEnabled / screenVoiceTick 对齐；不内置本地音频包。
class VoiceAnnouncer(context: Context, private val scope: CoroutineScope) {

    companion object {
        private const val PREFS = "stationscreen"
        private const val KEY_ENABLED = "stationscreen.voice.enabled"
        private const val MAX_AUDIO_BYTES = 16 * 1024 * 1024
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val cacheDir = appContext.cacheDir

    // MARK: - 可观察状态

    var enabled by mutableStateOf(prefs.getBoolean(KEY_ENABLED, false))
        private set
    var loading by mutableStateOf(false)
        private set
    var playing by mutableStateOf(false)
        private set
    var error by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
        private set
    var trainNo by mutableStateOf("")
        private set
    var previewLabel by mutableStateOf("")
        private set
    var armedAt by mutableLongStateOf(System.currentTimeMillis())
        private set
    var dialog by mutableStateOf<VoiceDialogState?>(null)
        private set

    val busy: Boolean get() = loading || playing

    // MARK: - 内部状态

    private var announced = HashSet<String>()
    private var requestSeq = 0
    @Volatile
    private var volatileSeq = 0
    private var player: MediaPlayer? = null
    private var tempFile: File? = null
    private var job: Job? = null
    private var activeConnection: HttpURLConnection? = null

    // MARK: - 文案（对照 voiceStatusText / voiceNextText）

    fun statusText(payload: TrainsResponse?): String {
        if (loading) return message.ifEmpty { "正在合成播报…" }
        if (playing) return "正在播报：$previewLabel · ${trainNo}次"
        if (error || message.isNotEmpty()) return message
        if (payload == null) return "等待车次数据加载…"
        if (!enabled) return "自动播报已关闭；可点车次试听。"
        return "自动播报已开启，将按本地推算时间播放。"
    }

    private fun upcoming(payload: TrainsResponse, stationId: String, nowMs: Long): List<VoiceEvent> {
        return VoiceModel.eventsForPayload(payload, stationId, nowMs).filter { ev ->
            ev.atMs >= armedAt &&
                ev.atMs + VoiceModel.CATCHUP_MS >= nowMs &&
                !announced.contains(ev.key)
        }
    }

    fun nextText(payload: TrainsResponse?, stationId: String, nowMs: Long): String {
        if (payload == null) return "下一次播报：等待车次数据"
        val next = upcoming(payload, stationId, nowMs).firstOrNull()
        if (next == null) {
            return if (enabled) "今日后续暂无推算播报。" else "开启后将按计划时刻自动播报。"
        }
        val prefix = if (enabled) "下一次" else "开启后下一次"
        return "$prefix：${BoardRules.bjClockText(next.atMs, false)} · ${next.label} · ${next.trainNo}次"
    }

    // MARK: - 开关

    fun updateEnabled(on: Boolean) {
        enabled = on
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        armedAt = System.currentTimeMillis()
        error = false
        if (!on) {
            stop("自动播报已关闭。")
        } else {
            message = "自动播报已开启。"
            error = false
        }
    }

    // MARK: - 自动播报（每秒由 AppStore.tick 调用；仅在 01 车站信息页面）

    fun onTick(payload: TrainsResponse?, stationId: String, nowMs: Long) {
        if (!enabled || loading || playing) return
        if (payload == null || payload.date != BoardRules.bjDateKey(nowMs)) return
        val events = VoiceModel.eventsForPayload(payload, stationId, nowMs)
        val due = events.firstOrNull { ev ->
            !announced.contains(ev.key) &&
                ev.atMs >= armedAt &&
                nowMs >= ev.atMs &&
                nowMs - ev.atMs <= VoiceModel.CATCHUP_MS
        } ?: return
        announced.add(due.key)
        playEvent(due, "auto")
    }

    /// 切换车站或离开 / 返回 01 页面：重新计时并停止当前播放（对照网页端 armedAt + stopVoice('')）。
    fun rearm() {
        armedAt = System.currentTimeMillis()
        stop("")
    }

    // MARK: - 弹窗

    fun openDialog(train: Train, payload: TrainsResponse?, stationId: String, nowMs: Long) {
        val events = VoiceModel.eventsForPayload(payload, stationId, nowMs)
        dialog = VoiceDialogState(train = train, events = events)
    }

    fun closeDialog() {
        dialog = null
    }

    fun playDialogScene(scene: String) {
        val state = dialog ?: return
        val trainId = state.train.id.ifEmpty { state.train.trainNo }
        val ev = VoiceModel.eventForTrainScene(state.events, trainId, scene) ?: return
        playEvent(ev, "preview")
    }

    // MARK: - 合成与播放

    fun playEvent(ev: VoiceEvent, source: String = "preview") {
        haltCurrent()
        val seq = requestSeq
        loading = true
        playing = false
        error = false
        trainNo = ev.trainNo
        previewLabel = ev.label
        message = "正在合成播报…"
        job = scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { synthesizeAndDownload(seq, ev) }
                if (seq != requestSeq) {
                    file.delete()
                    return@launch
                }
                tempFile = file
                message = "正在载入：${ev.label} · ${ev.trainNo}次"
                val mp = MediaPlayer()
                player = mp
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                mp.setAudioAttributes(attrs)
                mp.setDataSource(file.absolutePath)
                mp.setOnPreparedListener { m ->
                    if (seq != requestSeq || player !== m) {
                        releasePlayerInstance(m)
                        return@setOnPreparedListener
                    }
                    loading = false
                    playing = true
                    error = false
                    message = "正在播报：${ev.label} · ${ev.trainNo}次"
                    try {
                        m.start()
                    } catch (e: Exception) {
                        loading = false
                        playing = false
                        error = true
                        message = "音频播放失败，请检查合成服务或素材后重试。"
                        releasePlayerInstance(m)
                    }
                }
                mp.setOnCompletionListener { m ->
                    if (seq == requestSeq && player === m) {
                        loading = false
                        playing = false
                        error = false
                        message = "播放完成：${ev.label} · ${ev.trainNo}次"
                    }
                    releasePlayerInstance(m)
                }
                mp.setOnErrorListener { m, _, _ ->
                    if (seq == requestSeq && player === m) {
                        loading = false
                        playing = false
                        error = true
                        message = "音频播放失败，请检查合成服务或素材后重试。"
                    }
                    releasePlayerInstance(m)
                    true
                }
                mp.prepareAsync()
            } catch (e: Exception) {
                if (seq != requestSeq) return@launch
                loading = false
                playing = false
                error = true
                message = "播报不可用：${e.message ?: "语音合成失败"}"
            }
        }
    }

    fun stop(msg: String = "已停止当前播报。") {
        haltCurrent()
        loading = false
        playing = false
        error = false
        message = msg
    }

    fun dispose() {
        haltCurrent()
    }

    private fun haltCurrent() {
        requestSeq += 1
        volatileSeq = requestSeq
        job?.cancel()
        job = null
        try {
            activeConnection?.disconnect()
        } catch (_: Exception) {
        }
        activeConnection = null
        releasePlayer()
    }

    private fun releasePlayer() {
        val p = player
        player = null
        if (p != null) {
            try {
                p.stop()
            } catch (_: Exception) {
            }
            try {
                p.release()
            } catch (_: Exception) {
            }
        }
        tempFile?.delete()
        tempFile = null
    }

    private fun releasePlayerInstance(m: MediaPlayer) {
        if (player === m) {
            player = null
            tempFile?.delete()
            tempFile = null
        }
        try {
            m.reset()
        } catch (_: Exception) {
        }
        try {
            m.release()
        } catch (_: Exception) {
        }
    }

    private fun resolveMediaUrl(raw: String): String = when {
        raw.startsWith("http://") || raw.startsWith("https://") -> raw
        raw.startsWith("/") -> ApiClient.BASE_URL + raw
        else -> ApiClient.BASE_URL + "/" + raw
    }

    private fun synthesizeAndDownload(seq: Int, ev: VoiceEvent): File {
        val body = JSONObject().apply {
            put("scene", ev.scene)
            put("fields", ev.fields.toJson())
        }.toString()
        val connection = URL("${ApiClient.BASE_URL}/api/announcements/synthesize").openConnection() as HttpURLConnection
        activeConnection = connection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 25_000
            connection.doOutput = true
            connection.useCaches = false
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.setRequestProperty("Accept", "application/json")
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val detail = try {
                    JSONObject(text).optString("error")
                } catch (_: Exception) {
                    ""
                }
                throw ApiException(detail.ifEmpty { "语音合成失败（HTTP $code）" })
            }
            val data = try {
                JSONObject(text)
            } catch (_: Exception) {
                throw ApiException("语音合成返回格式异常")
            }
            if (!data.optBoolean("ok", false)) {
                throw ApiException(data.optString("error").ifEmpty { "语音合成失败" })
            }
            val rawUrl = data.optString("url", "")
            if (rawUrl.isEmpty()) throw ApiException("语音合成未返回音频地址")
            return downloadAudio(seq, resolveMediaUrl(rawUrl))
        } catch (e: java.net.SocketTimeoutException) {
            throw ApiException("语音合成超时，请稍后重试")
        } catch (e: java.net.ConnectException) {
            throw ApiException("无法连接车站数据服务器")
        } catch (e: java.net.UnknownHostException) {
            throw ApiException("无法连接车站数据服务器")
        } catch (e: java.io.IOException) {
            throw ApiException("网络不可用，请检查网络连接")
        } finally {
            try {
                connection.disconnect()
            } catch (_: Exception) {
            }
            if (activeConnection === connection) activeConnection = null
        }
    }

    private fun downloadAudio(seq: Int, urlString: String): File {
        val connection = URL(urlString).openConnection() as HttpURLConnection
        activeConnection = connection
        var file: File? = null
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15_000
            connection.readTimeout = 25_000
            connection.useCaches = false
            connection.instanceFollowRedirects = true
            val code = connection.responseCode
            if (code !in 200..299) throw ApiException("语音音频读取失败（HTTP $code）")
            val out = File.createTempFile("voice_", ".wav", cacheDir)
            file = out
            var total = 0
            connection.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        if (seq != volatileSeq) {
                            throw ApiException("已取消")
                        }
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_AUDIO_BYTES) throw ApiException("语音音频过大")
                        output.write(buffer, 0, read)
                    }
                }
            }
            return out
        } catch (e: Exception) {
            file?.delete()
            if (e is ApiException) throw e
            if (e is java.net.SocketTimeoutException) throw ApiException("语音音频读取超时")
            if (e is java.io.IOException) throw ApiException("语音音频读取失败")
            throw e
        } finally {
            try {
                connection.disconnect()
            } catch (_: Exception) {
            }
            if (activeConnection === connection) activeConnection = null
        }
    }
}
