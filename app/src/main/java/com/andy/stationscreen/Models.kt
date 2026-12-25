package com.andy.stationscreen

import org.json.JSONObject

// MARK: - 宽松解析工具
// 上游为 12306 微信小程序接口的非官方代理，字段可能缺失、为 null 或类型漂移。
// 所有解析都走宽松助手，保证任何缺字段 / 空值都不会让 App 崩溃。

internal fun JSONObject.looseString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is String -> value
        is Number -> value.toString()
        is Boolean -> if (value) "true" else "false"
        else -> null
    }
}

internal fun JSONObject.flexString(key: String): String? =
    looseString(key)?.takeIf { it.isNotEmpty() }

internal fun JSONObject.flexInt(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toDouble().takeIf { it.isFinite() }?.toInt()
        is String -> {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) null
            else trimmed.toIntOrNull() ?: trimmed.toDoubleOrNull()?.takeIf { it.isFinite() }?.toInt()
        }
        else -> null
    }
}

internal fun JSONObject.flexDouble(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toDouble().takeIf { it.isFinite() }
        is String -> value.toDoubleOrNull()?.takeIf { it.isFinite() }
        else -> null
    }
}

internal fun JSONObject.flexBool(key: String): Boolean? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Boolean -> value
        is Number -> value.toDouble() != 0.0
        is String -> when (value.lowercase()) {
            "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> null
        }
        else -> null
    }
}

// MARK: - 车站目录

data class Station(
    val id: String,
    val name: String,
    val full: String,
    val code: String,
    val pinyin: String,
    val shortPinyin: String,
    val city: String,
    val searchAbbr: String,
    val index: Int,
    val internalCode: String,
    val en: String,
    val bureau: String,
    val isQuick: Boolean
) {
    companion object {
        val quickIds: Set<String> = setOf("fengtai", "harbin")

        val quickFallback: List<Station> = listOf(
            Station(
                id = "fengtai", name = "北京丰台", full = "北京丰台站", code = "FTP",
                pinyin = "beijingfengtai", shortPinyin = "bjft", city = "北京",
                searchAbbr = "bjt", index = 233, internalCode = "0357",
                en = "BEIJING FENGTAI", bureau = "中国铁路北京局集团", isQuick = true
            ),
            Station(
                id = "harbin", name = "哈尔滨站", full = "哈尔滨站", code = "HBB",
                pinyin = "haerbin", shortPinyin = "heb", city = "哈尔滨",
                searchAbbr = "heb", index = 73, internalCode = "0034",
                en = "HARBIN", bureau = "中国铁路哈尔滨局集团", isQuick = true
            )
        )

        fun fromJson(json: JSONObject): Station {
            val rawId = json.flexString("id") ?: ""
            val rawName = json.flexString("name") ?: rawId
            val rawFull = json.flexString("full")
                ?: if (rawName.endsWith("站")) rawName else rawName + "站"
            val rawPinyin = json.flexString("pinyin") ?: ""
            val rawCode = json.flexString("code") ?: ""
            val rawCity = json.flexString("city") ?: ""
            val short = json.flexString("shortPinyin") ?: rawPinyin
            val abbr = json.flexString("searchAbbr") ?: short
            val index = json.flexInt("index") ?: 999999
            val internalCode = json.flexString("internalCode") ?: ""
            val en = json.flexString("en") ?: when (rawId) {
                "fengtai" -> "BEIJING FENGTAI"
                "harbin" -> "HARBIN"
                else -> if (rawPinyin.isEmpty()) rawCode.uppercase() else rawPinyin.uppercase()
            }
            val bureau = json.flexString("bureau") ?: when (rawId) {
                "fengtai" -> "中国铁路北京局集团"
                "harbin" -> "中国铁路哈尔滨局集团"
                else -> "全国车站目录 · 站名快照"
            }
            return Station(
                id = rawId, name = rawName, full = rawFull, code = rawCode,
                pinyin = rawPinyin, shortPinyin = short, city = rawCity,
                searchAbbr = abbr, index = index, internalCode = internalCode,
                en = en, bureau = bureau, isQuick = rawId in quickIds
            )
        }
    }
}

data class DataSourceInfo(
    val name: String? = null,
    val note: String? = null,
    val official: Boolean? = null,
    val upstream: String? = null
) {
    companion object {
        fun fromJson(json: JSONObject): DataSourceInfo = DataSourceInfo(
            name = json.flexString("name"),
            note = json.flexString("note"),
            official = json.flexBool("official"),
            upstream = json.flexString("upstream")
        )
    }
}

data class StationsResponse(
    val ok: Boolean,
    val count: Int?,
    val fetchedAt: String?,
    val sourceName: String?,
    val sha256: String?,
    val fallback: Boolean,
    val error: String?,
    val stations: List<Station>
) {
    companion object {
        fun parse(text: String): StationsResponse {
            val obj = JSONObject(text)
            val list = mutableListOf<Station>()
            val array = obj.optJSONArray("stations")
            if (array != null) {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    try {
                        list.add(Station.fromJson(item))
                    } catch (_: Exception) {
                        // 跳过畸形条目，继续解析其余车站
                    }
                }
            }
            val source = obj.optJSONObject("source")
            return StationsResponse(
                ok = obj.flexBool("ok") ?: false,
                count = obj.flexInt("count"),
                fetchedAt = obj.flexString("fetchedAt"),
                sourceName = source?.flexString("name"),
                sha256 = obj.flexString("sha256"),
                fallback = obj.flexBool("fallback") ?: false,
                error = obj.flexString("error"),
                stations = list
            )
        }
    }
}

// MARK: - 车次数据

data class ApiStation(
    val id: String?,
    val name: String?,
    val full: String?,
    val code: String?
) {
    companion object {
        fun fromJson(json: JSONObject): ApiStation = ApiStation(
            id = json.flexString("id"),
            name = json.flexString("name"),
            full = json.flexString("full"),
            code = json.flexString("code")
        )
    }
}

data class TrainCounts(
    val total: Int?,
    val originating: Int?,
    val terminating: Int?,
    val through: Int?,
    val withPlatform: Int?,
    val missingPlatform: Int?,
    val withArrive: Int?,
    val withDepart: Int?
) {
    companion object {
        fun fromJson(json: JSONObject): TrainCounts = TrainCounts(
            total = json.flexInt("total"),
            originating = json.flexInt("originating"),
            terminating = json.flexInt("terminating"),
            through = json.flexInt("through"),
            withPlatform = json.flexInt("withPlatform"),
            missingPlatform = json.flexInt("missingPlatform"),
            withArrive = json.flexInt("withArrive"),
            withDepart = json.flexInt("withDepart")
        )
    }
}

data class Train(
    val id: String,
    val trainNo: String,
    val type: String,
    val typeGroup: String,
    val origin: String?,
    val destination: String?,
    val arrive: String?,
    val depart: String?,
    val arriveMinute: Int?,
    val departMinute: Int?,
    val sortMinute: Int?,
    val originAtStation: Boolean,
    val terminatesAtStation: Boolean,
    val departsNextDay: Boolean,
    val platform: String?,
    val stationNo: String?,
    val baseDatetime: String?
) {
    companion object {
        fun fromJson(json: JSONObject): Train {
            val number = json.flexString("trainNo") ?: "—"
            return Train(
                id = json.flexString("id") ?: number,
                trainNo = number,
                type = json.flexString("type") ?: "",
                typeGroup = json.flexString("typeGroup") ?: "",
                origin = json.flexString("origin"),
                destination = json.flexString("destination"),
                arrive = json.looseString("arrive"),
                depart = json.looseString("depart"),
                arriveMinute = json.flexInt("arriveMinute"),
                departMinute = json.flexInt("departMinute"),
                sortMinute = json.flexInt("sortMinute"),
                originAtStation = json.flexBool("originAtStation") ?: false,
                terminatesAtStation = json.flexBool("terminatesAtStation") ?: false,
                departsNextDay = json.flexBool("departsNextDay") ?: false,
                platform = json.looseString("platform"),
                stationNo = json.looseString("stationNo"),
                baseDatetime = json.flexString("baseDatetime")
            )
        }
    }
}

data class TrainsResponse(
    val ok: Boolean,
    val station: ApiStation?,
    val date: String,
    val sourceName: String?,
    val fetchedAt: String?,
    val fetchedAtMs: Double?,
    val cacheTtlSeconds: Int?,
    val stale: Boolean,
    val error: String?,
    val upstreamBaseDatetime: String?,
    val counts: TrainCounts?,
    val trains: List<Train>,
    val ageSeconds: Int?
) {
    companion object {
        fun parse(text: String): TrainsResponse {
            val obj = JSONObject(text)
            val list = mutableListOf<Train>()
            val array = obj.optJSONArray("trains")
            if (array != null) {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    try {
                        list.add(Train.fromJson(item))
                    } catch (_: Exception) {
                        // 跳过畸形条目
                    }
                }
            }
            val source = obj.optJSONObject("source")
            val counts = obj.optJSONObject("counts")
            return TrainsResponse(
                ok = obj.flexBool("ok") ?: false,
                station = obj.optJSONObject("station")?.let { ApiStation.fromJson(it) },
                date = obj.flexString("date") ?: "",
                sourceName = source?.flexString("name"),
                fetchedAt = obj.flexString("fetchedAt"),
                fetchedAtMs = obj.flexDouble("fetchedAtMs"),
                cacheTtlSeconds = obj.flexInt("cacheTtlSeconds"),
                stale = obj.flexBool("stale") ?: false,
                error = obj.flexString("error"),
                upstreamBaseDatetime = obj.flexString("upstreamBaseDatetime"),
                counts = counts?.let { TrainCounts.fromJson(it) },
                trains = list,
                ageSeconds = obj.flexInt("ageSeconds")
            )
        }
    }
}
