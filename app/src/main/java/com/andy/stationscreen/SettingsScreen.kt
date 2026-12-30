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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/// 设置 / 关于面板：外观（跟随系统 / 深色 / 浅色）、刷新间隔、服务器地址与免责声明。
@Composable
fun SettingsScreen(store: AppStore) {
    BackHandler { store.showSettings = false }
    val p = LocalPalette.current

    Box(
        Modifier
            .fillMaxSize()
            .background(p.background)
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText(
                    "设置与关于",
                    style = textStyle(p.textPrimary, 18, FontWeight.Bold),
                    modifier = Modifier.weight(1f)
                )
                GlassButton(
                    onClick = { store.showSettings = false },
                    tone = GlassTone.SELECTED
                ) {
                    BasicText("完成", style = textStyle(p.goldSoft, 13, FontWeight.SemiBold))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("外观")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (mode in AppearanceMode.entries) {
                                SegmentButton(
                                    label = mode.label,
                                    selected = store.appearance == mode,
                                    onClick = { store.updateAppearance(mode) }
                                )
                            }
                        }
                        BasicText(store.appearance.footnote, style = textStyle(p.textSecondary, 12))
                    }
                }

                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("启动动画")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                BasicText(
                                    "启动动画（550W 片头）",
                                    style = textStyle(p.textPrimary, 13, FontWeight.Medium)
                                )
                                BasicText(
                                    "冷启动时播放一次「550W 站务推演」片头（约 3.6 秒）；播放期间后台同步加载车站与车次。关闭后直接进入主界面。",
                                    style = textStyle(p.textSecondary, 11)
                                )
                            }
                            ToggleSwitch(
                                checked = store.introEnabled,
                                onCheckedChange = { store.updateIntroEnabled(it) }
                            )
                        }
                    }
                }

                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("关于本应用")
                        InfoRow("名称", "车站信息屏")
                        InfoRow("版本", "1.0.7 (8)")
                        InfoRow("包名", "com.andy.stationscreen")
                        InfoRow("最低系统", "Android 8.0 (API 26)")
                        InfoRow("液态玻璃", "Backdrop 2.0.2 · 底部导航栏在 Android 13+ 使用真实 AGSL 折射；其余控件与 Android 8–12 使用磨砂 + 暖金描边")
                    }
                }

                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("车站语音播报")
                        InfoRow("播报时刻", "检票：开点前 20 分 · 催促：开点前 10 分 · 停止检票：开点前 5 分 · 到站：终到按计划到点，过路车提前 10 分预告（本地推算）")
                        InfoRow("自动播报", "开关持久化保存；仅在 01 车站信息页面按北京时间触发，同一事件只播一次，到点后最多追赶 90 秒")
                        InfoRow("试听", "点击 01 车站信息任意车次行打开「次播报试听」，可试听 检票 / 到站 / 催促 / 停止检票 4 个场景")
                        InfoRow("音频来源", "云端 POST /api/announcements/synthesize 实时合成 WAV，Android 原生 MediaPlayer（CONTENT_TYPE_SPEECH / USAGE_MEDIA）播放，不内置音频包；支持停止 / 取消上一条，防并发串音")
                        BasicText(
                            "本地推算 · 非官方：播报时刻仅按计划时刻与北京时间推断，不代表实际检票、广播或正晚点；音频由用户提供的易程新版素材片段拼接，停检尾句来自旧版 RailwayBroadcast 真实录音（不 TTS、不克隆、不拼接单字）。素材缺站名 / 车型录音时对应内容不可合成。",
                            style = textStyle(p.textSecondary, 11)
                        )
                    }
                }

                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("数据与刷新")
                        InfoRow("自动刷新", "45 秒（与服务端缓存 TTL 一致）")
                        InfoRow("失败重试", "12 秒")
                        InfoRow("车站大屏", "每侧最多 40 条 · 每页 14 条 · 20 秒自动翻页")
                        InfoRow("检票 / 候车", "开点前 ≤15 分钟显示「检票」，>15 分钟显示「候车」（本地推断）")
                        InfoRow("03 运行时刻", "全国铁路运行图（路路通离线包 rail_data.js，原生 HTTP 下载并缓存至应用私有目录，可手动刷新；失败时回退本地演示）；虚拟时钟独立推演")
                        InfoRow("卫星底图", "Esri World Imagery（需联网）· 站点为近似演示坐标 · 非真实定位")
                    }
                }

                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("服务器")
                        BasicText(
                            ApiClient.BASE_URL,
                            style = textStyle(p.gold, 13, FontWeight.Medium, mono = true)
                        )
                        InfoRow("接口", "/api/screen/trains · /api/stations · /api/announcements/synthesize · /site/rail_data.js")
                        InfoRow("车站目录", "${store.directory.count} 站 · ${store.directory.sourceName}")
                        InfoRow("明文 HTTP 例外", "仅对 39.106.52.177 开放 HTTP 明文")
                    }
                }

                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("免责声明")
                        BasicText(
                            "仅限个人侧载 · 非官方数据。车次来自 12306 微信小程序「车站大屏」接口的非官方代理，不是铁路官方授权实时数据；不提供正晚点与检票口，接口缺失字段显示「—」。车站大屏的上行 / 下行按车次号末位奇偶推断，检票 / 候车按计划开点本地推断，均仅供参考。\n\n“03 运行时刻”自 v1.0.7 起展示全国铁路运行图：线路、站序、公里数与车次停站时刻来自路路通离线包（非官方、非实时），站序与时刻由该离线包推导，不含正晚点、余票、检票口；运行状态、在途圆点与「模拟晚点」都是本地按时刻表的推算，不是实时列车位置，也不与大屏真实车次联动。离线包不可用时回退到本地演示推演（演示时刻表 + 虚拟时钟）。“04 列车位置”仍为本地演示推演，不代表真实列车位置。卫星底图仅更换背景：影像瓦片来自 Esri World Imagery，站点经纬度是近似演示坐标，连线是站点间直线示意，不代表实际铁路走向，列车标记仍是本地推演、非真实列车定位。影像署名：Tiles © Esri — Source: Esri, Vantor, Earthstar Geographics, and the GIS User Community。",
                            style = textStyle(p.textSecondary, 12)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val thumbOffset by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "introToggle"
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

@Composable
private fun RowScope.SegmentButton(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .weight(1f)
            .height(36.dp)
            .clip(shape)
            .background(if (selected) p.gold.copy(alpha = if (p.isDark) 0.22f else 0.14f) else Color.Transparent)
            .border(1.dp, if (selected) p.gold.copy(alpha = 0.55f) else p.border, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            label,
            style = textStyle(if (selected) p.goldSoft else p.textSecondary, 12, FontWeight.SemiBold)
        )
    }
}
