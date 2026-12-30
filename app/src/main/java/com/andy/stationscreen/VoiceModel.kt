package com.andy.stationscreen

import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/// 语音合成接口的 fields 字段（与网页端 voice_model.js 的 fieldsFor 完全一致）。
data class VoiceFields(
    val trainNo: String,
    val origin: String,
    val dest: String,
    val platform: String,
    val through: Boolean
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("trainNo", trainNo)
        put("origin", origin)
        put("dest", dest)
        put("platform", platform)
        put("through", through)
    }
}

/// 一条本地推算的播报事件。
data class VoiceEvent(
    val key: String,
    val trainId: String,
    val trainNo: String,
    val scene: String,
    val label: String,
    val atMs: Long,
    val timingLabel: String,
    val through: Boolean,
    val fields: VoiceFields
)

/// 试听弹窗里的 4 个场景（顺序与文案对照网页端 voiceScenesForDialog）。
data class VoiceSceneSpec(
    val id: String,
    val label: String,
    val desc: String
)

/// 纯本地时刻推算模型：逐条对照 /site/voice_model.js。
/// 所有时刻仅由 12306 计划到点 / 开点（minute）与北京时间墙钟推算，不是官方广播时刻或实时状态。
object VoiceModel {
    /// 到点之后仍允许「追赶」播报的时间窗（毫秒）。
    const val CATCHUP_MS = 90_000L

    const val LEAD_CHECKIN_MIN = 20
    const val LEAD_URGE_MIN = 10
    const val LEAD_STOP_MIN = 5
    const val LEAD_ARRIVE_THROUGH_MIN = 10

    val scenes: List<VoiceSceneSpec> = listOf(
        VoiceSceneSpec(
            id = "checkin",
            label = "检票",
            desc = "使用素材包“开始检票”模板，拼接始发、终到、车次等录音；开点前 20 分自动播报。"
        ),
        VoiceSceneSpec(
            id = "arrive",
            label = "到站",
            desc = "终到用“旅客出站提示”（计划到点），过路车用“过路车进站提示”（到点前 10 分预告）。"
        ),
        VoiceSceneSpec(
            id = "urge",
            label = "催促",
            desc = "使用素材包“催检”模板，拼接终到、车次与可用站台录音；开点前 10 分自动播报。"
        ),
        VoiceSceneSpec(
            id = "stop",
            label = "停止检票",
            desc = "复用“开始检票”前缀与新版车次素材，拼接旧版 RailwayBroadcast 的真实停检尾句（“现在停止检票……”）；开点前 5 分自动播报，跨素材包音色 / 音质可能有差异。"
        )
    )

    private val bjTimeZone: TimeZone = TimeZone.getTimeZone("GMT+8")
    private val datePattern = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")

    /// 把 `YYYY-MM-DD`（北京时间日历日）换算成该日 00:00 北京时间对应的 UTC 毫秒。
    fun bjDayStartMs(dateKey: String): Long? {
        val match = datePattern.matchEntire(dateKey) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null
        val cal = Calendar.getInstance(bjTimeZone, Locale.CHINA)
        cal.clear()
        cal.set(year, month - 1, day, 0, 0, 0)
        return cal.timeInMillis
    }

    /// 仅当 payload 是「今天（北京时间）」的真实车次数据时，返回当天全部推算播报事件（按时间升序）。
    fun eventsForPayload(payload: TrainsResponse?, stationId: String, nowMs: Long): List<VoiceEvent> {
        if (payload == null || payload.trains.isEmpty()) return emptyList()
        if (payload.date != BoardRules.bjDateKey(nowMs)) return emptyList()
        val dayStart = bjDayStartMs(payload.date) ?: return emptyList()
        val events = ArrayList<VoiceEvent>()

        fun add(train: Train, scene: String, label: String, atMs: Long, timingLabel: String, through: Boolean = false) {
            if (train.trainNo.isEmpty()) return
            val trainId = train.id.ifEmpty { train.trainNo }
            val fields = VoiceFields(
                trainNo = train.trainNo,
                origin = train.origin ?: "",
                dest = train.destination ?: "",
                platform = train.platform ?: "",
                through = through
            )
            events.add(
                VoiceEvent(
                    key = "$stationId|${payload.date}|$trainId|$scene|$atMs|${if (through) 1 else 0}",
                    trainId = trainId,
                    trainNo = train.trainNo,
                    scene = scene,
                    label = label,
                    atMs = atMs,
                    timingLabel = timingLabel,
                    through = through,
                    fields = fields
                )
            )
        }

        for (train in payload.trains) {
            val departMinute = train.departMinute
            if (departMinute != null) {
                val depMs = dayStart + (departMinute + if (train.departsNextDay) 1440 else 0) * 60_000L
                add(
                    train, "checkin", "检票",
                    depMs - LEAD_CHECKIN_MIN * 60_000L, "开点前 $LEAD_CHECKIN_MIN 分"
                )
                add(
                    train, "urge", "催促",
                    depMs - LEAD_URGE_MIN * 60_000L, "开点前 $LEAD_URGE_MIN 分"
                )
                add(
                    train, "stop", "停止检票",
                    depMs - LEAD_STOP_MIN * 60_000L, "开点前 $LEAD_STOP_MIN 分"
                )
            }
            val arriveMinute = train.arriveMinute
            if (arriveMinute != null) {
                val arrMs = dayStart + arriveMinute * 60_000L
                val through = !train.terminatesAtStation && departMinute != null
                if (through) {
                    add(
                        train, "arrive", "到站预告",
                        arrMs - LEAD_ARRIVE_THROUGH_MIN * 60_000L,
                        "到点前 $LEAD_ARRIVE_THROUGH_MIN 分预告",
                        through = true
                    )
                } else {
                    add(train, "arrive", "到站", arrMs, "计划到点")
                }
            }
        }
        events.sortWith(
            compareBy<VoiceEvent> { it.atMs }
                .thenBy { it.trainNo }
                .thenBy { it.scene }
        )
        return events
    }

    fun eventForTrainScene(events: List<VoiceEvent>, trainId: String, scene: String): VoiceEvent? =
        events.firstOrNull { it.trainId == trainId && it.scene == scene }
}
