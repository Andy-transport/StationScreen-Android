package com.andy.stationscreen

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/// 显示外观选项：默认跟随系统（浅色 / 深色自动切换）。
enum class AppearanceMode(val raw: String, val label: String, val footnote: String) {
    SYSTEM("system", "跟随系统", "跟随手机系统外观，自动切换浅色 / 深色主题。"),
    DARK("dark", "深色", "固定使用黑曜石 + 暖金深色主题。"),
    LIGHT("light", "浅色", "固定使用暖象牙白 + 铜金浅色主题。");

    companion object {
        fun from(raw: String?): AppearanceMode = entries.firstOrNull { it.raw == raw } ?: SYSTEM
    }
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
    val fallbackGlass: Color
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
    glassSurface = Color(0xFF0B0D10).copy(alpha = 0.42f),
    fallbackGlass = Color(0xFF14171C).copy(alpha = 0.88f)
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
    glassSurface = Color.White.copy(alpha = 0.48f),
    fallbackGlass = Color.White.copy(alpha = 0.86f)
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }
