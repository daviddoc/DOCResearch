package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

private val BiblioLightColorScheme = lightColorScheme(
    primary = OxfordNavy,
    onPrimary = Color.White,
    primaryContainer = OxfordNavyLight,
    onPrimaryContainer = OxfordNavyDark,
    secondary = Terracotta,
    onSecondary = Color.White,
    secondaryContainer = TerracottaContainer,
    onSecondaryContainer = TerracottaDeep,
    tertiary = ArchivalSage,
    onTertiary = Color.White,
    tertiaryContainer = ArchivalSageContainer,
    onTertiaryContainer = ArchivalSageDeep,
    background = IvoryPaper,
    onBackground = DeepInk,
    surface = IvoryPaper,
    onSurface = DeepInk,
    surfaceVariant = ParchmentContainer,
    onSurfaceVariant = MutedSlate,
    surfaceContainerLowest = CrispCardWhite,
    surfaceContainerLow = ParchmentLow,
    surfaceContainer = ParchmentContainer,
    surfaceContainerHigh = ParchmentHigh,
    outline = HairlineOutline,
    outlineVariant = SubtleOutlineVariant,
    error = ErrorCrimson,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = Color(0xFF410E0B),
)

private val BiblioDarkColorScheme = darkColorScheme(
    primary = CornflowerPrimary,
    onPrimary = CornflowerOnPrimary,
    primaryContainer = CornflowerContainer,
    onPrimaryContainer = Color(0xFFDCE9FC),
    secondary = WarmTerracottaDark,
    onSecondary = WarmTerracottaOnDark,
    secondaryContainer = WarmTerracottaContainerDark,
    onSecondaryContainer = Color(0xFFFFDBD0),
    tertiary = SoftSageDark,
    onTertiary = SoftSageOnDark,
    tertiaryContainer = SoftSageContainerDark,
    onTertiaryContainer = Color(0xFFBEECE0),
    background = NightStudyBg,
    onBackground = WarmCreamText,
    surface = NightStudyBg,
    onSurface = WarmCreamText,
    surfaceVariant = NightStudySurface,
    onSurfaceVariant = SoftMutedSlate,
    surfaceContainerLowest = NightStudyBg,
    surfaceContainerLow = NightStudySurfaceLow,
    surfaceContainer = NightStudySurface,
    surfaceContainerHigh = NightStudySurfaceHigh,
    outline = NightOutline,
    outlineVariant = NightOutlineVariant,
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
)

val BiblioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun BiblioMDTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (darkTheme) BiblioDarkColorScheme else BiblioLightColorScheme,
        typography = BiblioTypography,
        shapes = BiblioShapes,
        content = content,
    )
}
