package com.andy.stationscreen

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/// 车次状态（仅按计划时刻与北京时间本地推断，非官方状态）。
data class TrainStatus(val key: String, val label: String)

/// 车站大屏与车站信息的纯规则，逐条对照网页端 `board_model.js` / `app.js` 与 iOS 版实现。
object BoardRules {
    const val WINDOW_MINUTES = 60
    const val CHECK_WINDOW_MINUTES = 15
    const val MAX_ROWS = 40
    const val PAGE_SIZE = 14
    const val PAGE_INTERVAL_MS = 20000.0

    enum class Direction(val title: String, val spacedTitle: String, val english: String) {
        UP("上行", "上 行", "UP · PLANNED DEPARTURES"),
        DOWN("下行", "下 行", "DOWN · PLANNED DEPARTURES")
    }

    enum class BoardStatus(val label: String, val colorKey: String) {
        TICKET("检票", "green"),
        WAITING("候车", "blue"),
        LATER("后续", "gray")
    }

    data class BoardRow(
        val train: Train,
        val direction: Direction,
        val effectiveDepartureMinute: Int,
        val minutesToDeparture: Double,
        val boardStatus: BoardStatus,
        val inWindow: Boolean
    ) {
        val rowId: String get() = "${train.id}|${train.trainNo}|$effectiveDepartureMinute"
    }

    data class BoardModel(
        val up: List<BoardRow>,
        val down: List<BoardRow>
    )

    data class PageState(
        val page: Int,
        val pages: Int,
        val total: Int,
        val pageSize: Int,
        val start: Int,
        val end: Int,
        val secondsToNext: Int?
    )

    // MARK: - 北京时间

    private val bjTimeZone: TimeZone = TimeZone.getTimeZone("GMT+8")

    private fun calendar(ms: Long): Calendar =
        Calendar.getInstance(bjTimeZone, Locale.CHINA).apply { timeInMillis = ms }

    fun bjDateKey(ms: Long): String {
        val c = calendar(ms)
        return String.format(
            Locale.US, "%04d-%02d-%02d",
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun bjMinuteOfDay(ms: Long): Double {
        val c = calendar(ms)
        return c.get(Calendar.HOUR_OF_DAY) * 60.0 +
            c.get(Calendar.MINUTE) +
            c.get(Calendar.SECOND) / 60.0
    }

    fun bjClockText(ms: Long, seconds: Boolean = true): String {
        val c = calendar(ms)
        val hour = String.format(Locale.US, "%02d", c.get(Calendar.HOUR_OF_DAY))
        val minute = String.format(Locale.US, "%02d", c.get(Calendar.MINUTE))
        return if (seconds) {
            "$hour:$minute:${String.format(Locale.US, "%02d", c.get(Calendar.SECOND))}"
        } else {
            "$hour:$minute"
        }
    }

    fun bjLongDate(ms: Long): String {
        val c = calendar(ms)
        val weekdays = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")
        val index = (c.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)
        return "${c.get(Calendar.YEAR)}年${c.get(Calendar.MONTH) + 1}月${c.get(Calendar.DAY_OF_MONTH)}日 ${weekdays[index]}"
    }

    /// 把分钟数（可为跨日 1440+）格式化为 HH:mm，自动按 24 小时取模。
    fun minuteLabel(minute: Int): String {
        val wrapped = ((minute % 1440) + 1440) % 1440
        return String.format(Locale.US, "%02d:%02d", wrapped / 60, wrapped % 60)
    }

    // MARK: - 01 车站信息：车次状态（本地推断）

    fun trainStatus(train: Train, boardDate: String, nowMs: Long): TrainStatus {
        if (boardDate.isNotEmpty() && boardDate != bjDateKey(nowMs)) {
            return TrainStatus("otherday", "—")
        }
        val nowMin = bjMinuteOfDay(nowMs)
        val arrive = train.arriveMinute?.toDouble()
        val depart = train.departMinute?.toDouble()

        return when {
            arrive == null && depart != null -> {
                when {
                    nowMin >= depart -> TrainStatus("departed", "已发车")
                    depart - nowMin <= 20 -> TrainStatus("soon", "即将发车")
                    else -> TrainStatus("waiting", "候车")
                }
            }
            arrive != null && depart == null -> {
                when {
                    nowMin >= arrive -> TrainStatus("arrived", "已到达")
                    arrive - nowMin <= 15 -> TrainStatus("arriving", "即将到达")
                    else -> TrainStatus("waiting", "候车")
                }
            }
            arrive != null && depart != null -> {
                val depAdjusted = if (train.departsNextDay) depart + 1440 else depart
                when {
                    nowMin < arrive -> {
                        if (arrive - nowMin <= 15) TrainStatus("arriving", "即将到达")
                        else TrainStatus("waiting", "候车")
                    }
                    nowMin < depAdjusted -> TrainStatus("stopping", "停站中")
                    else -> TrainStatus("departed", "已发车")
                }
            }
            else -> TrainStatus("unknown", "—")
        }
    }

    // MARK: - 02 车站大屏：方向 / 有效开点

    /// 上行 = 车次号末位数字为偶数；下行 = 奇数；没有数字则无法推断、不进入两列。
    fun directionFromTrainNo(trainNo: String): Direction? {
        val last = trainNo.lastOrNull { it in '0'..'9' } ?: return null
        val value = last - '0'
        return if (value % 2 == 0) Direction.UP else Direction.DOWN
    }

    /// 计划开点（0..1439）；只有上游 `departsNextDay` 才会把开点移到次日。
    fun effectiveDepartureMinute(train: Train): Int? {
        val minute = train.departMinute ?: return null
        if (minute < 0 || minute >= 1440) return null
        return minute + if (train.departsNextDay) 1440 else 0
    }

    private val boardRowComparator: Comparator<BoardRow> =
        compareBy<BoardRow> { it.effectiveDepartureMinute }
            .thenBy { it.train.trainNo }

    /// 未来 1 小时内（含边界）的检票 / 候车车次，每侧最多 40 条。
    fun upcomingModel(payload: TrainsResponse, nowMinute: Double, todayDate: String): BoardModel {
        if (todayDate.isEmpty() || payload.date != todayDate || !nowMinute.isFinite()) {
            return BoardModel(emptyList(), emptyList())
        }
        val candidates = mutableListOf<BoardRow>()
        for (train in payload.trains) {
            val dep = effectiveDepartureMinute(train) ?: continue
            val depValue = dep.toDouble()
            if (depValue < nowMinute || depValue > nowMinute + WINDOW_MINUTES) continue
            val direction = directionFromTrainNo(train.trainNo) ?: continue
            val minutes = depValue - nowMinute
            val status = if (minutes <= CHECK_WINDOW_MINUTES) BoardStatus.TICKET else BoardStatus.WAITING
            candidates.add(
                BoardRow(
                    train = train,
                    direction = direction,
                    effectiveDepartureMinute = dep,
                    minutesToDeparture = minutes,
                    boardStatus = status,
                    inWindow = true
                )
            )
        }
        candidates.sortWith(boardRowComparator)
        val up = candidates.filter { it.direction == Direction.UP }.take(MAX_ROWS)
        val down = candidates.filter { it.direction == Direction.DOWN }.take(MAX_ROWS)
        return BoardModel(up, down)
    }

    /// 窗口优先，余位用 1 小时以后（严格大于 now+60）的当天车次补足到 targetRows（默认 14）。
    /// 补足行标记为「后续」，不推断检票 / 候车。每侧仍受 40 条上限约束。
    fun filledModel(
        payload: TrainsResponse,
        nowMinute: Double,
        todayDate: String,
        targetRows: Int = PAGE_SIZE
    ): BoardModel {
        if (todayDate.isEmpty() || payload.date != todayDate || !nowMinute.isFinite()) {
            return BoardModel(emptyList(), emptyList())
        }
        val target = min(MAX_ROWS, max(0, min(targetRows, MAX_ROWS)))
        val windowModel = upcomingModel(payload, nowMinute, todayDate)

        val laterUp = mutableListOf<BoardRow>()
        val laterDown = mutableListOf<BoardRow>()
        for (train in payload.trains) {
            val dep = effectiveDepartureMinute(train) ?: continue
            val depValue = dep.toDouble()
            if (depValue <= nowMinute + WINDOW_MINUTES) continue
            val direction = directionFromTrainNo(train.trainNo) ?: continue
            val row = BoardRow(
                train = train,
                direction = direction,
                effectiveDepartureMinute = dep,
                minutesToDeparture = depValue - nowMinute,
                boardStatus = BoardStatus.LATER,
                inWindow = false
            )
            if (direction == Direction.UP) laterUp.add(row) else laterDown.add(row)
        }
        laterUp.sortWith(boardRowComparator)
        laterDown.sortWith(boardRowComparator)

        val needUp = max(0, target - windowModel.up.size)
        val needDown = max(0, target - windowModel.down.size)
        val combinedUp = windowModel.up + laterUp.take(needUp)
        val combinedDown = windowModel.down + laterDown.take(needDown)
        return BoardModel(combinedUp.take(MAX_ROWS), combinedDown.take(MAX_ROWS))
    }

    // MARK: - 02 车站大屏：20 秒自动翻页

    fun pageState(totalRows: Int, elapsedMs: Double, pageSize: Int = PAGE_SIZE): PageState {
        val size = max(1, pageSize)
        val total = max(0, totalRows)
        val pages = max(1, ceil(total.toDouble() / size).toInt())
        val elapsed = if (elapsedMs.isFinite()) max(0.0, elapsedMs) else 0.0
        if (pages == 1) {
            return PageState(0, 1, total, size, 0, min(total, size), null)
        }
        val page = floor(elapsed / PAGE_INTERVAL_MS).toInt() % pages
        val remainder = elapsed % PAGE_INTERVAL_MS
        val remainingMs = PAGE_INTERVAL_MS - remainder
        val secondsToNext = max(0, ceil(remainingMs / 1000.0).toInt())
        return PageState(
            page = page, pages = pages, total = total, pageSize = size,
            start = page * size, end = min(total, (page + 1) * size),
            secondsToNext = secondsToNext
        )
    }

    fun pagerText(totalRows: Int, elapsedMs: Double, pageSize: Int = PAGE_SIZE): String {
        val state = pageState(totalRows, elapsedMs, pageSize)
        if (state.pages == 1) {
            return "第 1/1 页 · 距翻页 — 秒 · 共 ${state.total} 条 · 仅 1 页，不翻页"
        }
        return "第 ${state.page + 1}/${state.pages} 页 · 距翻页 ${state.secondsToNext ?: 0} 秒 · 共 ${state.total} 条"
    }
}
