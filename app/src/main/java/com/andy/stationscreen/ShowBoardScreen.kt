package com.andy.stationscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

/// 02 车站大屏：上行 / 下行 分列（平板 / 横屏并排，手机竖屏分段切换），
/// 1 小时内检票 / 候车优先，余位用「后续」补足，每页 14 条、20 秒自动翻页。
@Composable
fun ShowBoardScreen(store: AppStore) {
    val p = LocalPalette.current
    val slot = store.currentSlot
    val payload = slot.payload
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = BottomNavContentClearance + navBottom),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            AppTopBar(store, AppStore.Mode.BOARD)
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
        }
        BoardHeadCard(store)
        SourceCard(store, slot)

        if (payload != null) {
            BoardBody(store, payload)
        } else if (slot.loading) {
            InfoMessageCard(
                title = "正在读取当天全部车次…",
                detail = "随后按北京时间筛选未来 1 小时，并用当天后续车次补足当前页。"
            )
        } else {
            InfoMessageCard(
                title = "车次数据暂时不可用",
                detail = if (slot.error.isEmpty()) "将自动重试，也可点击「立即刷新」。"
                else "${slot.error}。将自动重试，也可点击「立即刷新」。",
                isError = true,
                retry = { store.refreshAction() }
            )
        }

        BasicText(
            "上行 / 下行按车次号末位奇偶推断（偶数为上行、奇数为下行）；检票 / 候车按计划开点本地推断，均非官方状态，仅供参考。每侧最多 40 条、每页 14 条、20 秒翻页。",
            style = textStyle(p.textMuted, 11),
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun BoardBody(store: AppStore, payload: TrainsResponse) {
    // 分钟桶只在跨分钟时变化：日期每天、大屏车次模型每分钟才重算 + 重组一次，不跟每秒走时抖动。
    val minuteBucket by remember { derivedStateOf { floor(BoardRules.bjMinuteOfDay(store.nowMinuteMs)) } }
    val today by remember { derivedStateOf { BoardRules.bjDateKey(store.nowMinuteMs) } }
    if (payload.date.isNotEmpty() && payload.date != today) {
        InfoMessageCard(
            title = "接口返回的不是北京时间当天车次",
            detail = "无法套用“未来 1 小时”口径，请稍后刷新。"
        )
        return
    }
    val model by remember(payload, minuteBucket) {
        derivedStateOf { BoardRules.filledModel(payload, minuteBucket, payload.date) }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 640.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(Modifier.weight(1f)) { DirectionPanel(BoardRules.Direction.UP, model.up, store) }
                Box(Modifier.weight(1f)) { DirectionPanel(BoardRules.Direction.DOWN, model.down, store) }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DirectionSwitch(store)
                if (store.boardSide == BoardRules.Direction.UP) {
                    DirectionPanel(BoardRules.Direction.UP, model.up, store)
                } else {
                    DirectionPanel(BoardRules.Direction.DOWN, model.down, store)
                }
            }
        }
    }
}

@Composable
private fun BoardHeadCard(store: AppStore) {
    val p = LocalPalette.current
    val station = store.currentStation
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SealBox(text = (if (station.city.isEmpty()) station.name else station.city).take(1))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    BasicText(station.full, style = textStyle(p.textPrimary, 22, FontWeight.Bold))
                    BasicText(
                        "${station.en} · ${station.code} · ${station.bureau}",
                        style = textStyle(p.textSecondary, 10, FontWeight.Medium, mono = true),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText("旅客服务信息", style = textStyle(p.textPrimary, 16, FontWeight.Bold))
                    BasicText(
                        "PASSENGER INFORMATION DISPLAY",
                        style = textStyle(p.gold, 9, FontWeight.SemiBold, mono = true, letterSpacing = 1.1f)
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    NowDateText(store, style = textStyle(p.textSecondary, 11))
                    NowClockText(store, style = textStyle(p.gold, 22, FontWeight.SemiBold, mono = true))
                    BasicText(
                        "北京时间 · 真实走时 · 车次约 45 秒自动刷新",
                        style = textStyle(p.textMuted, 9)
                    )
                }
            }
        }
    }
}

@Composable
private fun DirectionSwitch(store: AppStore) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DirectionButton(store, BoardRules.Direction.UP, "上行", "UP", Modifier.weight(1f))
        DirectionButton(store, BoardRules.Direction.DOWN, "下行", "DOWN", Modifier.weight(1f))
    }
}

@Composable
private fun DirectionButton(
    store: AppStore,
    side: BoardRules.Direction,
    title: String,
    sub: String,
    modifier: Modifier
) {
    val p = LocalPalette.current
    val active = store.boardSide == side
    val color = if (active) p.goldSoft else p.textSecondary
    GlassButton(
        onClick = { store.boardSide = side },
        modifier = modifier,
        tone = if (active) GlassTone.PRIMARY else GlassTone.NEUTRAL,
        horizontalPadding = 10.dp,
        verticalPadding = 9.dp,
        rowModifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        BasicText(title, style = textStyle(color, 14, FontWeight.SemiBold))
        BasicText(sub, style = textStyle(color.copy(alpha = 0.75f), 10, FontWeight.SemiBold, mono = true))
    }
}

@Composable
private fun DirectionPanel(side: BoardRules.Direction, rows: List<BoardRules.BoardRow>, store: AppStore) {
    val p = LocalPalette.current
    // 只派生页码（20 秒才变化一次）：不在每秒走时时重组整张表。
    val page by remember(rows) {
        derivedStateOf {
            val elapsed = max(0.0, (store.nowMs - store.pagerAnchorMs).toDouble())
            BoardRules.pageState(rows.size, elapsed).page
        }
    }
    val start = (page * BoardRules.PAGE_SIZE).coerceAtMost(rows.size)
    val end = (start + BoardRules.PAGE_SIZE).coerceAtMost(rows.size)
    val slice = rows.subList(start, end)

    Panel(padding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(side.spacedTitle, style = textStyle(p.textPrimary, 19, FontWeight.Bold))
                    BasicText(
                        side.english,
                        style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 1.0f)
                    )
                }
                BasicText(
                    String.format(Locale.US, "%02d 列", rows.size),
                    style = textStyle(p.textSecondary, 13, FontWeight.SemiBold, mono = true)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText("计划开点", style = textStyle(p.textMuted, 10, FontWeight.Medium), modifier = Modifier.width(54.dp))
                BasicText(
                    "车次 / 类型 / 始发 → 终到",
                    style = textStyle(p.textMuted, 10, FontWeight.Medium),
                    modifier = Modifier.weight(1f)
                )
                BasicText(
                    "站台",
                    style = textStyle(p.textMuted, 10, FontWeight.Medium, textAlign = TextAlign.Center),
                    modifier = Modifier.width(42.dp)
                )
                BasicText(
                    "状态",
                    style = textStyle(p.textMuted, 10, FontWeight.Medium, textAlign = TextAlign.End),
                    modifier = Modifier.width(48.dp)
                )
            }

            Divider()

            if (slice.isEmpty()) {
                Column(
                    modifier = Modifier.padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BasicText(
                        "未来 1 小时内暂无${side.title}检票或候车车次",
                        style = textStyle(p.textPrimary, 14, FontWeight.SemiBold)
                    )
                    BasicText(
                        "当天也没有可补充的${side.title}后续车次；严格按计划开点筛选，不是当天全部车次。",
                        style = textStyle(p.textSecondary, 11)
                    )
                }
            } else {
                Column {
                    slice.forEachIndexed { index, row ->
                        BoardRowView(row)
                        if (index < slice.size - 1) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(p.border.copy(alpha = 0.55f)))
                        }
                    }
                }
            }

            Divider()

            BoardPagerText(
                store = store,
                totalRows = rows.size,
                color = if (rows.size > BoardRules.PAGE_SIZE) p.gold else p.textMuted
            )
        }
    }
}

@Composable
private fun Divider() {
    val p = LocalPalette.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
}

@Composable
private fun BoardRowView(row: BoardRules.BoardRow) {
    val p = LocalPalette.current
    val originText = if ((row.train.origin ?: "").isEmpty()) "—" else row.train.origin ?: ""
    val destinationText = if ((row.train.destination ?: "").isEmpty()) "—" else row.train.destination ?: ""
    val platformText = if ((row.train.platform ?: "").isEmpty()) "—" else row.train.platform ?: ""
    val typeText = row.train.type.ifEmpty { "—" }

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.width(54.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                BoardRules.minuteLabel(row.effectiveDepartureMinute),
                style = textStyle(p.gold, 15, FontWeight.SemiBold, mono = true)
            )
            if (row.train.departsNextDay) {
                BasicText("次日", style = textStyle(p.gold, 8, FontWeight.SemiBold))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                BasicText(
                    row.train.trainNo,
                    style = textStyle(p.textPrimary, 13, FontWeight.SemiBold, mono = true)
                )
                BasicText(typeText, style = textStyle(p.goldSoft, 10))
            }
            BasicText(
                "$originText → $destinationText",
                style = textStyle(p.textSecondary, 11),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicText(
            platformText,
            style = textStyle(p.textPrimary, 12, FontWeight.Medium, mono = true, textAlign = TextAlign.Center),
            modifier = Modifier.width(42.dp)
        )
        Box(modifier = Modifier.width(48.dp), contentAlignment = Alignment.CenterEnd) {
            BoardStatusPill(row.boardStatus)
        }
    }
}

/// 翻页倒计时文字：独立最小 Composable，每秒只重组这一行。
@Composable
private fun BoardPagerText(store: AppStore, totalRows: Int, color: Color) {
    val elapsed = max(0.0, (store.nowMs - store.pagerAnchorMs).toDouble())
    BasicText(
        BoardRules.pagerText(totalRows, elapsed),
        style = textStyle(color, 11, mono = true, textAlign = TextAlign.End),
        modifier = Modifier.fillMaxWidth()
    )
}
