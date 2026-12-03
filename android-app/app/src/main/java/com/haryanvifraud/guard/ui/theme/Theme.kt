package com.haryanvifraud.guard.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val IndigoPrimary = Color(0xFF4F46E5)
val IndigoDark = Color(0xFF3730A3)
val SlateSurface = Color(0xFFF8FAFC)
val RiskHighRed = Color(0xFFDC2626)
val RiskMediumAmber = Color(0xFFD97706)
val RiskLowGreen = Color(0xFF16A34A)
val RiskUnknownSlate = Color(0xFF64748B)

private val LightColors = lightColorScheme(
    primary = IndigoPrimary,
    onPrimary = Color.White,
    secondary = IndigoDark,
    background = SlateSurface,
    surface = Color.White,
    error = RiskHighRed
)

@Composable
fun FraudGuardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content
    )
}
