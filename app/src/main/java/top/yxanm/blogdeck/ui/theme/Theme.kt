package top.yxanm.blogdeck.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = DeckBlue,
    onPrimary = Color.White,
    primaryContainer = DeckBlueContainer,
    onPrimaryContainer = DeckBlue,
    secondary = DeckTextSecondary,
    onSecondary = Color.White,
    background = DeckBgBottom,
    onBackground = DeckTextPrimary,
    surface = DeckSurface,
    onSurface = DeckTextPrimary,
    surfaceVariant = DeckSurfaceVariant,
    onSurfaceVariant = DeckTextSecondary,
    outline = DeckOutline,
    outlineVariant = DeckOutline,
    error = DeckRed,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = DeckBlueDark,
    onPrimary = Color(0xFF0A1A2E),
    primaryContainer = DeckBlueContainerDark,
    onPrimaryContainer = DeckBlueDark,
    secondary = DeckTextSecondaryDark,
    onSecondary = Color(0xFF0A1A2E),
    background = DeckBgBottomDark,
    onBackground = DeckTextPrimaryDark,
    surface = DeckSurfaceDark,
    onSurface = DeckTextPrimaryDark,
    surfaceVariant = DeckSurfaceVariantDark,
    onSurfaceVariant = DeckTextSecondaryDark,
    outline = DeckOutlineDark,
    outlineVariant = DeckOutlineDark,
    error = DeckRedDark,
    onError = Color(0xFF2A0F0D)
)

/**
 * Material 配色之外的语义 token：渐变背景、次要文字、状态色。
 * 通过 CompositionLocal 下发，避免每个页面自己判断明暗。
 */
@Immutable
data class DeckExtraColors(
    val gradientTop: Color,
    val gradientBottom: Color,
    val textSecondary: Color,
    val divider: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val accentSoft: Color,
    /** 状态条底色：成功/失败的浅色背景，用于构建结果这类需要整块提示的地方 */
    val successSoft: Color,
    val dangerSoft: Color
)

private val LightExtra = DeckExtraColors(
    gradientTop = DeckBgTop,
    gradientBottom = DeckBgBottom,
    textSecondary = DeckTextSecondary,
    divider = DeckOutline,
    success = DeckGreen,
    warning = DeckAmber,
    danger = DeckRed,
    accentSoft = DeckBlueContainer,
    successSoft = Color(0xFFE7F6EC),
    dangerSoft = Color(0xFFFBECEA)
)

private val DarkExtra = DeckExtraColors(
    gradientTop = DeckBgTopDark,
    gradientBottom = DeckBgBottomDark,
    textSecondary = DeckTextSecondaryDark,
    divider = DeckOutlineDark,
    success = DeckGreenDark,
    warning = DeckAmberDark,
    danger = DeckRedDark,
    accentSoft = DeckBlueContainerDark,
    successSoft = Color(0xFF152A1D),
    dangerSoft = Color(0xFF2C1917)
)

private val LocalDeckExtra = staticCompositionLocalOf { LightExtra }

object DeckTheme {
    val extra: DeckExtraColors
        @Composable get() = LocalDeckExtra.current
}

@Composable
fun BlogDeckTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    // 不启用动态取色：这套视觉是固定的品牌语言，跟随壁纸会破坏一致性
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extra = if (darkTheme) DarkExtra else LightExtra

    CompositionLocalProvider(LocalDeckExtra provides extra) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DeckTypography,
            shapes = DeckShapes,
            content = content
        )
    }
}