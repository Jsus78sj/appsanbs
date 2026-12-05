package com.repostzap.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

private val LightPrimary = Color(0xFF0B6B5A)
private val LightOnPrimary = Color(0xFFFFFFFF)
private val LightPrimaryContainer = Color(0xFFCBEFE5)
private val LightOnPrimaryContainer = Color(0xFF042C24)

private val LightSecondary = Color(0xFF3D5A53)
private val LightOnSecondary = Color(0xFFFFFFFF)
private val LightSecondaryContainer = Color(0xFFD4E7E1)
private val LightOnSecondaryContainer = Color(0xFF122823)

private val LightTertiary = Color(0xFF9A5800)
private val LightOnTertiary = Color(0xFFFFFFFF)
private val LightTertiaryContainer = Color(0xFFFDE7C5)
private val LightOnTertiaryContainer = Color(0xFF361C00)

private val LightSurface = Color(0xFFF7F9F8)
private val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
private val LightSurfaceContainerLow = Color(0xFFF1F5F3)
private val LightSurfaceContainer = Color(0xFFEBF0EE)
private val LightSurfaceContainerHigh = Color(0xFFE3EAE7)
private val LightSurfaceContainerHighest = Color(0xFFDBE3DF)
private val LightOnSurface = Color(0xFF111C19)
private val LightOnSurfaceVariant = Color(0xFF43524D)

private val LightOutline = Color(0xFF6F7E79)
private val LightOutlineVariant = Color(0xFFC4D0CC)

private val LightError = Color(0xFFBA1A1A)
private val LightOnError = Color(0xFFFFFFFF)
private val LightErrorContainer = Color(0xFFFFDAD6)
private val LightOnErrorContainer = Color(0xFF410002)

private val DarkPrimary = Color(0xFF4FD8BC)
private val DarkOnPrimary = Color(0xFF00382D)
private val DarkPrimaryContainer = Color(0xFF005143)
private val DarkOnPrimaryContainer = Color(0xFFCBEFE5)

private val DarkSecondary = Color(0xFFA6C8BE)
private val DarkOnSecondary = Color(0xFF0F352C)
private val DarkSecondaryContainer = Color(0xFF264840)
private val DarkOnSecondaryContainer = Color(0xFFD4E7E1)

private val DarkTertiary = Color(0xFFF7BA63)
private val DarkOnTertiary = Color(0xFF492800)
private val DarkTertiaryContainer = Color(0xFF6A3C00)
private val DarkOnTertiaryContainer = Color(0xFFFDE7C5)

private val DarkSurface = Color(0xFF0D1412)
private val DarkSurfaceContainerLowest = Color(0xFF080E0C)
private val DarkSurfaceContainerLow = Color(0xFF141D1A)
private val DarkSurfaceContainer = Color(0xFF1A2522)
private val DarkSurfaceContainerHigh = Color(0xFF222F2B)
private val DarkSurfaceContainerHighest = Color(0xFF2B3A35)
private val DarkOnSurface = Color(0xFFE3ECE8)
private val DarkOnSurfaceVariant = Color(0xFFB1C2BC)

private val DarkOutline = Color(0xFF849690)
private val DarkOutlineVariant = Color(0xFF384742)

private val DarkError = Color(0xFFFFB4AB)
private val DarkOnError = Color(0xFF690005)
private val DarkErrorContainer = Color(0xFF93000A)
private val DarkOnErrorContainer = Color(0xFFFFDAD6)

internal val RepostZapLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightSurface,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceContainerHighest,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
)

internal val RepostZapDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkSurface,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceContainerHighest,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
)
