package com.nova.mikrotik

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection

// ---------- ألوان الحالة (تستخدمها بقية الشاشات) ----------
val NovaBlue = Color(0xFF2F80ED)
val NovaGreen = Color(0xFF27AE60)
val NovaRed = Color(0xFFEB5757)
val NovaOrange = Color(0xFFF2994A)
val NovaAmber = Color(0xFFF2C94C)

// ---------- هوية Nova الذهبية ----------
val NovaBg = Color(0xFF07080C)
val NovaText = Color(0xFFF4EFE4)
val NovaMuted = Color(0xFF8E8A7E)
val NovaInk = Color(0xFF241A06)      // نص فوق الذهبي
val Gold1 = Color(0xFFF6E4B0)
val Gold2 = Color(0xFFD4AF6A)
val Gold3 = Color(0xFF9A7428)

val CardTop = Color(0xFF14161D)
val CardBottom = Color(0xFF0A0B10)

/** تدرج ذهبي قطري للشعار والأزرار. */
val GoldBrush: Brush = Brush.linearGradient(listOf(Gold1, Gold2, Gold3))

/** تدرج خلفية البطاقات الداكنة. */
val CardBrush: Brush = Brush.linearGradient(listOf(CardTop, CardBottom))

/** حدّ البطاقة: لمعة ذهبية في الزاويتين. */
val GoldBorderBrush: Brush = Brush.linearGradient(
    listOf(Gold1.copy(alpha = 0.60f), Color.White.copy(alpha = 0.05f), Gold2.copy(alpha = 0.32f))
)

private val Dark = darkColorScheme(
    primary = Gold2,
    onPrimary = NovaInk,
    primaryContainer = Color(0xFF3A2E12),
    onPrimaryContainer = Gold1,
    secondary = Gold1,
    onSecondary = NovaInk,
    secondaryContainer = Color(0xFF2A2415),
    onSecondaryContainer = Gold1,
    background = NovaBg,
    onBackground = NovaText,
    surface = Color(0xFF11131A),
    onSurface = NovaText,
    surfaceVariant = Color(0xFF1C1F28),
    onSurfaceVariant = NovaMuted,
    surfaceContainerLowest = NovaBg,
    surfaceContainerLow = Color(0xFF0D0E14),
    surfaceContainer = Color(0xFF11131A),
    surfaceContainerHigh = Color(0xFF171922),
    surfaceContainerHighest = Color(0xFF1C1F28),
    outline = Color(0xFF5E5B52),
    outlineVariant = Color(0xFF2A2C34),
    error = NovaRed
)

// IBM Plex Sans Arabic — نفس خط التصميم (يشمل الأرقام اللاتينية)
val NovaFont = FontFamily(
    Font(R.font.plex_ar_light, FontWeight.Light),
    Font(R.font.plex_ar_regular, FontWeight.Normal),
    Font(R.font.plex_ar_medium, FontWeight.Medium),
    Font(R.font.plex_ar_semibold, FontWeight.SemiBold)
)

private fun novaTypography(f: FontFamily): Typography {
    val d = Typography()
    return Typography(
        displayLarge = d.displayLarge.copy(fontFamily = f),
        displayMedium = d.displayMedium.copy(fontFamily = f),
        displaySmall = d.displaySmall.copy(fontFamily = f),
        headlineLarge = d.headlineLarge.copy(fontFamily = f),
        headlineMedium = d.headlineMedium.copy(fontFamily = f),
        headlineSmall = d.headlineSmall.copy(fontFamily = f),
        titleLarge = d.titleLarge.copy(fontFamily = f),
        titleMedium = d.titleMedium.copy(fontFamily = f),
        titleSmall = d.titleSmall.copy(fontFamily = f),
        bodyLarge = d.bodyLarge.copy(fontFamily = f),
        bodyMedium = d.bodyMedium.copy(fontFamily = f),
        bodySmall = d.bodySmall.copy(fontFamily = f),
        labelLarge = d.labelLarge.copy(fontFamily = f),
        labelMedium = d.labelMedium.copy(fontFamily = f),
        labelSmall = d.labelSmall.copy(fontFamily = f)
    )
}

private val NovaTypography = novaTypography(NovaFont)

/** التصميم داكن فقط (كما في النموذج). */
@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = Dark,
            typography = NovaTypography,
            content = content
        )
    }
}
