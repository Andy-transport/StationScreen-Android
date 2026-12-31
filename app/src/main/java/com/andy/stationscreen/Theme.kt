package com.andy.stationscreen

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.abs

/// 旧版外观选项（v1.0.7 及之前的 跟随系统 / 深色 / 浅色）；仅用于迁移旧存档。
enum class AppearanceMode(val raw: String, val label: String, val footnote: String) {
    SYSTEM("system", "跟随系统", "跟随手机系统外观，自动切换浅色 / 深色主题。"),
    DARK("dark", "深色", "固定使用黑曜石 + 暖金深色主题。"),
    LIGHT("light", "浅色", "固定使用暖象牙白 + 铜金浅色主题。");

    companion object {
        fun from(raw: String?): AppearanceMode = entries.firstOrNull { it.raw == raw } ?: SYSTEM
    }
}

/// 主题配色（对齐网站「设置 · 主题配色」的 11 套）：
/// 跟随系统 / 彩色 / 新年红金 / 浅色 / 深色 / 随站（旧）/ 丰台金黄 / 冰城青蓝 / 铁路蓝 / 夜间暗红 / 京张绿。
enum class ThemeOption(val raw: String, val label: String, val accentHex: Long?, val footnote: String) {
    SYSTEM("system", "跟随系统", null, "按系统浅色 / 深色自动切换，暖金强调色（默认）。"),
    COLORFUL("colorful", "彩色", null, "随当前强调色相的高饱和柔和浅色底，强调色取站色（丰台金黄 / 冰城青蓝 / 其他车站固定取铁路蓝、夜间暗红、京张绿之一）。"),
    NEWYEAR("newyear", "新年红金", 0xFFD4A017, "独立节庆主题：深酒红暗纹底 + 鎏金细描边卡片 + 01 顶部金边新年祝福横幅（2027 · 新年快乐）；不随站色变化。"),
    LIGHT("light", "浅色", null, "固定暖象牙白 + 铜金浅色主题。"),
    DARK("dark", "深色", null, "固定黑曜石 + 暖金深色主题。"),
    STATION_OLD("station", "随站（旧）", null, "旧版深色站色：丰台金黄 / 冰城青蓝，其余车站按站 id 固定取铁路蓝 / 夜间暗红 / 京张绿之一。"),
    FENGTAI("fengtai", "丰台金黄", 0xFFD4A017, "固定强调色 丰台金黄 #D4A017（跟随系统浅 / 深底色）。"),
    HARBIN("harbin", "冰城青蓝", 0xFF38BDF8, "固定强调色 冰城青蓝 #38BDF8（跟随系统浅 / 深底色）。"),
    RAIL_BLUE("railblue", "铁路蓝", 0xFF2563EB, "固定强调色 铁路蓝 #2563EB（跟随系统浅 / 深底色）。"),
    NIGHT_RED("nightred", "夜间暗红", 0xFFB91C1C, "深色底 + 夜间暗红强调色 #B91C1C。"),
    JINGZHANG("jingzhang", "京张绿", 0xFF22C55E, "固定强调色 京张绿 #22C55E（跟随系统浅 / 深底色）。");

    /// 设置页色块预览色（系统主题用暖金示意）。
    val swatch: Color
        get() = when (this) {
            SYSTEM, LIGHT, DARK, STATION_OLD -> Color(0xFFD4A017)
            COLORFUL -> Color(0xFF8B5CF6)
            else -> Color(accentHex ?: 0xFFD4A017)
        }

    companion object {
        fun fromRaw(raw: String?): ThemeOption? = entries.firstOrNull { it.raw == raw }

        fun fromLegacy(raw: String?): ThemeOption = when (raw) {
            "dark" -> DARK
            "light" -> LIGHT
            else -> SYSTEM
        }
    }
}

/// 主题配色解析：根据主题、系统深浅、当前车站 id 生成完整 Palette。
object ThemePalettes {
    private const val FENGTAI_HEX = 0xFFD4A017
    private const val HARBIN_HEX = 0xFF38BDF8
    private const val RAIL_BLUE_HEX = 0xFF2563EB
    private const val NIGHT_RED_HEX = 0xFFB91C1C
    private const val JINGZHANG_HEX = 0xFF22C55E
    private const val GOLD_LIGHT_ON_DARK = 0xFFD8B36A
    private const val GOLD_ON_LIGHT = 0xFF9A7228

    fun blend(a: Color, b: Color, t: Float): Color {
        val u = t.coerceIn(0f, 1f)
        return Color(
            red = a.red + (b.red - a.red) * u,
            green = a.green + (b.green - a.green) * u,
            blue = a.blue + (b.blue - a.blue) * u,
            alpha = a.alpha + (b.alpha - a.alpha) * u
        )
    }

    private fun stationFixedHex(stationId: String): Long = when (stationId) {
        "fengtai" -> FENGTAI_HEX
        "harbin" -> HARBIN_HEX
        else -> when (abs(stationId.hashCode()) % 3) {
            0 -> RAIL_BLUE_HEX
            1 -> NIGHT_RED_HEX
            else -> JINGZHANG_HEX
        }
    }

    /// 当前车站对应的强调色（十六进制）。
    fun stationAccent(stationId: String): Long = stationFixedHex(stationId)

    fun resolve(theme: ThemeOption, systemDark: Boolean, stationId: String): Palette {
        return when (theme) {
            ThemeOption.SYSTEM -> if (systemDark) DarkPalette else LightPalette
            ThemeOption.LIGHT -> LightPalette
            ThemeOption.DARK -> DarkPalette
            ThemeOption.COLORFUL -> {
                val accent = Color(stationFixedHex(stationId))
                val white = Color.White
                val ink = Color(0xFF17191C)
                val base = LightPalette
                base.copy(
                    background = blend(accent, white, 0.86f),
                    panel = blend(accent, white, 0.955f),
                    panelRaised = blend(accent, white, 0.92f),
                    border = blend(accent, white, 0.62f),
                    borderStrong = accent.copy(alpha = 0.60f),
                    gold = blend(accent, ink, 0.18f),
                    goldSoft = blend(accent, ink, 0.42f),
                    textPrimary = ink,
                    textSecondary = blend(accent, ink, 0.66f),
                    textMuted = blend(accent, ink, 0.50f),
                    shadow = accent.copy(alpha = 0.10f),
                    glassSurface = white.copy(alpha = 0.22f),
                    fallbackGlass = white.copy(alpha = 0.72f)
                )
            }
            ThemeOption.NEWYEAR -> {
                // v1.0.14 新年红金：网页版 1:1 深酒红暗纹 + 鎏金细描边。
                // 背景实际由 Modifier.appBackground 绘制 #6B131B → #490A10 竖向渐变与极淡暖金菱形暗格纹；
                // background 字段保留同色系纯色作为兜底。
                val gold = Color(0xFFD8B165)
                DarkPalette.copy(
                    isNewYear = true,
                    background = Color(0xFF5A0F18),
                    panel = Color(0x995A111D),
                    panelRaised = Color(0xB3651522),
                    border = gold.copy(alpha = 0.34f),
                    borderStrong = gold.copy(alpha = 0.86f),
                    gold = Color(0xFFEAC57E),
                    goldSoft = Color(0xFFFFE2A8),
                    textPrimary = Color(0xFFFFF4DA),
                    textSecondary = Color(0xFFF0CFA0),
                    textMuted = Color(0xFFC89C74),
                    red = Color(0xFFFFA69A),
                    green = Color(0xFFA8E6B0),
                    blue = Color(0xFF9EC8F2),
                    cyan = Color(0xFF93DFE2),
                    gray = Color(0xFFCDAF9C),
                    shadow = Color.Black.copy(alpha = 0.30f),
                    glassSurface = Color(0xFF3A0710).copy(alpha = 0.18f),
                    fallbackGlass = Color(0xFF4A0A15).copy(alpha = 0.72f)
                )
            }
            ThemeOption.STATION_OLD -> darkWithAccent(Color(stationFixedHex(stationId)))
            ThemeOption.FENGTAI -> accentTheme(Color(0xFFD4A017), systemDark, lightRaw = Color(0xFFD4A017))
            ThemeOption.HARBIN -> accentTheme(Color(0xFF38BDF8), systemDark, lightRaw = Color(0xFF38BDF8))
            ThemeOption.RAIL_BLUE -> accentTheme(Color(0xFF2563EB), systemDark, lightRaw = Color(0xFF2563EB))
            ThemeOption.JINGZHANG -> accentTheme(Color(0xFF22C55E), systemDark, lightRaw = Color(0xFF22C55E))
            ThemeOption.NIGHT_RED -> darkWithAccent(Color(0xFFB91C1C)).copy(
                background = Color(0xFF120809),
                panel = Color(0xFF1C0D0E),
                panelRaised = Color(0xFF261214),
                glassSurface = Color(0xFF120809).copy(alpha = 0.12f),
                fallbackGlass = Color(0xFF1C0D0E).copy(alpha = 0.62f)
            )
        }
    }

    private fun accentTheme(accent: Color, systemDark: Boolean, lightRaw: Color): Palette =
        if (systemDark) darkWithAccent(accent) else lightWithAccent(lightRaw)

    private fun darkWithAccent(accent: Color): Palette = DarkPalette.copy(
        border = accent.copy(alpha = 0.22f),
        borderStrong = accent.copy(alpha = 0.52f),
        gold = accent,
        goldSoft = blend(accent, Color.White, 0.38f)
    )

    private fun lightWithAccent(accentRaw: Color): Palette {
        val legacy = accentRaw == Color(0xFFD4A017)
        return LightPalette.copy(
            border = accentRaw.copy(alpha = 0.28f),
            borderStrong = if (legacy) Color(0xFF9A7228).copy(alpha = 0.50f) else accentRaw.copy(alpha = 0.60f),
            gold = if (legacy) LightPalette.gold else blend(accentRaw, Color.Black, 0.30f),
            goldSoft = if (legacy) LightPalette.goldSoft else blend(accentRaw, Color.Black, 0.45f)
        )
    }

    /// 新年红金主题面板填充：柔和半透深红 / 暗金层次（普通主题用纯色 panel）。
    fun panelFill(p: Palette): Brush = if (p.isNewYear) Brush.linearGradient(
        colorStops = arrayOf(
            0f to Color(0x1BFFDA87),
            0.44f to Color(0x8C70141F),
            1f to Color(0xB83E0710)
        )
    ) else Brush.linearGradient(listOf(p.panel, p.panel))
}

/// 自适应双主题：
/// - 深色：黑曜石 + 暖金（#0B0D10 / #14171C / #D8B36A）。
/// - 浅色：暖象牙白 + 铜金（#F5F3EE / #FFFFFF / #9A7228）。
@Immutable
data class Palette(
    val isDark: Boolean,
    val background: Color,
    val panel: Color,
    val panelRaised: Color,
    val border: Color,
    val borderStrong: Color,
    val gold: Color,
    val goldSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val green: Color,
    val blue: Color,
    val cyan: Color,
    val gray: Color,
    val red: Color,
    val shadow: Color,
    /// 液态玻璃 / 磨砂表面底色。
    val glassSurface: Color,
    /// API 26–32 降级磨砂底色。
    val fallbackGlass: Color,
    /// 是否「新年红金」主题：启用深酒红渐变 + 暖金菱形暗格纹背景与鎏金细节。
    val isNewYear: Boolean = false
) {
    fun statusColor(key: String): Color = when (key) {
        "green" -> green
        "blue" -> blue
        "cyan" -> cyan
        "red" -> red
        "gold" -> gold
        else -> gray
    }
}

val DarkPalette = Palette(
    isDark = true,
    background = Color(0xFF0B0D10),
    panel = Color(0xFF14171C),
    panelRaised = Color(0xFF1A1E25),
    border = Color(0xFFD8B36A).copy(alpha = 0.20f),
    borderStrong = Color(0xFFD8B36A).copy(alpha = 0.48f),
    gold = Color(0xFFD8B36A),
    goldSoft = Color(0xFFE8CF99),
    textPrimary = Color(0xFFF1ECE1),
    textSecondary = Color(0xFFA3A9B1),
    textMuted = Color(0xFF71777F),
    green = Color(0xFF62C38A),
    blue = Color(0xFF6EA9E2),
    cyan = Color(0xFF5FC9D6),
    gray = Color(0xFF8C939C),
    red = Color(0xFFE07A6E),
    shadow = Color.Transparent,
    glassSurface = Color(0xFF0B0D10).copy(alpha = 0.14f),
    fallbackGlass = Color(0xFF14171C).copy(alpha = 0.64f)
)

val LightPalette = Palette(
    isDark = false,
    background = Color(0xFFF5F3EE),
    panel = Color(0xFFFFFFFF),
    panelRaised = Color(0xFFFAF8F2),
    border = Color(0xFFE4DED0),
    borderStrong = Color(0xFF9A7228).copy(alpha = 0.50f),
    gold = Color(0xFF9A7228),
    goldSoft = Color(0xFF7A5818),
    textPrimary = Color(0xFF17191C),
    textSecondary = Color(0xFF5C616B),
    textMuted = Color(0xFF808690),
    green = Color(0xFF1B7746),
    blue = Color(0xFF1D5FA3),
    cyan = Color(0xFF0D7482),
    gray = Color(0xFF646B76),
    red = Color(0xFFB03A2A),
    shadow = Color.Black.copy(alpha = 0.07f),
    glassSurface = Color.White.copy(alpha = 0.18f),
    fallbackGlass = Color.White.copy(alpha = 0.68f)
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }
