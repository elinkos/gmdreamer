package com.example.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class StudioExtendedColors(
    val isDark: Boolean,
    val editorBackground: Color,
    val editorText: Color,
    val editorGutter: Color,
    val editorLineHighlight: Color,
    val gamepadDeck: Color,
    val gamepadButton: Color,
    val gamepadButtonPressed: Color,
    val accentSuccess: Color,
    val accentAmber: Color,
    val borderSubtle: Color
)

val CrispLightScheme = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF0284C7),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFFD97706),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEEF2F7),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

val CrispLightExtended = StudioExtendedColors(
    isDark = false,
    editorBackground = Color(0xFFF1F5F9),
    editorText = Color(0xFF0F172A),
    editorGutter = Color(0xFF64748B),
    editorLineHighlight = Color(0xFFE2E8F0),
    gamepadDeck = Color(0xFFE2E8F0),
    gamepadButton = Color(0xFFFFFFFF),
    gamepadButtonPressed = Color(0xFFBFDBFE),
    accentSuccess = Color(0xFF059669),
    accentAmber = Color(0xFFD97706),
    borderSubtle = Color(0xFFCBD5E1)
)

val GeekDarkScheme = darkColorScheme(
    primary = Color(0xFF10B981),
    onPrimary = Color(0xFF052E16),
    primaryContainer = Color(0xFF064E3B),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF0C4A6E),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = Color(0xFFF59E0B),
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = Color(0xFF78350F),
    onTertiaryContainer = Color(0xFFFDE68A),
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFF0F6FC),
    surface = Color(0xFF161B22),
    onSurface = Color(0xFFF0F6FC),
    surfaceVariant = Color(0xFF21262D),
    onSurfaceVariant = Color(0xFF9CA3AF),
    outline = Color(0xFF30363D),
    outlineVariant = Color(0xFF21262D),
    error = Color(0xFFF85149),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFECACA)
)

val GeekDarkExtended = StudioExtendedColors(
    isDark = true,
    editorBackground = Color(0xFF090C10),
    editorText = Color(0xFFE6EDF3),
    editorGutter = Color(0xFF6E7681),
    editorLineHighlight = Color(0xFF161B22),
    gamepadDeck = Color(0xFF161B22),
    gamepadButton = Color(0xFF21262D),
    gamepadButtonPressed = Color(0xFF065F46),
    accentSuccess = Color(0xFF34D399),
    accentAmber = Color(0xFFFBBF24),
    borderSubtle = Color(0xFF30363D)
)

val MidnightBlueScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF082F49),
    primaryContainer = Color(0xFF075985),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFFF59E0B),
    onSecondary = Color(0xFF451A03),
    secondaryContainer = Color(0xFF78350F),
    onSecondaryContainer = Color(0xFFFEF3C7),
    tertiary = Color(0xFFA78BFA),
    onTertiary = Color(0xFF2E1065),
    tertiaryContainer = Color(0xFF4C1D95),
    onTertiaryContainer = Color(0xFFEDE9FE),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF1E293B),
    error = Color(0xFFFB7185),
    onError = Color(0xFF4C0519),
    errorContainer = Color(0xFF881337),
    onErrorContainer = Color(0xFFFFE4E6)
)

val MidnightBlueExtended = StudioExtendedColors(
    isDark = true,
    editorBackground = Color(0xFF070C18),
    editorText = Color(0xFFE2E8F0),
    editorGutter = Color(0xFF64748B),
    editorLineHighlight = Color(0xFF1E293B),
    gamepadDeck = Color(0xFF172033),
    gamepadButton = Color(0xFF1E293B),
    gamepadButtonPressed = Color(0xFF0369A1),
    accentSuccess = Color(0xFF34D399),
    accentAmber = Color(0xFFFBBF24),
    borderSubtle = Color(0xFF334155)
)
