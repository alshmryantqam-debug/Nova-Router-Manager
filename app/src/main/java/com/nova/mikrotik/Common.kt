package com.nova.mikrotik

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Locale

// ---------- تنسيق الأرقام ----------

fun fmtBits(bps: Double): String = when {
    bps >= 1e9 -> "%.2f Gbps".format(Locale.US, bps / 1e9)
    bps >= 1e6 -> "%.1f Mbps".format(Locale.US, bps / 1e6)
    bps >= 1e3 -> "%.0f Kbps".format(Locale.US, bps / 1e3)
    else -> "%.0f bps".format(Locale.US, bps)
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

@Composable
fun NCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(14.dp), content = content)
    }
}

@Composable
fun Meter(frac: Float, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(frac.coerceIn(0f, 1f))
                .background(color)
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
        Icon(Icons.Default.Router, null, Modifier.size(72.dp), tint = NovaBlue)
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
