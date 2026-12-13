package com.saifnet.routermanager.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object TacticalColors {
    val Obsidian = Color(0xFF05080F)       // خلفية OLED عميقة
    val Carbon = Color(0xFF0B111E)         // طبقة ثانوية
    val Gunmetal = Color(0xFF11192A)       // سطح الكروت
    val GunmetalHigh = Color(0xFF172238)   // سطح مرتفع للـ BottomSheet
    val SteelBorder = Color(0xFF23324D)    // إطار معدني رفيع
    val SteelSheen = Color(0xFF364B70)     // لمعة الحافة العلوية

    val CyanTelemetry = Color(0xFF00E5FF)  // لون البيانات التقنية
    val EmeraldLive = Color(0xFF10B981)    // حالة الاستقرار والاتصال
    val CrimsonThreat = Color(0xFFFF3B5C)  // خطر حرج / فصل خط
    val AmberSecurity = Color(0xFFFFB020)  // أمان / محاولة اختراق
    val VioletFlap = Color(0xFFA855F7)     // تقطيع PPPoE متكرر

    val TextHigh = Color(0xFFF8FAFC)
    val TextMid = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

/**
 * كرت تكتيكي بإطار معدني متدرج يعطي عمقاً حقيقياً بعيداً عن المسطحات الباهتة
 */
@Composable
fun TacticalCard(
    modifier: Modifier = Modifier,
    accentColor: Color = TacticalColors.SteelSheen,
    cornerRadius: Dp = 18.dp,
    containerColor: Color = TacticalColors.Gunmetal,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val rimBrush = Brush.verticalGradient(
        colors = listOf(
            accentColor.copy(alpha = 0.55f),
            TacticalColors.SteelBorder.copy(alpha = 0.35f),
            Color.Transparent
        )
    )

    val clickMod = if (onClick != null) {
        Modifier.tactileClickable(onClick = onClick)
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .then(clickMod)
            .clip(shape)
            .border(BorderStroke(1.dp, rimBrush), shape),
        shape = shape,
        color = containerColor,
        shadowElevation = 8.dp
    ) {
        Box(
            modifier = Modifier.background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.03f),
                        Color.Transparent
                    )
                )
            ),
            content = content
        )
    }
}

/**
 * فيزياء ضغط أصلية (Spring Scale) تعطي إحساس الزر الثقيل عند اللمس
 */
fun Modifier.tactileClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tactileScale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}
