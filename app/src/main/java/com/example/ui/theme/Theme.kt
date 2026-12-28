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

private val LightColors = lightColorScheme(
    primary = EmeraldPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = MintSoft,
    onPrimaryContainer = EmeraldDeep,
    secondary = EmeraldAccent,
    onSecondary = Color.White,
    secondaryContainer = MintTint,
    onSecondaryContainer = EmeraldDeep,
    tertiary = SkyVerified,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightInk,
    surface = LightSurface,
    onSurface = LightInk,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightInkMuted,
    outline = LightOutline,
    outlineVariant = Color(0xFFE3ECE7),
    error = CrimsonError,
    onError = Color.White,
    errorContainer = CrimsonContainerLight,
    onErrorContainer = Color(0xFF7F1D1D)
)

private val DarkColors = darkColorScheme(
    primary = MintHighlight,
    onPrimary = Color(0xFF042F22),
    primaryContainer = Color(0xFF0E4434),
    onPrimaryContainer = MintSoft,
    secondary = EmeraldAccent,
    onSecondary = Color(0xFF032319),
    secondaryContainer = DarkSurfaceElevated,
    onSecondaryContainer = DarkInk,
    tertiary = SkyVerifiedDark,
    onTertiary = Color(0xFF062C42),
    background = DarkBackground,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkInkMuted,
    outline = DarkOutline,
    outlineVariant = Color(0xFF1F322B),
    error = CrimsonErrorDark,
    onError = Color(0xFF450A0A),
    errorContainer = CrimsonContainerDark,
    onErrorContainer = Color(0xFFFECACA)
)

@Immutable
data class CipherExtras(
    val bubbleOutgoing: Color,
    val onBubbleOutgoing: Color,
    val bubbleIncoming: Color,
    val onBubbleIncoming: Color,
    val warning: Color,
    val warningContainer: Color,
    val verifiedBlue: Color,
    val heroScrim: Color,
    val isDark: Boolean
)

val LocalCipherExtras = staticCompositionLocalOf {
    CipherExtras(
        bubbleOutgoing = LightBubbleOutgoing,
        onBubbleOutgoing = Color.White,
        bubbleIncoming = LightBubbleIncoming,
        onBubbleIncoming = LightInk,
        warning = AmberWarning,
        warningContainer = AmberContainerLight,
        verifiedBlue = SkyVerified,
        heroScrim = EmeraldDeep,
        isDark = false
    )
}

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CifraChatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val extras = if (darkTheme) {
        CipherExtras(
            bubbleOutgoing = DarkBubbleOutgoing,
            onBubbleOutgoing = Color.White,
            bubbleIncoming = DarkBubbleIncoming,
            onBubbleIncoming = DarkInk,
            warning = AmberWarning,
            warningContainer = AmberContainerDark,
            verifiedBlue = SkyVerifiedDark,
            heroScrim = DarkBackground,
            isDark = true
        )
    } else {
        CipherExtras(
            bubbleOutgoing = LightBubbleOutgoing,
            onBubbleOutgoing = Color.White,
            bubbleIncoming = LightBubbleIncoming,
            onBubbleIncoming = LightInk,
            warning = AmberWarning,
            warningContainer = AmberContainerLight,
            verifiedBlue = SkyVerified,
            heroScrim = EmeraldDeep,
            isDark = false
        )
    }

    CompositionLocalProvider(LocalCipherExtras provides extras) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
