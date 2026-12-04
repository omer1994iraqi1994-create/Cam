package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.preferences.ThemeMode

@Immutable
data class SmartCamGlassColors(
    val isDark: Boolean,
    val backdropTop: Color,
    val backdropBottom: Color,
    val ambientGlow: Color,
    val glassFillStart: Color,
    val glassFillEnd: Color,
    val glassBorderTop: Color,
    val glassBorderBottom: Color,
    val navBarSurface: Color,
    val online: Color,
    val offline: Color,
    val warning: Color,
    val recording: Color,
    val info: Color,
    val vpn: Color
)

private val DarkGlassColors = SmartCamGlassColors(
    isDark = true,
    backdropTop = Color(0xFF071326),
    backdropBottom = ObsidianDeep,
    ambientGlow = Color(0x332563EB),
    glassFillStart = Color(0xCC13223D),
    glassFillEnd = Color(0xB30A1324),
    glassBorderTop = Color(0x5260A5FA),
    glassBorderBottom = Color(0x18FFFFFF),
    navBarSurface = Color(0xEA081020),
    online = StatusOnlineGreen,
    offline = StatusOfflineRed,
    warning = StatusWarningAmber,
    recording = StatusRecordingRed,
    info = StatusInfoCyan,
    vpn = StatusVpnEmerald
)

private val LightGlassColors = SmartCamGlassColors(
    isDark = false,
    backdropTop = Color(0xFFDCE8FA),
    backdropBottom = SlateLightBg,
    ambientGlow = Color(0x221D4ED8),
    glassFillStart = Color(0xF0FFFFFF),
    glassFillEnd = Color(0xDDF3F7FD),
    glassBorderTop = Color(0x552563EB),
    glassBorderBottom = Color(0x1F0F172A),
    navBarSurface = Color(0xF5FFFFFF),
    online = Color(0xFF15803D),
    offline = Color(0xFFDC2626),
    warning = Color(0xFFD97706),
    recording = Color(0xFFE11D48),
    info = Color(0xFF0284C7),
    vpn = Color(0xFF059669)
)

val LocalSmartCamGlass = staticCompositionLocalOf { DarkGlassColors }

private val DarkColorScheme = darkColorScheme(
    primary = CobaltPrimary,
    onPrimary = Color.White,
    primaryContainer = CobaltContainerDark,
    onPrimaryContainer = CobaltBright,
    secondary = ElectricCyan,
    onSecondary = ObsidianDeep,
    secondaryContainer = CyanContainerDark,
    onSecondaryContainer = ElectricCyan,
    tertiary = IndigoAccent,
    onTertiary = Color.White,
    background = ObsidianDeep,
    onBackground = TextIcePrimary,
    surface = ObsidianBase,
    onSurface = TextIcePrimary,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = TextIceSecondary,
    surfaceContainerLowest = ObsidianDeep,
    surfaceContainerLow = ObsidianBase,
    surfaceContainer = ObsidianElevated,
    surfaceContainerHigh = ObsidianCard,
    surfaceContainerHighest = ObsidianSurfaceHigh,
    outline = BorderGlassDark,
    outlineVariant = BorderSubtleDark,
    error = StatusOfflineRed,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = SapphirePrimary,
    onPrimary = Color.White,
    primaryContainer = SapphireContainerLight,
    onPrimaryContainer = SapphirePrimary,
    secondary = OceanSecondary,
    onSecondary = Color.White,
    secondaryContainer = OceanContainerLight,
    onSecondaryContainer = OceanSecondary,
    tertiary = Color(0xFF4F46E5),
    onTertiary = Color.White,
    background = SlateLightBg,
    onBackground = TextInkPrimary,
    surface = SlateLightSurface,
    onSurface = TextInkPrimary,
    surfaceVariant = SlateLightHigh,
    onSurfaceVariant = TextInkSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = SlateLightSurface,
    surfaceContainer = SlateLightCard,
    surfaceContainerHigh = SlateLightHigh,
    outline = BorderGlassLight,
    outlineVariant = Color(0x260F172A),
    error = Color(0xFFDC2626),
    onError = Color.White
)

val SmartCamShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun SmartCamProTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = if (useDark) DarkColorScheme else LightColorScheme
    val glass = if (useDark) DarkGlassColors else LightGlassColors

    CompositionLocalProvider(LocalSmartCamGlass provides glass) {
        MaterialTheme(
            colorScheme = colors,
            typography = SmartCamTypography,
            shapes = SmartCamShapes,
            content = content
        )
    }
}
