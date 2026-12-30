package com.andy.stationscreen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/// 01 车站信息顶部的「STATION VOICE / 车站语音播报」简洁卡片。
@Composable
fun VoicePanelCard(store: AppStore) {
    val p = LocalPalette.current
    val voice = store.voice
    val payload = store.currentSlot.payload
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BasicText(
                            "STATION VOICE",
                            style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 1.4f)
                        )
                        MicroBadge("本地推算 · 非官方", p.gold)
                    }
                    BasicText("车站语音播报", style = textStyle(p.textPrimary, 16, FontWeight.Bold))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BasicText(
                        "自动播报：${if (voice.enabled) "开" else "关"}",
                        style = textStyle(if (voice.enabled) p.goldSoft else p.textSecondary, 12, FontWeight.SemiBold)
                    )
                    VoiceToggleSwitch(checked = voice.enabled, onCheckedChange = { voice.updateEnabled(it) })
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (voice.enabled && !voice.error) p.green else p.textMuted)
                )
                BasicText(
                    voice.statusText(payload),
                    style = textStyle(if (voice.error) p.red else p.textSecondary, 12, FontWeight.Medium)
                )
            }

            VoiceNextLine(store)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val busy = voice.busy
                GlassButton(
                    onClick = { if (busy) voice.stop() },
                    modifier = Modifier.graphicsLayer { alpha = if (busy) 1f else 0.42f },
                    tone = GlassTone.NEUTRAL,
                    horizontalPadding = 10.dp,
                    verticalPadding = 6.dp
                ) {
                    BasicText(
                        "停止播报",
                        style = textStyle(if (busy) p.textPrimary else p.textMuted, 12, FontWeight.SemiBold)
                    )
                }
                BasicText("点车次试听", style = textStyle(p.textMuted, 11))
            }

            BasicText(
                "检票：开点前 20 分 · 催促：开点前 10 分 · 停止检票：开点前 5 分 · 到站：终到按计划到点，过路车提前 10 分预告。仅按计划时刻本地推算，非官方广播，不代表实际检票或正晚点。",
                style = textStyle(p.textMuted, 10)
            )
        }
    }
}

/// 只订阅每秒走时与语音状态的最小文字行，避免整张卡片每秒重组。
@Composable
private fun VoiceNextLine(store: AppStore) {
    val p = LocalPalette.current
    val payload = store.currentSlot.payload
    BasicText(
        store.voice.nextText(payload, store.selectedStationId, store.nowMs),
        style = textStyle(p.textSecondary, 12, FontWeight.Medium)
    )
}

@Composable
private fun VoiceToggleSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val thumbOffset by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "voiceToggle"
    )
    Box(
        modifier = Modifier
            .width(46.dp)
            .height(26.dp)
            .clip(shape)
            .background(if (checked) p.gold.copy(alpha = 0.55f) else p.border)
            .border(1.dp, if (checked) p.goldSoft.copy(alpha = 0.80f) else p.borderStrong, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer { translationX = thumbOffset * 20.dp.toPx() }
                .size(22.dp)
                .clip(shape)
                .background(if (checked) p.goldSoft else p.textMuted)
        )
    }
}

/// 仅在弹窗打开时订阅 dialog 状态，避免每次明细变化都重组整个根布局。
@Composable
fun VoiceDialogHost(store: AppStore) {
    if (store.voice.dialog != null) VoiceDialogSheet(store)
}

/// 「{车次} 次播报试听」底部弹窗：4 个场景 + 推算时刻 + 说明 + 试听 / 停止播报 / 关闭。
@Composable
fun VoiceDialogSheet(store: AppStore) {
    val p = LocalPalette.current
    val voice = store.voice
    val state = voice.dialog ?: return
    BackHandler { voice.closeDialog() }
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp * 0.72f).dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { voice.closeDialog() }
            )
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Panel(padding = 14.dp) {
                Column(
                    modifier = Modifier
                        .heightIn(max = maxDialogHeight)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val train = state.train
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BasicText(
                                "STATION ANNOUNCEMENT · 试听",
                                style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 1.4f)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                BasicText(
                                    train.trainNo,
                                    style = textStyle(p.gold, 18, FontWeight.Bold, mono = true)
                                )
                                BasicText("次播报试听", style = textStyle(p.textPrimary, 18, FontWeight.Bold))
                            }
                            BasicText(
                                "${train.origin.orDash()} → ${train.destination.orDash()} · 到 ${train.arrive.orDash()} / 开 ${train.depart.orDash()} · 站台 ${train.platform.orDash()}",
                                style = textStyle(p.textSecondary, 11)
                            )
                        }
                        GlassSurface(
                            modifier = Modifier.size(32.dp),
                            shape = CircleShape,
                            tone = GlassTone.NEUTRAL,
                            onClick = { voice.closeDialog() }
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                GlyphIcon(Glyph.CLOSE, p.goldSoft, 13.dp)
                            }
                        }
                    }

                    BasicText(
                        "以下为本地按计划时刻推算的播报内容与试听，非官方调度，也不代表实际检票或正晚点。试听不受自动播报开关限制。",
                        style = textStyle(p.textSecondary, 11)
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val trainId = train.id.ifEmpty { train.trainNo }
                        for (scene in VoiceModel.scenes) {
                            val ev = VoiceModel.eventForTrainScene(state.events, trainId, scene.id)
                            VoiceSceneRow(
                                scene = scene,
                                ev = ev,
                                onTrial = { voice.playDialogScene(scene.id) }
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VoiceDialogStatus(store, Modifier.weight(1f))
                        val busy = voice.busy
                        GlassButton(
                            onClick = { if (busy) voice.stop() },
                            modifier = Modifier.graphicsLayer { alpha = if (busy) 1f else 0.42f },
                            tone = GlassTone.NEUTRAL,
                            horizontalPadding = 10.dp,
                            verticalPadding = 6.dp
                        ) {
                            BasicText(
                                "停止播报",
                                style = textStyle(if (busy) p.textPrimary else p.textMuted, 12, FontWeight.SemiBold)
                            )
                        }
                        GlassButton(
                            onClick = { voice.closeDialog() },
                            tone = GlassTone.SELECTED,
                            horizontalPadding = 12.dp,
                            verticalPadding = 6.dp
                        ) {
                            BasicText("关闭", style = textStyle(p.goldSoft, 12, FontWeight.SemiBold))
                        }
                    }

                    BasicText(
                        "音频由云端接口拼接用户提供的易程新版素材片段；停止检票尾句使用用户旧版 RailwayBroadcast「停止检票广播/4.mp3」的真实录音（不 TTS、不克隆、不拼接单字）。每条播报前后自动加“开始 / 结束”提醒音；非铁路官方播音。素材缺站名/车型录音时，对应内容不可合成。跨素材包音色 / 音质可能有差异；“停止播报”只控制当前播放。",
                        style = textStyle(p.textMuted, 10)
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceDialogStatus(store: AppStore, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val voice = store.voice
    BasicText(
        voice.statusText(store.currentSlot.payload),
        style = textStyle(if (voice.error) p.red else p.textSecondary, 11),
        modifier = modifier
    )
}

@Composable
private fun VoiceSceneRow(
    scene: VoiceSceneSpec,
    ev: VoiceEvent?,
    onTrial: () -> Unit
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.panelRaised)
            .border(1.dp, p.border, shape)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BasicText(scene.label, style = textStyle(p.textPrimary, 13, FontWeight.SemiBold))
                BasicText(
                    if (ev != null) {
                        "${BoardRules.bjClockText(ev.atMs, false)} · ${ev.timingLabel}"
                    } else {
                        "该车次无对应计划时刻"
                    },
                    style = textStyle(
                        if (ev != null) p.gold else p.textMuted,
                        11,
                        FontWeight.Medium,
                        mono = ev != null
                    )
                )
            }
            BasicText(scene.desc, style = textStyle(p.textSecondary, 11))
        }
        GlassButton(
            onClick = { if (ev != null) onTrial() },
            modifier = Modifier.graphicsLayer { alpha = if (ev != null) 1f else 0.4f },
            tone = if (ev != null) GlassTone.PRIMARY else GlassTone.NEUTRAL,
            horizontalPadding = 12.dp,
            verticalPadding = 6.dp
        ) {
            BasicText(
                "试听",
                style = textStyle(if (ev != null) p.goldSoft else p.textMuted, 12, FontWeight.SemiBold)
            )
        }
    }
}

private fun String?.orDash(): String = if (this.isNullOrEmpty()) "—" else this
