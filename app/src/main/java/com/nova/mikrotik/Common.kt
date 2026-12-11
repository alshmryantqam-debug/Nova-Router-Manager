package com.nova.mikrotik

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale

// ---------- تنسيق الأرقام ----------

fun fmtBits(bps: Double): String = when {
    bps >= 1e9 -> "%.2f Gbps".format(Locale.US, bps / 1e9)
    bps >= 1e6 -> "%.1f Mbps".format(Locale.US, bps / 1e6)
    bps >= 1e3 -> "%.0f Kbps".format(Locale.US, bps / 1e3)
    else -> "%.0f bps".format(Locale.US, bps)
}

/** نفس fmtBits لكن مفصولة إلى (القيمة، الوحدة) لعرض الرقم كبيرًا والوحدة صغيرة. */
fun bitsParts(bps: Double): Pair<String, String> = when {
    bps >= 1e9 -> "%.2f".format(Locale.US, bps / 1e9) to "Gbps"
    bps >= 1e6 -> "%.1f".format(Locale.US, bps / 1e6) to "Mbps"
    bps >= 1e3 -> "%.0f".format(Locale.US, bps / 1e3) to "Kbps"
    else -> "%.0f".format(Locale.US, bps) to "bps"
}

fun fmtBytes(b: Double): String {
    val k = 1024.0
    return when {
        b >= k * k * k -> "%.2f GB".format(Locale.US, b / (k * k * k))
        b >= k * k -> "%.0f MB".format(Locale.US, b / (k * k))
        b >= k -> "%.0f KB".format(Locale.US, b / k)
        else -> "%.0f B".format(Locale.US, b)
    }
}

// يحوّل صيغة وقت ميكروتك مثل 1w2d3h4m5s أو 12ms345us إلى ميلي ثانية
fun rosMs(s: String): Double {
    var ms = 0.0
    for (m in Regex("(\\d+)(ms|us|w|d|h|m|s)").findAll(s)) {
        val n = m.groupValues[1].toDouble()
        ms += when (m.groupValues[2]) {
            "us" -> n / 1000.0
            "ms" -> n
            "s" -> n * 1000.0
            "m" -> n * 60_000.0
            "h" -> n * 3_600_000.0
            "d" -> n * 86_400_000.0
            else -> n * 604_800_000.0
        }
    }
    return ms
}

fun fmtUptime(s: String): String {
    val sec = (rosMs(s) / 1000).toLong()
    val d = sec / 86400
    val h = sec % 86400 / 3600
    val m = sec % 3600 / 60
    return when {
        d > 0 -> "$d يوم و$h ساعة"
        h > 0 -> "$h ساعة و$m دقيقة"
        else -> "$m دقيقة"
    }
}

// ---------- مكونات مشتركة ----------

/** بطاقة داكنة بحدّ ذهبي متدرج — تستخدمها كل الشاشات. */
@Composable
fun NCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .fillMaxWidth()
            .background(CardBrush, shape)
            .border(1.dp, GoldBorderBrush, shape)
            .padding(16.dp),
        content = content
    )
}

@Composable
fun Meter(frac: Float, color: Color, modifier: Modifier = Modifier, brush: Brush? = null) {
    Box(
        modifier
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        val fill = Modifier
            .fillMaxHeight()
            .fillMaxWidth(frac.coerceIn(0f, 1f))
        Box(if (brush != null) fill.background(brush) else fill.background(color))
    }
}

/** مربع الشعار الذهبي. */
@Composable
fun GoldLogo(size: Dp = 42.dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(GoldBrush),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Default.Dashboard, null, Modifier.size(size * 0.5f), tint = NovaInk)
    }
}

/** رسم خطي صغير مع تعبئة خفيفة. floor = أصغر سقف للمحور حتى لا تتضخم القيم الصغيرة. */
@Composable
fun Spark(values: List<Float>, color: Color, modifier: Modifier = Modifier, floor: Float = 1f) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val top = maxOf(values.maxOrNull() ?: 0f, floor)
        val w = size.width
        val h = size.height
        val step = w / (values.size - 1)
        val line = Path()
        val area = Path()
        values.forEachIndexed { i, v ->
            val x = i * step
            val y = h - (v / top).coerceIn(0f, 1f) * h * 0.9f - h * 0.05f
            if (i == 0) {
                line.moveTo(x, y)
                area.moveTo(x, h)
                area.lineTo(x, y)
            } else {
                line.lineTo(x, y)
                area.lineTo(x, y)
            }
        }
        area.lineTo(w, h)
        area.close()
        drawPath(area, color.copy(alpha = 0.18f))
        drawPath(
            line,
            color,
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun EmptyRouters(onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Router, null, Modifier.size(72.dp), tint = Gold2)
        Spacer(Modifier.height(16.dp))
        Text("لا يوجد راوتر بعد", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "أضف راوتر ميكروتك للبدء. يلزم RouterOS الإصدار 7 مع تفعيل خدمة www.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onAdd) { Text("إضافة راوتر") }
    }
}
