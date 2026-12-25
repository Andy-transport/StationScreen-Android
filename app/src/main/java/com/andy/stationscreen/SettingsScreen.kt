package com.andy.stationscreen

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

/// 设置 / 关于面板：外观（跟随系统 / 深色 / 浅色）、刷新间隔、服务器地址与免责声明。
@Composable
fun SettingsScreen(store: AppStore) {
    BackHandler { store.showSettings = false }
    val p = LocalPalette.current
    val backdrop = rememberLayerBackdrop()

    Box(
        Modifier
            .fillMaxSize()
            .layerBackdrop(backdrop)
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
                    backdrop = backdrop,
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
                        SectionTitle("关于本应用")
                        InfoRow("名称", "车站信息屏")
                        InfoRow("版本", "1.0.0 (1)")
                        InfoRow("包名", "com.andy.stationscreen")
                        InfoRow("最低系统", "Android 8.0 (API 26)")
                        InfoRow("液态玻璃", "Backdrop 2.0.2 · Android 13+ 真实 AGSL 折射，Android 8–12 磨砂 + 暖金描边降级")
                    }
                }

                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("数据与刷新")
                        InfoRow("自动刷新", "45 秒（与服务端缓存 TTL 一致）")
                        InfoRow("失败重试", "12 秒")
                        InfoRow("车站大屏", "每侧最多 40 条 · 每页 14 条 · 20 秒自动翻页")
                        InfoRow("检票 / 候车", "开点前 ≤15 分钟显示「检票」，>15 分钟显示「候车」（本地推断）")
                    }
                }

                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("服务器")
                        BasicText(
                            ApiClient.BASE_URL,
                            style = textStyle(p.gold, 13, FontWeight.Medium, mono = true)
                        )
                        InfoRow("接口", "/api/screen/trains · /api/stations")
                        InfoRow("车站目录", "${store.directory.count} 站 · ${store.directory.sourceName}")
                        InfoRow("明文 HTTP 例外", "仅对 39.106.52.177 开放 HTTP 明文")
                    }
                }

                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("免责声明")
                        BasicText(
                            "仅限个人侧载 · 非官方数据。车次来自 12306 微信小程序「车站大屏」接口的非官方代理，不是铁路官方授权实时数据；不提供正晚点与检票口，接口缺失字段显示「—」。车站大屏的上行 / 下行按车次号末位奇偶推断，检票 / 候车按计划开点本地推断，均仅供参考。",
                            style = textStyle(p.textSecondary, 12)
                        )
                    }
                }
            }
        }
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
