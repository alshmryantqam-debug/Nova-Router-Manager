package com.nova.mikrotik

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection

val NovaBlue = Color(0xFF2F80ED)
val NovaGreen = Color(0xFF27AE60)
val NovaRed = Color(0xFFEB5757)
val NovaOrange = Color(0xFFF2994A)
val NovaAmber = Color(0xFFF2C94C)

private val Dark = darkColorScheme(
    primary = NovaBlue,
    background = Color(0xFF0F1419),
    surface = Color(0xFF1A2129),
    surfaceVariant = Color(0xFF232C36),
    error = NovaRed
)

private val Light = lightColorScheme(
    primary = NovaBlue,
    background = Color(0xFFF4F6F9),
    surface = Color.White,
    surfaceVariant = Color(0xFFE8ECF1),
    error = NovaRed
)

@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = if (isSystemInDarkTheme()) Dark else Light,
            content = content
        )
    }
}
