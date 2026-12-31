package com.andy.stationscreen

import androidx.activity.compose.BackHandler
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale

/// 设置页（现代分组卡片风）：主题配色（11 套）/ 字号与动效 / 广播与预警偏好 / 离线数据与缓存 / 各板块独立重置 / 关于与数据边界。
/// 底栏第 6 个 Tab「设置」内嵌显示（overlay = false）；其它页右上角齿轮以全屏浮层显示（overlay = true）。
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(store: AppStore, overlay: Boolean = true) {
    if (overlay) BackHandler { store.showSettings = false }
    val p = LocalPalette.current
    val context = LocalContext.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var resetTarget by remember { mutableStateOf<AppStore.Mode?>(null) }
    var legalDoc by remember { mutableStateOf<LegalDoc?>(null) }

    Box(
        Modifier
            .fillMaxSize()
            .appBackground(p)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (overlay) Modifier.statusBarsPadding() else Modifier)
        ) {
            // 头部
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (overlay) Modifier else Modifier.statusBarsPadding())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(
                        "CONFIGURATION · 设置",
                        style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 1.0f)
                    )
                    BasicText("设置", style = textStyle(p.textPrimary, 24, FontWeight.Bold))
                    BasicText("主题配色 · 字号与动效 · 广播与预警偏好 · 离线数据 · 重置", style = textStyle(p.textSecondary, 11))
                }
                if (overlay) {
                    GlassButton(
                        onClick = { store.showSettings = false },
                        tone = GlassTone.SELECTED
                    ) {
                        BasicText("完成", style = textStyle(p.goldSoft, 13, FontWeight.SemiBold))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 14.dp, bottom = if (overlay) 28.dp else BottomNavContentClearance + navBottom),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // ── 外观与配色 ─────────────────────────────────────────────
                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsGroupTitle("外观与配色", "APPEARANCE & THEME")
                        BasicText("主题配色", style = textStyle(p.textPrimary, 13, FontWeight.SemiBold))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (opt in ThemeOption.entries) {
                                ThemeChip(opt, selected = store.theme == opt) { store.updateTheme(opt) }
                            }
                        }
                        BasicText(
                            store.theme.footnote + " 所有主题只是界面配色，不改动车站数据，选中立即生效并保存到本机存档。",
                            style = textStyle(p.textSecondary, 11)
                        )
                        if (store.theme == ThemeOption.NEWYEAR) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    BasicText("顶部新年祝福条", style = textStyle(p.textPrimary, 12, FontWeight.Medium))
                                    BasicText("在新年红金主题下，01 车站信息顶部显示金边新年祝福横幅（2027 · 新年快乐 一路平安 · 万事顺遂）。", style = textStyle(p.textSecondary, 10))
                                }
                                GlassToggleSwitch(store.newYearBarEnabled) { store.updateNewYearBar(it) }
                            }
                        }

                        Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))

                        // 界面字号
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    BasicText("界面字号", style = textStyle(p.textPrimary, 13, FontWeight.Medium))
                                    BasicText("0.9–1.3× 全局文字缩放，适远距离查看大屏参考样式。", style = textStyle(p.textSecondary, 10))
                                }
                                BasicText(
                                    String.format(Locale.US, "%.2f×", store.fontScale),
                                    style = textStyle(p.gold, 13, FontWeight.Bold, mono = true)
                                )
                            }
                            GlassSlider(
                                value = store.fontScale,
                                min = 0.9f,
                                max = 1.3f,
                                onChange = { store.updateFontScale((it * 20f).toInt() / 20f) }
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                BasicText("0.9×", style = textStyle(p.textMuted, 9, mono = true))
                                BasicText("1.0×", style = textStyle(p.textMuted, 9, mono = true))
                                BasicText("1.3×", style = textStyle(p.textMuted, 9, mono = true))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                BasicText("减少动效", style = textStyle(p.textPrimary, 13, FontWeight.Medium))
                                BasicText("关闭翻页 / 滑动过渡等非必要动画；不影响片头开关，开屏片头改为 1.4 秒静帧。", style = textStyle(p.textSecondary, 10))
                            }
                            GlassToggleSwitch(store.reduceMotion) { store.updateReduceMotion(it) }
                        }

                        Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))

                        // 液态玻璃实时诊断状态行：明确告知当前是否启用 AGSL 实时折射 / 降级原因与恢复入口。
                        LiquidGlassStatusRow()
                    }
                }

                // ── 广播与预警偏好 ─────────────────────────────────────────
                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsGroupTitle("广播与预警偏好", "VOICE & ALERTS")
                        BasicText("默认发车提醒提示音", style = textStyle(p.textPrimary, 13, FontWeight.SemiBold))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val options = listOf("normal" to "正常", "chime" to "仅发车铃", "off" to "关闭")
                            for ((key, label) in options) {
                                val active = store.voiceChime == key
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) p.gold.copy(alpha = if (p.isDark) 0.22f else 0.14f) else p.panelRaised)
                                        .border(1.dp, if (active) p.gold.copy(alpha = 0.55f) else p.border, RoundedCornerShape(10.dp))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.RadioButton,
                                            onClick = { store.updateVoiceChime(key) }
                                        )
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    BasicText(label, style = textStyle(if (active) p.goldSoft else p.textSecondary, 11, FontWeight.SemiBold))
                                }
                            }
                        }
                        BasicText(
                            "发车提醒提示音偏好保存到本机（正常 = 开始 + 结束提醒音；仅发车铃 = 只在发车前播放提示音；关闭 = 不播放额外提示音）。该偏好仅本机记录，不影响 01 车站语音播报的合成与播放。",
                            style = textStyle(p.textSecondary, 10)
                        )
                        Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                BasicText("列车预警当前阈值", style = textStyle(p.textPrimary, 12, FontWeight.Medium))
                                BasicText(
                                    "${AlertRules.alertWarnText(store.alertWarnKm)} km · 后台监测：${if (store.alertMonitorOn) "运行中" else "已关闭"}",
                                    style = textStyle(p.textSecondary, 10)
                                )
                            }
                            GlassButton(
                                onClick = { store.requestTab(AppStore.Mode.ALERTS) },
                                tone = GlassTone.SELECTED
                            ) {
                                BasicText("前往 05 预警", style = textStyle(p.goldSoft, 11, FontWeight.SemiBold))
                            }
                        }
                        BasicText(
                            "后台预警监测依赖定位 + 通知权限与系统前台服务；常驻通知仅本地显示，不发送远程推送，不保证各品牌胶囊 / 灵动岛。",
                            style = textStyle(p.textMuted, 10)
                        )
                    }
                }

                // ── 离线数据与缓存 ─────────────────────────────────────────
                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsGroupTitle("离线数据与缓存", "OFFLINE DATA & CACHE")
                        val rail = store.railData
                        val geo = store.railGeo
                        OfflineDataRow(
                            name = "rail_data.js · 全国离线时刻",
                            state = when {
                                store.railLoading && rail == null -> "加载中…"
                                rail != null && store.railError.isNotEmpty() -> "已载入缓存（刷新失败：${store.railError}）"
                                rail != null -> if (rail.fromCache) "已载入本地缓存" else "已就绪（已刷新）"
                                store.railError.isNotEmpty() -> "加载失败：${store.railError}"
                                else -> "未加载"
                            },
                            detail = buildString {
                                append("版本 ${RailDataFormat.builtAtText(rail?.meta?.builtAt ?: "")} · ")
                                append("缓存 ${RailDataFormat.sizeText(store.railCacheBytes())}")
                                if (rail != null) append(" · ${rail.lines.size} 线路")
                                if (store.railLoading && store.railProgressBytes > 0L) {
                                    val total = store.railProgressTotal
                                    append(
                                        if (total > 0L) " · 下载 ${store.railProgressBytes * 100 / total}%" else " · 下载 ${RailDataFormat.sizeText(store.railProgressBytes)}"
                                    )
                                }
                            },
                            buttonLabel = if (store.railLoading) "刷新中…" else "刷新全国离线数据",
                            onRefresh = { store.railRefresh() }
                        )
                        Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
                        OfflineDataRow(
                            name = "rail_geo_data.js · OSM 近似站坐标",
                            state = when {
                                store.railGeoLoading && geo == null -> "加载中…"
                                geo != null && store.railGeoError.isNotEmpty() -> "已载入缓存（刷新失败：${store.railGeoError}）"
                                geo != null -> if (geo.fromCache) "已载入本地缓存" else "已就绪（已刷新）"
                                store.railGeoError.isNotEmpty() -> "加载失败：${store.railGeoError}"
                                else -> "未加载"
                            },
                            detail = buildString {
                                append("版本 ${RailDataFormat.builtAtText(geo?.builtAt ?: "")} · ")
                                append("缓存 ${RailDataFormat.sizeText(store.railGeoCacheBytes())}")
                                if (geo != null) append(" · ${geo.stations.size} 站 · 里程表 ${geo.lineDistances.size} 线")
                                if (store.railGeoLoading && store.railGeoProgressBytes > 0L) {
                                    val total = store.railGeoProgressTotal
                                    append(
                                        if (total > 0L) " · 下载 ${store.railGeoProgressBytes * 100 / total}%" else " · 下载 ${RailDataFormat.sizeText(store.railGeoProgressBytes)}"
                                    )
                                }
                            },
                            buttonLabel = if (store.railGeoLoading) "刷新中…" else "刷新站坐标",
                            onRefresh = { store.railGeoRefresh() }
                        )
                        BasicText(
                            "两份文件均运行时从服务器直拉并流式解析缓存到应用私有目录（不打包进 APK）；网络失败时保留旧缓存并提示，可随时手动刷新。",
                            style = textStyle(p.textMuted, 10)
                        )
                    }
                }

                // ── 各板块独立重置 ─────────────────────────────────────────
                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsGroupTitle("各板块独立重置", "RESET PER SECTION")
                        BasicText(
                            "每个板块各自独立重置，不影响其它板块，也不会清除主题 / 字号 / 提示音偏好；定位坐标只存在内存，重置预警即连同后台监测一起清除。",
                            style = textStyle(p.textSecondary, 10)
                        )
                        ResetRow("车站信息", "清空搜索与筛选并立即刷新当前车站") { resetTarget = AppStore.Mode.INFO }
                        ResetRow("车站大屏", "恢复上行分栏并从当前页重新计时") { resetTarget = AppStore.Mode.BOARD }
                        ResetRow("运行时刻", "回到默认线路（京沪高速线）、清除模拟晚点与缩放") { resetTarget = AppStore.Mode.TIMETABLE }
                        ResetRow("列车位置", "回到默认演示车站 / 线路 / 时刻与线路示意底图") { resetTarget = AppStore.Mode.POSITION }
                        ResetRow("列车预警", "阈值恢复 5 km、清除定位与后台监测、清空预警结果") { resetTarget = AppStore.Mode.ALERTS }
                    }
                }

                // ── 关于知轨与数据边界 ─────────────────────────────────────────
                Panel {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsGroupTitle("关于知轨与数据边界", "ABOUT ZHIGUI & DATA BOUNDARIES")
                        InfoRow("应用", "知轨")
                        InfoRow("版本", "1.0.14 (15)")
                        InfoRow("包名", "com.andy.stationscreen")
                        InfoRow("最低系统", "Android 8.0 (API 26) · 纯原生 Kotlin + Compose，无内嵌浏览器内核")
                        InfoRow("时刻数据", "路路通离线包 rail_data.js（非官方、非实时，无开行日期校验）")
                        InfoRow("站坐标", "OSM 公开近似数据 @railroute-ts/china（ODbL-1.0）· 缺站按线路站序估算补全")
                        InfoRow("卫星底图", "Esri World Imagery（需联网）· Tiles © Esri — Source: Esri, Vantor, Earthstar Geographics, and the GIS User Community")
                        InfoRow("液态玻璃", "Backdrop 2.0.2 · 底部导航栏 Android 13+ 单层 AGSL 折射；其余控件磨砂 + 描边")
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                                .height(1.dp)
                                .background(p.border)
                        )
                        LegalEntryRow(
                            title = "隐私政策",
                            detail = "定位信息 · 本地存储 · 网络请求 · 权限与撤回",
                            onClick = { legalDoc = LegalDoc.PRIVACY }
                        )
                        LegalEntryRow(
                            title = "法律声明与许可证明",
                            detail = "版权归属 · 非官方声明 · 数据免责 · 开源署名",
                            onClick = { legalDoc = LegalDoc.LEGAL }
                        )
                        BasicText(
                            "数据边界：车次与时刻来自离线包与公开近似坐标，全部为本地估算与推演，不是实时列车位置、不是官方调度范围、不代表当日实际开行；不提供正晚点、余票、检票口与机车配属，缺失字段显示「—」。本应用仅限个人侧载。",
                            style = textStyle(p.textSecondary, 11)
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                                .height(1.dp)
                                .background(p.border)
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            BasicText(
                                "知轨 版权所有",
                                style = textStyle(p.textPrimary, 12, FontWeight.SemiBold, textAlign = TextAlign.Center),
                                modifier = Modifier.fillMaxWidth()
                            )
                            BasicText(
                                "Copyright © 2026-2027 RailMind. All rights reserved.",
                                style = textStyle(p.textMuted, 10, textAlign = TextAlign.Center),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }

    // 二次确认弹窗
    val target = resetTarget
    if (target != null) {
        ResetConfirmDialog(
            title = sectionLabel(target),
            onDismiss = { resetTarget = null },
            onConfirm = {
                store.resetSection(target)
                resetTarget = null
            }
        )
    }

    // 隐私政策 / 法律声明与许可证明（纯原生全屏详情弹窗，不采样 Backdrop）
    legalDoc?.let { doc ->
        LegalDocDialog(doc = doc, onDismiss = { legalDoc = null })
    }
}

/// 「液态玻璃状态」实时诊断行：明确显示当前是否启用 AGSL 实时折射，以及降级原因与恢复入口。
@Composable
private fun LiquidGlassStatusRow() {
    val p = LocalPalette.current
    val context = LocalContext.current
    var restored by remember { mutableStateOf(CrashGuard.safeModeCleared) }
    val api = Build.VERSION.SDK_INT
    val supported = isLiquidGlassSupported()
    val safeMode = CrashGuard.safeMode && !restored
    val statusText: String
    val detail: String
    val statusColor: Color
    when {
        !supported -> {
            statusText = "已降级（系统低于 Android 13，不支持 AGSL 折射）"
            detail = "当前 Android ${Build.VERSION.RELEASE}（API $api）· 底栏退回半透明磨砂材质，系统升级到 Android 13 及以上即可启用实时折射。"
            statusColor = p.gold
        }
        safeMode -> {
            statusText = "已降级（安全模式已关闭采样 · 点此恢复）"
            detail = "上次运行发生过崩溃，本次启动自动关闭了 Backdrop 实时采样；点右侧「恢复」清除安全模式标志，重启 App 后生效。"
            statusColor = p.red
        }
        restored -> {
            statusText = "安全模式标志已清除 · 重启 App 后生效"
            detail = "本次运行仍保持降级材质；重新打开 App 后底部导航栏恢复 AGSL 实时折射。"
            statusColor = p.gold
        }
        else -> {
            statusText = "已启用（AGSL 实时折射 · Android API $api）"
            detail = "底栏实时采样背景层：vibrancy + blur 4dp + lens 12/16dp；选中胶囊为半透明轻染色单边高光，不重复采样。"
            statusColor = p.green
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText("液态玻璃状态", style = textStyle(p.textPrimary, 13, FontWeight.Medium))
            BasicText(statusText, style = textStyle(statusColor, 11, FontWeight.SemiBold))
            BasicText(detail, style = textStyle(p.textSecondary, 10))
        }
        if (safeMode) {
            GlassButton(
                onClick = {
                    CrashGuard.clearSafeMode(context)
                    restored = true
                },
                tone = GlassTone.SELECTED
            ) {
                BasicText("恢复", style = textStyle(p.goldSoft, 11, FontWeight.SemiBold))
            }
        }
    }
}

private enum class LegalDoc(val title: String, val kicker: String) {
    PRIVACY("隐私政策", "PRIVACY POLICY"),
    LEGAL("法律声明与许可证明", "LEGAL NOTICE & LICENSES");
}

/// 可点击的文档入口行（磨砂卡片 + 右侧箭头）。
@Composable
private fun LegalEntryRow(title: String, detail: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.panelRaised)
            .border(1.dp, p.border, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            BasicText(title, style = textStyle(p.textPrimary, 12, FontWeight.SemiBold))
            BasicText(detail, style = textStyle(p.textSecondary, 10))
        }
        GlyphIcon(Glyph.ARROW_RIGHT, p.gold, 14.dp)
    }
}

/// 全屏原生详情弹窗：纯 BasicText + 磨砂面板，随深浅与 11 套主题自适应，零内嵌浏览器、不采样 Backdrop。
@Composable
private fun LegalDocDialog(doc: LegalDoc, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .appBackground(p)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // 头部
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(
                            doc.kicker,
                            style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 1.0f)
                        )
                        BasicText(doc.title, style = textStyle(p.textPrimary, 22, FontWeight.Bold))
                        BasicText(
                            "知轨（RailMind） · 更新日期 2026-12-31",
                            style = textStyle(p.textSecondary, 11)
                        )
                    }
                    GlassButton(onClick = onDismiss, tone = GlassTone.SELECTED) {
                        BasicText("关闭", style = textStyle(p.goldSoft, 13, FontWeight.SemiBold))
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(top = 14.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (doc) {
                        LegalDoc.PRIVACY -> PrivacyPolicyBody()
                        LegalDoc.LEGAL -> LegalNoticeBody()
                    }
                }
            }
        }
    }
}

@Composable
private fun LegalSection(title: String, kicker: String, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(kicker, style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.9f))
            BasicText(title, style = textStyle(p.textPrimary, 15, FontWeight.Bold))
            content()
        }
    }
}

@Composable
private fun LegalParagraph(text: String, color: Color? = null) {
    val p = LocalPalette.current
    BasicText(
        text,
        style = textStyle(color ?: p.textPrimary, 12).copy(lineHeight = 19.sp),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun LegalBullet(text: String, strong: Boolean = false) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        BasicText("•", style = textStyle(p.gold, 12, FontWeight.Bold).copy(lineHeight = 19.sp))
        BasicText(
            text,
            style = textStyle(if (strong) p.textPrimary else p.textSecondary, 12).copy(lineHeight = 19.sp),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun LegalCentered(text: String, size: Int, weight: FontWeight = FontWeight.Normal, color: Color) {
    BasicText(
        text,
        style = textStyle(color, size, weight, textAlign = TextAlign.Center).copy(lineHeight = (size + 6).sp),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun PrivacyPolicyBody() {
    val p = LocalPalette.current
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText("PRIVACY POLICY · 隐私政策", style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.9f))
            LegalParagraph(
                "本隐私政策说明「知轨（RailMind）」（以下简称「本应用」）如何处理你的信息。本应用为独立个人开发工具，无需注册或登录，不接入第三方广告或追踪 SDK，不进行云端用户画像。"
            )
            InfoRow("应用名称", "知轨（RailMind）")
            InfoRow("更新日期", "2026-12-31")
        }
    }

    LegalSection("定位信息", "LOCATION") {
        LegalBullet("仅在用户主动点击「获取软件定位」或开启「后台预警监测」时，才通过系统 LocationManager 获取设备定位。")
        LegalBullet("定位信息仅在本机内存中用于离线 haversine 距离估算，绝不上传至任何服务器，也不写入任何持久化存储。", strong = true)
        LegalBullet("离开 05 列车预警页面或点击「清除定位」后，定位坐标立即清空；开启后台预警监测时，仅在前台服务运行期间于内存中持有，关闭监测即随之释放。")
        LegalBullet("本应用不申请后台定位权限（ACCESS_BACKGROUND_LOCATION），也不依赖 Google Play Services 定位。")
    }

    LegalSection("本地存储", "LOCAL STORAGE") {
        LegalBullet("仅在 SharedPreferences 中保存本机偏好：主题配色、界面字号、减少动效、发车提醒提示音偏好、预警阈值，以及选定的线路 / 车次与当前车站等使用状态。")
        LegalBullet("在应用私有目录 filesDir 缓存离线时刻包（rail_data.js）与站坐标包（rail_geo_data.js），可在设置页「离线数据与缓存」随时刷新或重置。")
        LegalBullet("不保存定位坐标，不建立账户、通讯录或身份档案。")
    }

    LegalSection("网络请求", "NETWORK REQUESTS") {
        LegalBullet("仅向后端服务请求车站信息、车站大屏、车站语音合成与离线数据包。")
        LegalBullet("在 05 列车预警的卫星图中，向 Esri World Imagery 公开影像服务请求卫星底图瓦片。")
        LegalBullet("除上述请求外，不向任何第三方分析、广告或追踪服务传输数据。")
    }

    LegalSection("权限与撤回", "PERMISSIONS & WITHDRAWAL") {
        LegalBullet("定位权限（ACCESS_COARSE_LOCATION / ACCESS_FINE_LOCATION）与通知权限（POST_NOTIFICATIONS）均为可选，仅用于 05 列车预警及后台预警监测。")
        LegalBullet("用户可随时在系统设置中撤回定位与通知权限；撤回后不影响 01 车站信息、02 车站大屏、03 运行时刻、04 列车位置的正常使用。", strong = true)
        LegalBullet("后台预警监测默认关闭，可在 05 列车预警或设置页随时关闭。")
    }

    LegalSection("其他说明", "GENERAL") {
        LegalBullet("本应用不收集可识别个人身份的信息。本政策随版本更新调整，最新内容及更新日期以本页面为准。")
    }
}

@Composable
private fun LegalNoticeBody() {
    val p = LocalPalette.current
    LegalSection("版权归属", "COPYRIGHT") {
        LegalCentered("知轨 版权所有", 14, FontWeight.Bold, p.textPrimary)
        LegalCentered("Copyright © 2026-2027 RailMind. All rights reserved.", 11, FontWeight.Normal, p.textMuted)
    }

    LegalSection("非官方声明", "NON-OFFICIAL STATEMENT") {
        LegalBullet("本应用为独立个人开发工具，与国铁集团、12306、各铁路局集团公司或任何官方机构无隶属、合作或授权关系。", strong = true)
        LegalBullet("应用内展示的站名、车次与时刻数据来自公开或第三方渠道，不代表任何官方机构立场。")
    }

    LegalSection("数据与估算免责", "DATA & ESTIMATION DISCLAIMER") {
        LegalBullet("时刻、站序、列车位置、速度、里程与预警均为基于离线计划数据的估算与推演，非实时、非官方，不作为出行安排或安全的唯一依据。", strong = true)
        LegalBullet("检票、正晚点与发车信息请以车站现场及官方公告为准。")
    }

    LegalSection("开源与数据署名", "OPEN SOURCE & DATA ATTRIBUTION") {
        LegalBullet("OpenStreetMap · @railroute-ts/china：近似站坐标来自 OpenStreetMap 公开数据（ODbL-1.0 许可）。")
        LegalBullet("Esri World Imagery：卫星底图 © Esri — Source: Esri, Vantor, Earthstar Geographics, and the GIS User Community。")
        LegalBullet("第三方离线时刻数据：车次时刻来自路路通离线数据包（非官方），版权归原权利人所有，仅供个人学习与参考；本应用不对其准确性、完整性与时效性作任何保证。")
        LegalBullet("Backdrop 2.0.2（io.github.kyant0:backdrop）：Apache License 2.0。")
    }

    LegalSection("其他", "NOTE") {
        LegalBullet("本应用仅限个人侧载。使用本应用即表示你已阅读并理解以上声明。")
    }
}

private fun sectionLabel(mode: AppStore.Mode): String = when (mode) {
    AppStore.Mode.INFO -> "车站信息"
    AppStore.Mode.BOARD -> "车站大屏"
    AppStore.Mode.TIMETABLE -> "运行时刻"
    AppStore.Mode.POSITION -> "列车位置"
    AppStore.Mode.ALERTS -> "列车预警"
    AppStore.Mode.SETTINGS -> "设置"
}

private fun sectionResetDetail(mode: AppStore.Mode): String = when (mode) {
    AppStore.Mode.INFO -> "将清空搜索词与筛选条件（全部 / 隐藏已发已到），并立即刷新当前车站车次。"
    AppStore.Mode.BOARD -> "将大屏分栏恢复为上行，并从当前时刻重新开始 20 秒自动翻页计时。"
    AppStore.Mode.TIMETABLE -> "将回到默认线路（京沪高速线），清除模拟晚点、选中车次与缩放 / 跟随状态。"
    AppStore.Mode.POSITION -> "将回到默认演示车站、线路、演示时钟与「线路示意」底图，清除模拟晚点。"
    AppStore.Mode.ALERTS -> "将预警阈值恢复为 5 km，清除内存中的定位坐标、预警结果与后台监测（不保存任何坐标）。"
    AppStore.Mode.SETTINGS -> ""
}

@Composable
private fun ResetConfirmDialog(title: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(p.panel)
                .border(1.dp, p.borderStrong, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BasicText("重置「$title」？", style = textStyle(p.textPrimary, 17, FontWeight.Bold))
            val target = AppStore.Mode.entries.firstOrNull { sectionLabel(it) == title }
            BasicText(
                target?.let { sectionResetDetail(it) } ?: "",
                style = textStyle(p.textSecondary, 12)
            )
            BasicText("此操作只影响该板块，其它板块与主题偏好保持不变。", style = textStyle(p.textMuted, 10))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                GlassButton(onClick = onDismiss) {
                    BasicText("取消", style = textStyle(p.textSecondary, 12, FontWeight.SemiBold))
                }
                GlassButton(onClick = onConfirm, tone = GlassTone.SELECTED) {
                    BasicText("确认重置", style = textStyle(p.goldSoft, 12, FontWeight.SemiBold))
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupTitle(title: String, kicker: String) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BasicText(kicker, style = textStyle(p.gold, 10, FontWeight.SemiBold, mono = true, letterSpacing = 0.9f))
        BasicText(title, style = textStyle(p.textPrimary, 16, FontWeight.Bold))
    }
}

@Composable
private fun ThemeChip(opt: ThemeOption, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) p.gold.copy(alpha = if (p.isDark) 0.24f else 0.16f) else p.panelRaised)
            .border(1.dp, if (selected) p.gold.copy(alpha = 0.65f) else p.border, shape)
            .clickable(interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Canvas(Modifier.size(12.dp)) {
            drawCircle(opt.swatch, radius = size.minDimension / 2f)
            drawCircle(Color.White.copy(alpha = 0.5f), radius = size.minDimension / 2f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
        BasicText(opt.label, style = textStyle(if (selected) p.goldSoft else p.textSecondary, 11, FontWeight.SemiBold))
        if (selected) {
            GlyphIcon(Glyph.CHECK, p.goldSoft, 11.dp, strokeWidth = 1.8.dp)
        }
    }
}

@Composable
private fun OfflineDataRow(name: String, state: String, detail: String, buttonLabel: String, onRefresh: () -> Unit) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(name, style = textStyle(p.textPrimary, 12, FontWeight.SemiBold))
        BasicText(state, style = textStyle(p.goldSoft, 11, FontWeight.Medium))
        BasicText(detail, style = textStyle(p.textSecondary, 10, mono = false))
        GlassButton(onClick = onRefresh, tone = GlassTone.SELECTED) {
            GlyphIcon(Glyph.REFRESH, p.goldSoft, 12.dp)
            BasicText(buttonLabel, style = textStyle(p.goldSoft, 11, FontWeight.SemiBold))
        }
    }
}

@Composable
private fun ResetRow(title: String, detail: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(p.panelRaised)
            .border(1.dp, p.border, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            BasicText(title, style = textStyle(p.textPrimary, 12, FontWeight.SemiBold))
            BasicText(detail, style = textStyle(p.textSecondary, 10))
        }
        GlassButton(onClick = onClick) {
            BasicText("重置", style = textStyle(p.demoOrange(), 11, FontWeight.SemiBold))
        }
    }
}

/// 简易磨砂滑轨（不依赖 Material）。
@Composable
private fun GlassSlider(value: Float, min: Float, max: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var widthPx by remember { mutableStateOf(1f) }
    fun apply(x: Float) {
        val f = (x / widthPx).coerceIn(0f, 1f)
        onChange(min + (max - min) * f)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(min, max, widthPx) {
                detectTapGestures { off -> apply(off.x) }
            }
            .pointerInput(min, max, widthPx) {
                detectDragGestures { change, _ ->
                    change.consume()
                    apply(change.position.x)
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val trackH = 4.dp.toPx()
            drawRoundRect(p.border, Offset(0f, cy - trackH / 2f), Size(size.width, trackH), CornerRadius(trackH))
            val f = ((value - min) / (max - min)).coerceIn(0f, 1f)
            drawRoundRect(p.gold, Offset(0f, cy - trackH / 2f), Size(size.width * f, trackH), CornerRadius(trackH))
            val cx = (size.width * f).coerceIn(9.dp.toPx(), size.width - 9.dp.toPx())
            drawCircle(p.goldSoft, radius = 9.dp.toPx(), center = Offset(cx, cy))
            drawCircle(p.panel, radius = 4.dp.toPx(), center = Offset(cx, cy))
        }
    }
}
