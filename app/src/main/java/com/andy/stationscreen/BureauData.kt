package com.andy.stationscreen

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/// 单个铁路局下辖的城市统计（名称 + 站数）。
data class BureauCity(val name: String, val count: Int)

/// 一个铁路局（或「未归属」）的元数据，对齐网页版 `BUREAUS`。
data class BureauInfo(
    val id: String,
    val bureau: String,
    val shortName: String,
    val name: String,
    val scope: String,
    val stationCount: Int,
    val cityCount: Int,
    val cities: List<BureauCity>
)

/// 19 项铁路局选站数据（18 个铁路局 + 未归属）。
/// 数据来自网页版同源的 `bureau_data.js`（CnTrainHub 公开数据 + 本地 12306 站名快照推断），
/// 归属为参考推断、非官方，交界地区可能有跨局例外；随包打包为 `assets/bureau_data.json`，离线可用。
class BureauData(
    val builtAt: String,
    val note: String,
    val unassigned: String,
    val bureaus: List<BureauInfo>,
    val stationBureau: Map<String, String>
) {
    private val byName: Map<String, BureauInfo> = bureaus.associateBy { it.bureau }

    fun record(name: String): BureauInfo? = byName[name]

    /// 车站 id → 铁路局简称（哈尔滨局 / 北京局 … / 未归属）。未知 id 归「未归属」，不编造归属。
    fun bureauOf(stationId: String): String {
        val name = stationBureau[stationId]
        return if (name != null && byName.containsKey(name)) name else unassigned
    }

    companion object {
        fun load(context: Context): BureauData {
            val text = context.assets.open("bureau_data.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(text)
            val bureaus = mutableListOf<BureauInfo>()
            val arr = root.optJSONArray("bureaus") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val cities = mutableListOf<BureauCity>()
                val ca = o.optJSONArray("cities") ?: JSONArray()
                for (j in 0 until ca.length()) {
                    val c = ca.optJSONObject(j) ?: continue
                    cities.add(BureauCity(c.optString("name"), c.optInt("count")))
                }
                bureaus.add(
                    BureauInfo(
                        id = o.optString("id"),
                        bureau = o.optString("bureau"),
                        shortName = o.optString("shortName"),
                        name = o.optString("name"),
                        scope = o.optString("scope"),
                        stationCount = o.optInt("stationCount"),
                        cityCount = o.optInt("cityCount"),
                        cities = cities
                    )
                )
            }
            val map = HashMap<String, String>(4096)
            val sb = root.optJSONObject("stationBureau") ?: JSONObject()
            val keys = sb.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = sb.optString(k)
            }
            return BureauData(
                builtAt = root.optString("builtAt"),
                note = root.optString("note"),
                unassigned = root.optString("unassigned").ifEmpty { "未归属" },
                bureaus = bureaus,
                stationBureau = map
            )
        }
    }
}
