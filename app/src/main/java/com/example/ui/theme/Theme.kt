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

@Immutable
data class BillColors(
    val tableHeaderBg: Color,
    val tableHeaderFg: Color,
    val headingRowBg: Color,
    val gridLine: Color,
    val warningAccent: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val verifiedAccent: Color,
    val verifiedContainer: Color
)

val LocalBillColors = staticCompositionLocalOf {
    BillColors(
        tableHeaderBg = TableHeaderBg,
        tableHeaderFg = TableHeaderFg,
        headingRowBg = SandHeadingSurface,
        gridLine = TableGridLine,
        warningAccent = WarningAmber,
        warningContainer = WarningAmberContainer,
        onWarningContainer = OnWarningAmberContainer,
        verifiedAccent = OliveTertiary,
        verifiedContainer = OliveTertiaryContainer
    )
}

private val LightColors = lightColorScheme(
    primary = WalnutPrimary,
    onPrimary = OnWalnutPrimary,
    primaryContainer = WalnutPrimaryContainer,
    onPrimaryContainer = OnWalnutPrimaryContainer,
    secondary = TeakSecondary,
    onSecondary = OnTeakSecondary,
    secondaryContainer = TeakSecondaryContainer,
    onSecondaryContainer = OnTeakSecondaryContainer,
    tertiary = OliveTertiary,
    onTertiary = OnOliveTertiary,
    tertiaryContainer = OliveTertiaryContainer,
    onTertiaryContainer = OnOliveTertiaryContainer,
    background = ParchmentBg,
    onBackground = ParchmentOnBg,
    surface = IvorySurface,
    onSurface = ParchmentOnBg,
    surfaceVariant = BirchSurfaceVariant,
    onSurfaceVariant = BirchOnSurfaceVariant,
    outline = OutlineWarm,
    outlineVariant = OutlineWarmVariant,
    error = ErrorRed,
    onError = OnErrorRed,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

private val DarkColors = darkColorScheme(
    primary = DarkWalnutPrimary,
    onPrimary = DarkOnWalnutPrimary,
    primaryContainer = DarkWalnutPrimaryContainer,
    onPrimaryContainer = DarkOnWalnutPrimaryContainer,
    secondary = DarkTeakSecondary,
    onSecondary = DarkOnTeakSecondary,
    secondaryContainer = DarkTeakSecondaryContainer,
    onSecondaryContainer = DarkOnTeakSecondaryContainer,
    tertiary = DarkOliveTertiary,
    onTertiary = DarkOnOliveTertiary,
    tertiaryContainer = DarkOliveTertiaryContainer,
    onTertiaryContainer = DarkOnOliveTertiaryContainer,
    background = DarkSmokedBg,
    onBackground = DarkSmokedOnBg,
    surface = DarkSmokedSurface,
    onSurface = DarkSmokedOnBg,
    surfaceVariant = DarkSmokedSurfaceVariant,
    onSurfaceVariant = DarkSmokedOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC)
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun NKWoodWorkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val billColors = if (darkTheme) {
        BillColors(
            tableHeaderBg = DarkTableHeaderBg,
            tableHeaderFg = Color(0xFFF3ECE4),
            headingRowBg = DarkHeadingSurface,
            gridLine = DarkTableGridLine,
            warningAccent = DarkWarningAmber,
            warningContainer = DarkWarningContainer,
            onWarningContainer = DarkOnWarningContainer,
            verifiedAccent = DarkOliveTertiary,
            verifiedContainer = DarkOliveTertiaryContainer
        )
    } else {
        BillColors(
            tableHeaderBg = TableHeaderBg,
            tableHeaderFg = TableHeaderFg,
            headingRowBg = SandHeadingSurface,
            gridLine = TableGridLine,
            warningAccent = WarningAmber,
            warningContainer = WarningAmberContainer,
            onWarningContainer = OnWarningAmberContainer,
            verifiedAccent = OliveTertiary,
            verifiedContainer = OliveTertiaryContainer
        )
    }

    CompositionLocalProvider(LocalBillColors provides billColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
