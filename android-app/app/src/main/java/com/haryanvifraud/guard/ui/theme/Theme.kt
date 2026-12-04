package com.haryanvifraud.guard.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Brand & Risk-Based Colour System
val BrandPurple = Color(0xFF5145DC)
val IndigoPrimary = BrandPurple
val IndigoDark = Color(0xFF3730A3)
val SlateSurface = Color(0xFFF8FAFC)
val DarkSurface = Color(0xFF111827)
val DarkBackground = Color(0xFF0B0F19)

val RiskHighRed = Color(0xFFDC2626)
val RiskMediumAmber = Color(0xFFF59E0B)
val RiskLowGreen = Color(0xFF16A34A)
val RiskUnknownSlate = Color(0xFF64748B)

private val LightColors = lightColorScheme(
    primary = BrandPurple,
    onPrimary = Color.White,
    secondary = IndigoDark,
    background = SlateSurface,
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    error = RiskHighRed
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF818CF8),
    onPrimary = Color(0xFF0F172A),
    secondary = BrandPurple,
    background = DarkBackground,
    surface = DarkSurface,
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFFCBD5E1),
    error = RiskHighRed
)

@Composable
fun FraudGuardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
