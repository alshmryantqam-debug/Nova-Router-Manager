package com.nova.mikrotik

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

private const val MAX_POINTS = 60      // دقيقتان تقريباً من التاريخ
private const val POLL_MS = 2000L
private val CHART_H = 150.dp

// ---------- الحالة ----------

class Hist(val rx: List<Float> = emptyList(), val tx: List<Float> = emptyList())

class IfaceRate(
    val name: String,
    val type: String,
    val running: Boolean,
    val disabled: Boolean,
    val rx: Double,   // bits/s
    val tx: Double
)

private fun errText(e: Exception): String = when (e) {
    is SocketTimeoutException -> "انتهت المهلة: الراوتر لا يستجيب"
    is ConnectException -> "تعذّر الاتصال بالراوتر، تحقق من العنوان وأن خدمة www مفعّلة"
    is UnknownHostException -> "عنوان الراوتر غير صحيح"
    else -> e.message ?: e.javaClass.simpleName
}

class DashState {
    var identity by mutableStateOf("")
        private set
    var res by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var ifaces by mutableStateOf<List<IfaceRate>>(emptyList())
        private set
    var hist by mutableStateOf<Map<String, Hist>>(emptyMap())
        private set
    var hotspot by mutableStateOf<Int?>(null)
        private set
    var ppp by mutableStateOf<Int?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set
    var selected by mutableStateOf<String?>(null)

    private var lastAt = 0L
    private var lastBytes: Map<String, Pair<Long, Long>> = emptyMap()
    private var tick = 0

    /** يُستدعى عند كل استئناف للتحديث حتى لا يُحسب معدل عبر فترة انقطاع طويلة. */
    fun resetClock() {
        lastAt = 0L
        lastBytes = emptyMap()
    }

    private suspend fun <T> safe(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    suspend fun refresh(api: RouterApi) {
        try {
            val r = api.one("system/resource")
            val list = api.list("interface")
            if (identity.isEmpty()) identity = api.one("system/identity")["name"].orEmpty()

            val now = SystemClock.elapsedRealtime()
            val dt = if (lastAt == 0L) 0.0 else (now - lastAt) / 1000.0
            val cur = HashMap<String, Pair<Long, Long>>()
            val rates = ArrayList<IfaceRate>()
            val h = HashMap<String, Hist>(hist)

            for (i in list) {
                val name = i["name"] ?: continue
                val rxB = i["rx-byte"]?.toLongOrNull() ?: 0L
                val txB = i["tx-byte"]?.toLongOrNull() ?: 0L
                cur[name] = rxB to txB

                var rxR = 0.0
                var txR = 0.0
                val prev = lastBytes[name]
                if (prev != null && dt > 0.2) {
                    rxR = (rxB - prev.first).coerceAtLeast(0L) * 8 / dt
                    txR = (txB - prev.second).coerceAtLeast(0L) * 8 / dt
                    val old = h[name] ?: Hist()
                    h[name] = Hist(
                        (old.rx + rxR.toFloat()).takeLast(MAX_POINTS),
                        (old.tx + txR.toFloat()).takeLast(MAX_POINTS)
                    )
                }
                rates += IfaceRate(
                    name = name,
                    type = i["type"].orEmpty(),
                    running = i["running"] == "true",
                    disabled = i["disabled"] == "true",
                    rx = rxR,
                    tx = txR
                )
            }
            lastBytes = cur
            lastAt = now

            res = r
            ifaces = rates
            hist = h
            if (selected == null || rates.none { it.name == selected }) {
                selected = (rates.firstOrNull { it.running && it.type == "ether" }
                    ?: rates.firstOrNull { it.running }
                    ?: rates.firstOrNull())?.name
            }

            // عدّاد المتصلين أخف ما يمكن: مرة كل 5 دورات، ويُخفى إن لم تكن الحزمة موجودة
            if (tick++ % 5 == 0) {
                hotspot = safe { api.count("ip/hotspot/active") }
                ppp = safe { api.count("ppp/active") }
            }
            error = null
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = errText(e)
        }
    }
}

// ---------- الشاشة ----------

@Composable
fun DashboardScreen(app: AppState) {
    val cfg = app.active
    val api = app.api
    if (cfg == null || api == null) return
    val ds = app.dash(cfg.id)
    val owner = LocalLifecycleOwner.current

    // يتوقف التحديث عندما يخرج التطبيق من الواجهة ويستأنف عند العودة
    LaunchedEffect(api, ds, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            ds.resetClock()
            while (true) {
                ds.refresh(api)
                delay(POLL_MS)
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ds.error?.let { ErrorCard(it) }
        if (!ds.loaded) {
            if (ds.error == null) {
                Box(
                    Modifier.fillMaxWidth().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
            }
        } else {
            ResourceCard(ds)
            TrafficCard(ds)
            ClientsCard(ds)
            InterfacesCard(ds)
        }
    }
}

// ---------- مكونات صغيرة ----------

/** نص لاتيني/أرقام بدون خلط اتجاهات داخل واجهة RTL. */
@Composable
private fun Num(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = Color.Unspecified,
    weight: FontWeight? = null
) {
    Text(
        text,
        modifier,
        color = color,
        fontWeight = weight,
        style = style.copy(textDirection = TextDirection.Ltr)
    )
}

@Composable
private fun Dot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

private fun loadColor(f: Float): Color = when {
    f > 0.85f -> NovaRed
    f > 0.60f -> NovaAmber
    else -> NovaGreen
}

@Composable
private fun ErrorCard(msg: String) {
    NCard {
        Text("تعذّر تحديث البيانات", color = NovaRed, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(msg, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(4.dp))
        Text(
            "تُعاد المحاولة تلقائياً كل ثانيتين.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String, ltr: Boolean = true) {
    if (value.isBlank()) return
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ltr) Num(value) else Text(value)
    }
}

@Composable
private fun StatRow(label: String, value: String, frac: Float) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Num(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(4.dp))
    Meter(frac, loadColor(frac), Modifier.fillMaxWidth())
}

// ---------- بطاقة الموارد ----------

@Composable
private fun ResourceCard(ds: DashState) {
    val r = ds.res
    val cpu = (r["cpu-load"]?.toFloatOrNull() ?: 0f).coerceIn(0f, 100f)
    val memTotal = r["total-memory"]?.toDoubleOrNull() ?: 0.0
    val memUsed = (memTotal - (r["free-memory"]?.toDoubleOrNull() ?: 0.0)).coerceAtLeast(0.0)
    val hddTotal = r["total-hdd-space"]?.toDoubleOrNull() ?: 0.0
    val hddUsed = (hddTotal - (r["free-hdd-space"]?.toDoubleOrNull() ?: 0.0)).coerceAtLeast(0.0)

    NCard {
        Text(
            ds.identity.ifBlank { "الراوتر" },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        InfoRow("الموديل", r["board-name"].orEmpty())
        InfoRow("RouterOS", r["version"].orEmpty())
        InfoRow("مدة التشغيل", fmtUptime(r["uptime"].orEmpty()), ltr = false)
        Spacer(Modifier.height(10.dp))
        StatRow("المعالج", "${cpu.toInt()}%", cpu / 100f)
        if (memTotal > 0) {
            Spacer(Modifier.height(10.dp))
            StatRow(
                "الذاكرة",
                "${fmtBytes(memUsed)} / ${fmtBytes(memTotal)}",
                (memUsed / memTotal).toFloat()
            )
        }
        if (hddTotal > 0) {
            Spacer(Modifier.height(10.dp))
            StatRow(
                "التخزين",
                "${fmtBytes(hddUsed)} / ${fmtBytes(hddTotal)}",
                (hddUsed / hddTotal).toFloat()
            )
        }
    }
}

// ---------- بطاقة الحركة الحية ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrafficCard(ds: DashState) {
    val sel = ds.selected
    val cur = ds.ifaces.firstOrNull { it.name == sel }
    val h = sel?.let { ds.hist[it] } ?: Hist()
    val peak = maxOf(h.rx.maxOrNull() ?: 0f, h.tx.maxOrNull() ?: 0f)
    val ymax = maxOf(peak, 1_000f) * 1.15f

    NCard {
        Text("حركة البيانات المباشرة", fontWeight = FontWeight.Bold)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ds.ifaces.filter { !it.disabled }.forEach { i ->
                FilterChip(
                    selected = i.name == sel,
                    onClick = { ds.selected = i.name },
                    label = { Num(i.name) }
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Legend("استقبال", cur?.rx ?: 0.0, NovaBlue)
            Legend("إرسال", cur?.tx ?: 0.0, NovaGreen)
        }
        Spacer(Modifier.height(10.dp))
        if (h.rx.size < 2) {
            Box(
                Modifier.fillMaxWidth().height(CHART_H),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "جارٍ جمع البيانات…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            TrafficChart(h.rx, h.tx, ymax, Modifier.fillMaxWidth().height(CHART_H))
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "أعلى قيمة",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Num(
                    fmtBits(peak.toDouble()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Legend(label: String, bps: Double, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(color)
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Num(fmtBits(bps), weight = FontWeight.Bold)
        }
    }
}

@Composable
private fun TrafficChart(rx: List<Float>, tx: List<Float>, ymax: Float, modifier: Modifier = Modifier) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        for (i in 1..3) {
            val y = h * i / 4f
            drawLine(grid, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
        }
        val step = w / (MAX_POINTS - 1)

        fun plot(v: List<Float>, color: Color) {
            if (v.size < 2) return
            val x0 = w - (v.size - 1) * step
            val line = Path()
            val area = Path()
            v.forEachIndexed { i, value ->
                val x = x0 + i * step
                val y = h - (value / ymax).coerceIn(0f, 1f) * h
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
            drawPath(area, color.copy(alpha = 0.14f))
            drawPath(
                line,
                color,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        plot(rx, NovaBlue)
        plot(tx, NovaGreen)
    }
}

// ---------- المتصلون ----------

@Composable
private fun ClientsCard(ds: DashState) {
    val hs = ds.hotspot
    val pp = ds.ppp
    if (hs == null && pp == null) return
    NCard {
        Text("المتصلون الآن", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            if (hs != null) Tile("الهوتسبوت", hs, Modifier.weight(1f))
            if (pp != null) Tile("PPP", pp, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Tile(label: String, n: Int, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Num(
            n.toString(),
            style = MaterialTheme.typography.headlineMedium,
            weight = FontWeight.Bold
        )
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ---------- الواجهات ----------

@Composable
private fun InterfacesCard(ds: DashState) {
    var expanded by remember { mutableStateOf(false) }
    val list = ds.ifaces
    val shown = if (expanded || list.size <= 8) list else list.take(8)
    val small = MaterialTheme.typography.bodySmall

    NCard {
        Text("الواجهات", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        shown.forEachIndexed { idx, i ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Dot(
                    when {
                        i.disabled -> MaterialTheme.colorScheme.outline
                        i.running -> NovaGreen
                        else -> NovaRed
                    }
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Num(i.name, weight = FontWeight.Bold)
                    Num(i.type, style = small, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Num("↓ ${fmtBits(i.rx)}", style = small)
                    Num("↑ ${fmtBits(i.tx)}", style = small)
                }
            }
        }
        if (list.size > 8) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "عرض أقل" else "عرض الكل (${list.size})")
            }
        }
    }
}
