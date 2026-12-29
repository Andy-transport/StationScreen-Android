package com.andy.stationscreen

import androidx.compose.ui.graphics.Color
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// MARK: - 本地演示数据（精确复刻站点 data.js 的 ROUTE_SEED）
// 03 运行时刻 / 04 列车位置 专用的本地演示时刻表（含模拟晚点），不来自 12306，也不与大屏真实车次联动。
// 站点 lat/lon 仅为公开城市/车站位置的近似演示坐标，仅用于卫星底图把站点放到大致位置；
// 连线是站点间直线示意，不代表实际铁路走向，更不是列车实时定位。

data class DemoStation(
    val id: String,
    val name: String,
    val sub: String,
    val lat: Double,
    val lon: Double
)

data class DemoPoint(val x: Float, val y: Float)

data class DemoStop(
    val station: String,
    val arr: Int?,
    val dep: Int?,
    val platform: String,
    val index: Int
)

data class DemoTrain(
    val id: String,
    val number: String,
    val type: String,
    val direction: String,
    val tone: Color,
    val origin: String,
    val destination: String,
    val gate: String,
    val platform: String,
    val stops: List<DemoStop>
)

data class DemoRoute(
    val id: String,
    val name: String,
    val short: String,
    val note: String,
    val stations: List<DemoStation>,
    val layout: List<DemoPoint>,
    val loop: Boolean,
    val trains: List<DemoTrain>
)

data class DemoStatus(val key: String, val label: String, val colorKey: String)

data class DemoPositionInfo(
    val phase: String,
    val label: String,
    val colorKey: String,
    val idx: Int,
    val from: Int,
    val to: Int,
    val progress: Float
)

object LocalDemo {

    val stationOrder = listOf("fengtai", "harbin")
    val stationNames = mapOf("fengtai" to "北京丰台", "harbin" to "哈尔滨站")

    private const val TONE_DOWN = 0xFFF2C66D
    private const val TONE_UP = 0xFF75C7E8
    private const val TONE_LOOP = 0xFF8BD8EF

    private fun stop(station: String, arr: String?, dep: String?, platform: String, i: Int): DemoStop =
        DemoStop(station, LocalDemoRules.toMin(arr), LocalDemoRules.toMin(dep), platform, i)

    private fun stops(vararg entries: Array<String?>): List<DemoStop> =
        entries.mapIndexed { i, e -> stop(e[0] ?: "", e[1], e[2], e[3] ?: "", i) }

    private fun train(
        id: String, type: String, direction: String, tone: Long,
        origin: String, destination: String, gate: String, platform: String,
        stops: List<DemoStop>
    ) = DemoTrain(
        id = id, number = id, type = type, direction = direction,
        tone = Color(tone), origin = origin, destination = destination,
        gate = gate, platform = platform, stops = stops
    )

    private val fengtai: List<DemoRoute> = listOf(
        DemoRoute(
            id = "fg_highspeed", name = "京广高铁方向", short = "京广高铁",
            note = "北京丰台 — 石家庄 — 郑州东 — 武汉 — 长沙南 — 贵阳北",
            stations = listOf(
                DemoStation("ft", "北京丰台", "北京", 39.8495, 116.297),
                DemoStation("sjz", "石家庄", "河北", 38.014, 114.494),
                DemoStation("zzd", "郑州东", "河南", 34.757, 113.777),
                DemoStation("wh", "武汉", "湖北", 30.609, 114.421),
                DemoStation("csn", "长沙南", "湖南", 28.151, 113.062),
                DemoStation("gyb", "贵阳北", "贵州", 26.62, 106.679)
            ),
            layout = listOf(
                DemoPoint(72f, 210f), DemoPoint(235f, 160f), DemoPoint(398f, 218f),
                DemoPoint(560f, 150f), DemoPoint(730f, 205f), DemoPoint(910f, 160f)
            ),
            loop = false,
            trains = listOf(
                train(
                    "D967", "动车", "down", TONE_DOWN, "北京丰台", "贵阳北", "27A、28A", "28",
                    stops(
                        arrayOf("北京丰台", null, "08:25", "28"),
                        arrayOf("石家庄", "09:45", "09:48", "3"),
                        arrayOf("郑州东", "11:10", "11:13", "12"),
                        arrayOf("武汉", "13:00", "13:05", "6"),
                        arrayOf("长沙南", "14:35", "14:38", "9"),
                        arrayOf("贵阳北", "18:30", null, "1")
                    )
                ),
                train(
                    "D968", "动车", "up", TONE_UP, "贵阳北", "北京丰台", "—", "22",
                    stops(
                        arrayOf("北京丰台", "16:50", null, "22"),
                        arrayOf("石家庄", "15:25", "15:28", "4"),
                        arrayOf("郑州东", "14:00", "14:03", "13"),
                        arrayOf("武汉", "12:05", "12:10", "7"),
                        arrayOf("长沙南", "10:30", "10:33", "10"),
                        arrayOf("贵阳北", null, "06:50", "2")
                    )
                ),
                train(
                    "G6735", "高铁", "down", TONE_DOWN, "北京丰台", "石家庄", "14A、15A", "15",
                    stops(
                        arrayOf("北京丰台", null, "08:20", "15"),
                        arrayOf("石家庄", "09:34", null, "1")
                    )
                ),
                train(
                    "G6736", "高铁", "up", TONE_UP, "石家庄", "北京丰台", "—", "20",
                    stops(
                        arrayOf("北京丰台", "08:36", null, "20"),
                        arrayOf("石家庄", null, "06:55", "1")
                    )
                )
            )
        ),
        DemoRoute(
            id = "fg_longhai", name = "京广—陇海方向", short = "京广陇海",
            note = "北京丰台 — 石家庄 — 邯郸 — 安阳 — 新乡 — 洛阳",
            stations = listOf(
                DemoStation("ft", "北京丰台", "北京", 39.8495, 116.297),
                DemoStation("sjz", "石家庄", "河北", 38.014, 114.494),
                DemoStation("hd", "邯郸", "河北", 36.611, 114.562),
                DemoStation("ay", "安阳", "河南", 36.087, 114.448),
                DemoStation("xx", "新乡", "河南", 35.3, 113.927),
                DemoStation("ly", "洛阳", "河南", 34.593, 112.464)
            ),
            layout = listOf(
                DemoPoint(90f, 178f), DemoPoint(255f, 222f), DemoPoint(424f, 166f),
                DemoPoint(594f, 220f), DemoPoint(756f, 168f), DemoPoint(910f, 212f)
            ),
            loop = false,
            trains = listOf(
                train(
                    "K269", "普速", "down", TONE_DOWN, "北京丰台", "洛阳", "16A、17A", "16",
                    stops(
                        arrayOf("北京丰台", null, "09:02", "16"),
                        arrayOf("石家庄", "11:25", "11:38", "8"),
                        arrayOf("邯郸", "13:00", "13:06", "2"),
                        arrayOf("安阳", "13:50", "13:56", "4"),
                        arrayOf("新乡", "15:05", "15:10", "2"),
                        arrayOf("洛阳", "16:10", null, "3")
                    )
                ),
                train(
                    "K270", "普速", "up", TONE_UP, "洛阳", "北京丰台", "—", "16",
                    stops(
                        arrayOf("北京丰台", "12:55", null, "16"),
                        arrayOf("石家庄", "10:30", "10:42", "6"),
                        arrayOf("邯郸", "09:00", "09:06", "3"),
                        arrayOf("安阳", "08:10", "08:16", "5"),
                        arrayOf("新乡", "07:05", "07:10", "3"),
                        arrayOf("洛阳", null, "06:05", "1")
                    )
                )
            )
        ),
        DemoRoute(
            id = "fg_jingyuan", name = "京原方向", short = "京原",
            note = "北京丰台 — 燕山 — 十渡 — 涞源",
            stations = listOf(
                DemoStation("ft", "北京丰台", "北京", 39.8495, 116.297),
                DemoStation("ys", "燕山", "北京", 39.725, 115.955),
                DemoStation("sd", "十渡", "北京", 39.642, 115.592),
                DemoStation("ly", "涞源", "河北", 39.357, 114.692)
            ),
            layout = listOf(
                DemoPoint(130f, 198f), DemoPoint(390f, 147f),
                DemoPoint(647f, 220f), DemoPoint(880f, 158f)
            ),
            loop = false,
            trains = listOf(
                train(
                    "L7655", "临客", "down", TONE_DOWN, "北京丰台", "涞源", "14A、15A", "15",
                    stops(
                        arrayOf("北京丰台", null, "08:40", "15"),
                        arrayOf("燕山", "09:41", "09:43", "2"),
                        arrayOf("十渡", "10:36", "10:38", "2"),
                        arrayOf("涞源", "12:25", null, "3")
                    )
                ),
                train(
                    "L7656", "临客", "up", TONE_UP, "涞源", "北京丰台", "—", "14",
                    stops(
                        arrayOf("北京丰台", "10:18", null, "14"),
                        arrayOf("燕山", "08:59", "09:01", "1"),
                        arrayOf("十渡", "08:08", "08:10", "1"),
                        arrayOf("涞源", null, "06:35", "1")
                    )
                )
            )
        )
    )

    private val harbin: List<DemoRoute> = listOf(
        DemoRoute(
            id = "hrb_loop", name = "哈尔滨环线", short = "环线高铁",
            note = "哈尔滨 — 牡丹江 — 佳木斯 — 哈尔滨（环线示意）",
            stations = listOf(
                DemoStation("hrb", "哈尔滨", "始发", 45.76, 126.631),
                DemoStation("mdj", "牡丹江", "黑龙江", 44.552, 129.632),
                DemoStation("jms", "佳木斯", "黑龙江", 46.8, 130.37),
                DemoStation("hrb_end", "哈尔滨", "终到", 45.76, 126.631)
            ),
            layout = listOf(
                DemoPoint(470f, 110f), DemoPoint(790f, 296f),
                DemoPoint(188f, 302f), DemoPoint(470f, 110f)
            ),
            loop = true,
            trains = listOf(
                train(
                    "D7933", "环线动车", "down", TONE_LOOP, "哈尔滨", "哈尔滨", "1号", "5",
                    stops(
                        arrayOf("哈尔滨", null, "08:25", "5"),
                        arrayOf("牡丹江", "10:25", "10:28", "3"),
                        arrayOf("佳木斯", "12:05", "12:08", "4"),
                        arrayOf("哈尔滨", "14:05", null, "5")
                    )
                ),
                train(
                    "D7931", "环线动车", "down", TONE_LOOP, "哈尔滨", "哈尔滨", "3号", "7",
                    stops(
                        arrayOf("哈尔滨", null, "09:20", "7"),
                        arrayOf("牡丹江", "11:15", "11:18", "4"),
                        arrayOf("佳木斯", "13:00", "13:03", "5"),
                        arrayOf("哈尔滨", "14:55", null, "7")
                    )
                )
            )
        ),
        DemoRoute(
            id = "hrb_south", name = "哈大方向", short = "哈大",
            note = "哈尔滨 — 长春西 — 沈阳北 — 大连北（方向示意）",
            stations = listOf(
                DemoStation("hrb", "哈尔滨", "黑龙江", 45.76, 126.631),
                DemoStation("ccx", "长春西", "吉林", 43.859, 125.191),
                DemoStation("syb", "沈阳北", "辽宁", 41.817, 123.433),
                DemoStation("dlb", "大连北", "辽宁", 39.011, 121.598)
            ),
            layout = listOf(
                DemoPoint(130f, 156f), DemoPoint(360f, 223f),
                DemoPoint(615f, 164f), DemoPoint(862f, 230f)
            ),
            loop = false,
            trains = listOf(
                train(
                    "K2624", "普速", "up", TONE_UP, "满洲里", "大连", "12、13", "13",
                    stops(
                        arrayOf("哈尔滨", "08:28", "08:34", "13"),
                        arrayOf("长春西", "10:10", "10:15", "4"),
                        arrayOf("沈阳北", "12:20", "12:26", "6"),
                        arrayOf("大连北", "15:40", null, "5")
                    )
                ),
                train(
                    "K1010", "普速", "up", TONE_UP, "黑河", "大连北", "2、3", "3",
                    stops(
                        arrayOf("哈尔滨", "09:02", "09:08", "3"),
                        arrayOf("长春西", "10:45", "10:50", "6"),
                        arrayOf("沈阳北", "12:55", "13:01", "8"),
                        arrayOf("大连北", "16:20", null, "7")
                    )
                )
            )
        )
    )

    val routes: Map<String, List<DemoRoute>> = mapOf("fengtai" to fengtai, "harbin" to harbin)

    fun routesFor(station: String): List<DemoRoute> =
        routes[station] ?: fengtai

    fun routeFor(station: String, routeId: String?): DemoRoute {
        val list = routesFor(station)
        return list.firstOrNull { it.id == routeId } ?: list.first()
    }

    fun firstTrain(route: DemoRoute): DemoTrain? = route.trains.firstOrNull()
}

object LocalDemoRules {
    private val BJ: TimeZone = TimeZone.getTimeZone("GMT+8")
    private val WEEKDAYS = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")

    fun toMin(s: String?): Int? {
        if (s.isNullOrEmpty()) return null
        val parts = s.split(":")
        if (parts.size < 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    fun pad2(n: Int): String = if (n < 10) "0$n" else "$n"

    fun minuteLabel(min: Double): String {
        val total = ((min % 1440.0) + 1440.0) % 1440.0
        val h = floor(total / 60.0).toInt() % 24
        val m = floor(total % 60.0).toInt()
        return "${pad2(h)}:${pad2(m)}"
    }

    fun minuteOfMs(ms: Long): Double {
        val cal = Calendar.getInstance(BJ)
        cal.timeInMillis = ms
        return cal.get(Calendar.HOUR_OF_DAY) * 60.0 + cal.get(Calendar.MINUTE) +
            cal.get(Calendar.SECOND) / 60.0 + cal.get(Calendar.MILLISECOND) / 60000.0
    }

    fun clockText(ms: Long, seconds: Boolean = true): String {
        val cal = Calendar.getInstance(BJ)
        cal.timeInMillis = ms
        val base = "${pad2(cal.get(Calendar.HOUR_OF_DAY))}:${pad2(cal.get(Calendar.MINUTE))}"
        return if (seconds) "$base:${pad2(cal.get(Calendar.SECOND))}" else base
    }

    fun dateLabel(ms: Long): String {
        val cal = Calendar.getInstance(BJ)
        cal.timeInMillis = ms
        val y = cal.get(Calendar.YEAR)
        val mo = pad2(cal.get(Calendar.MONTH) + 1)
        val d = pad2(cal.get(Calendar.DAY_OF_MONTH))
        val w = WEEKDAYS[cal.get(Calendar.DAY_OF_WEEK) - 1]
        return "$y.$mo.$d $w"
    }

    /// 以虚拟时刻的北京时间日期为基准，返回 HH:mm 的毫秒值。
    fun jumpToClock(curMs: Long, hh: Int, mm: Int): Long {
        val cal = Calendar.getInstance(BJ)
        cal.timeInMillis = curMs
        cal.set(Calendar.HOUR_OF_DAY, hh)
        cal.set(Calendar.MINUTE, mm)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /// 部分种子按行车顺序存储，部分按线路顺序存储；按首末站时刻归一化。
    fun travelOrder(train: DemoTrain): List<DemoStop> {
        val arr = train.stops
        if (arr.isEmpty()) return arr
        val first = arr.first()
        val last = arr.last()
        val firstT = first.dep ?: first.arr
        val lastT = last.arr ?: last.dep
        return if (firstT != null && lastT != null && firstT > lastT) arr.reversed() else arr
    }

    fun routeStatus(train: DemoTrain, nowMin: Double, delay: Int): DemoStatus {
        val stops = travelOrder(train)
        if (stops.isEmpty()) return DemoStatus("unknown", "—", "gray")
        val first = stops.first()
        val last = stops.last()
        val firstMove = (first.dep ?: first.arr ?: 0) + delay
        val finish = (last.arr ?: last.dep ?: 0) + delay
        val firstArrival = (first.arr ?: first.dep ?: 0) + delay
        if (delay > 0 && nowMin < finish) return DemoStatus("delayed", "晚点 +$delay 分", "orange")
        if (nowMin >= finish) return DemoStatus("arrived", "已到达", "gray")
        if (nowMin < firstArrival - 30) return DemoStatus("waiting", "待发", "blue")
        if (nowMin < firstArrival) return DemoStatus("waiting", "候车", "blue")
        for (s in stops) {
            val a = s.arr
            val d = s.dep
            if (a != null && d != null && nowMin >= a + delay && nowMin < d + delay) {
                return DemoStatus("stopped", "停站中", "cyan")
            }
        }
        if (nowMin < firstMove) return DemoStatus("waiting", "候车", "blue")
        for (i in 0 until stops.size - 1) {
            val from = (stops[i].dep ?: stops[i].arr ?: 0) + delay
            val to = (stops[i + 1].arr ?: stops[i + 1].dep ?: 0) + delay
            if (nowMin >= from && nowMin < to) return DemoStatus("running", "运行中", "green")
        }
        return DemoStatus("unknown", "停站中", "cyan")
    }

    fun trainPositionInfo(train: DemoTrain, nowMin: Double, delay: Int): DemoPositionInfo? {
        val stops = travelOrder(train)
        if (stops.isEmpty()) return null
        val first = stops.first()
        val last = stops.last()
        val firstMove = (first.dep ?: first.arr ?: 0) + delay
        val lastArr = (last.arr ?: last.dep ?: 0) + delay
        if (nowMin >= lastArr) {
            return DemoPositionInfo("arrived", "已到达", "gray", last.index, last.index, last.index, 1f)
        }
        for (s in stops) {
            val a = s.arr
            val d = s.dep ?: s.arr
            if (a != null && d != null && nowMin >= a + delay && nowMin < d + delay) {
                return DemoPositionInfo("stopped", "停站中", "cyan", s.index, s.index, s.index, 0f)
            }
        }
        for (i in 0 until stops.size - 1) {
            val fromT = (stops[i].dep ?: stops[i].arr ?: 0) + delay
            val toT = (stops[i + 1].arr ?: stops[i + 1].dep ?: 0) + delay
            if (nowMin >= fromT && nowMin < toT) {
                val prog = ((nowMin - fromT) / max(0.001, (toT - fromT).toDouble())).toFloat()
                return DemoPositionInfo(
                    "running", "运行中", "green",
                    stops[i].index, stops[i].index, stops[i + 1].index, prog.coerceIn(0f, 1f)
                )
            }
        }
        if (nowMin >= firstMove - 30 && nowMin < firstMove) {
            return DemoPositionInfo("waiting", "候车", "blue", first.index, first.index, first.index, 0f)
        }
        if (nowMin < firstMove - 30) return null
        return DemoPositionInfo("stopped", "停站中", "cyan", first.index, first.index, first.index, 0f)
    }

    /// 运行图时间范围：本线路所有列车到开时刻（含各自晚点）min/max，前后各留 45 分钟，取整到 30 分钟。
    fun diagramTimes(route: DemoRoute, delays: Map<String, Int>): Pair<Int, Int> {
        var minV = 9999
        var maxV = -1
        for (t in route.trains) {
            val delay = delays[t.id] ?: 0
            for (s in t.stops) {
                for (v in listOfNotNull(s.arr, s.dep)) {
                    minV = min(minV, v + delay)
                    maxV = max(maxV, v + delay)
                }
            }
        }
        if (maxV < 0) return Pair(0, 1440)
        val start = max(0, floor((minV - 45) / 30.0).toInt() * 30)
        val end = ceil((maxV + 45) / 30.0).toInt() * 30
        return Pair(start, end)
    }

    fun statusColorKeyToPalette(key: String): String = key
}

typealias ChartPoint = Pair<Double, Int>
