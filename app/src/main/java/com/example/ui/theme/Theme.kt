package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.AppLanguage
import com.example.ui.strings.AppStrings
import com.example.ui.strings.LocalStrings

@Immutable
data class NetControlSemanticColors(
    val connected: Color = ConnectedGreen,
    val connectedContainer: Color = ConnectedGreenContainer,
    val disconnected: Color = DisconnectedRed,
    val disconnectedContainer: Color = DisconnectedRedContainer,
    val warning: Color = WarningAmber,
    val warningContainer: Color = WarningAmberContainer,
    val downloadAccent: Color = ElectricCyan,
    val uploadAccent: Color = UploadIndigo,
    val cardBorder: Color = BlueGrayBorder,
    val elevatedCard: Color = BlueGrayElevated,
    val mutedText: Color = TextMutedDark
)

val LocalNetControlColors = staticCompositionLocalOf { NetControlSemanticColors() }

private val NetControlDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = NavyBackground,
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = TextPrimaryDark,
    secondary = ConnectedGreen,
    onSecondary = NavyBackground,
    secondaryContainer = ConnectedGreenContainer,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = UploadIndigo,
    onTertiary = NavyBackground,
    tertiaryContainer = UploadIndigoContainer,
    onTertiaryContainer = TextPrimaryDark,
    background = NavyBackground,
    onBackground = TextPrimaryDark,
    surface = NavySurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = BlueGraySurface,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = NavyBackground,
    surfaceContainerLow = NavySurface,
    surfaceContainer = BlueGraySurface,
    surfaceContainerHigh = BlueGrayElevated,
    surfaceContainerHighest = Color(0xFF24354F),
    outline = BlueGrayBorder,
    outlineVariant = Color(0xFF1D2C44),
    error = DisconnectedRed,
    onError = Color.White,
    errorContainer = DisconnectedRedContainer,
    onErrorContainer = Color(0xFFFECACA)
)

private val NetControlShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun NetControlTheme(
    language: AppLanguage = AppLanguage.ARABIC,
    content: @Composable () -> Unit
) {
    val layoutDirection = if (language == AppLanguage.ARABIC) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }
    val strings = AppStrings.forLanguage(language)

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalStrings provides strings,
        LocalNetControlColors provides NetControlSemanticColors()
    ) {
        MaterialTheme(
            colorScheme = NetControlDarkColorScheme,
            typography = NetControlTypography,
            shapes = NetControlShapes,
            content = content
        )
    }
}
