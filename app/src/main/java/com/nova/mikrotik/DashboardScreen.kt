package com.nova.mikrotik

import android.os.SystemClock
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_POINTS = 60      // دقيقتان تقريباً من التاريخ
private const val POLL_MS = 2000L
private val CHART_H = 150.dp
private val BENTO_H = 360.dp
private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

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

    // مضافة للتصميم الجديد: تاريخ المعالج، حرارة/فولت الراوتر (إن توفّرت)، وقت آخر تحديث ناجح
    var cpuHist by mutableStateOf<List<Float>>(emptyList())
        private set
    var temp by mutableStateOf<Double?>(null)
        private set
    var volt by mutableStateOf<Double?>(null)
        private set
    var updatedAt by mutableStateOf("")
        private set
    var pppTotal by mutableStateOf<Int?>(null)
        private set
    var hsUsers by mutableStateOf<Int?>(null)
        private set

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

    /** system/health: يختلف شكل الرد بين إصدارات RouterOS (قائمة name/value أو كائن مسطّح). */
    private suspend fun readHealth(api: RouterApi) {
        val m = HashMap<String, String>()
        for (row in safe { api.list("system/health") }.orEmpty()) {
            val n = row["name"]
            val v = row["value"]
            if (n != null && v != null) m[n] = v else m.putAll(row)
        }
        if (m.isEmpty()) m.putAll(safe { api.one("system/health") }.orEmpty())
        temp = (m["temperature"] ?: m["cpu-temperature"] ?: m["board-temperature1"])?.toDoubleOrNull()
        volt = (m["voltage"] ?: m["psu1-voltage"])?.toDoubleOrNull()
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
            cpuHist = (cpuHist + (r["cpu-load"]?.toFloatOrNull() ?: 0f)).takeLast(MAX_POINTS)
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
                pppTotal = safe { api.count("ppp/secret") }
                hsUsers = safe { api.count("ip/hotspot/user") }
                readHealth(api)
            }
            updatedAt = timeFmt.format(Date())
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

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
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
                Bento(ds)
                StatusPill(ds)
                HomeSection(app, api, ds)
                TrafficCard(ds)
                MemoryCard(ds)
                InterfacesCard(ds)
            }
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
private fun StatRow(label: String, value: String, frac: Float) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Num(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(4.dp))
    Meter(frac, loadColor(frac), Modifier.fillMaxWidth())
}

// ---------- الشبكة الرئيسية (Bento) — كلها من بيانات الراوتر الفعلية ----------

private val CpuFill = Brush.linearGradient(
    0f to Color(0xFFF8E8B8), 0.55f to Color(0xFFD4AF6A), 1f to Color(0xFFA67C2E)
)
private val UptimeFill = Brush.linearGradient(listOf(Color(0xFF2B1F55), Color(0xFF5A3AA8)))
private val VoltFill = Brush.linearGradient(listOf(Color(0xFF0A3A2B), Color(0xFF17A574)))
private val TempFill = Brush.linearGradient(listOf(Color(0xFF4A210D), Color(0xFFD0662A)))
private val SpeedFill = Brush.linearGradient(listOf(Color(0xFF0A2466), Color(0xFF2A74FF)))

@Composable
private fun BentoTile(
    modifier: Modifier,
    fill: Brush,
    border: Brush = SolidColor(Color.White.copy(alpha = 0.12f)),
    pad: Dp = 12.dp,
    align: Alignment.Horizontal = Alignment.CenterHorizontally,
    spark: List<Float>? = null,
    sparkColor: Color = Color.White,
    sparkFloor: Float = 1f,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .clip(shape)
            .background(fill)
            .border(1.dp, border, shape)
    ) {
        // لمعة خفيفة في أعلى البطاقة
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.16f),
                    0.42f to Color.Transparent,
                    1f to Color.Transparent
                )
            )
        )
        if (spark != null) {
            Spark(
                spark,
                sparkColor,
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.42f),
                sparkFloor
            )
        }
        Column(
            Modifier.fillMaxSize().padding(pad),
            horizontalAlignment = align,
            verticalArrangement = Arrangement.Center,
            content = content
        )
    }
}

@Composable
private fun CountTile(label: String, count: Int?, icon: ImageVector, modifier: Modifier) {
    BentoTile(modifier, CardBrush, border = GoldBorderBrush, pad = 8.dp) {
        Icon(icon, null, Modifier.size(18.dp), tint = Gold2)
        Num(
            count?.toString() ?: "—",
            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
            color = NovaText
        )
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = NovaMuted)
    }
}

@Composable
private fun Bento(ds: DashState) {
    val r = ds.res
    val cpu = (r["cpu-load"]?.toFloatOrNull() ?: 0f).coerceIn(0f, 100f)
    val hddTotal = r["total-hdd-space"]?.toDoubleOrNull() ?: 0.0
    val hddUsed = (hddTotal - (r["free-hdd-space"]?.toDoubleOrNull() ?: 0.0)).coerceAtLeast(0.0)
    val sel = ds.selected
    val cur = ds.ifaces.firstOrNull { it.name == sel }
    val rxHist = sel?.let { ds.hist[it]?.rx }.orEmpty()
    val ink = Color(0xFF21180A)
    val gap = Arrangement.spacedBy(10.dp)

    Row(Modifier.fillMaxWidth().height(BENTO_H), horizontalArrangement = gap) {
        // العمود الأول (يمين الشاشة في RTL)
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = gap) {
            BentoTile(
                Modifier.weight(1.2f).fillMaxWidth(), CpuFill,
                border = SolidColor(Color.White.copy(alpha = 0.4f)),
                spark = ds.cpuHist, sparkColor = Color(0xFF3A2A0A), sparkFloor = 10f
            ) {
                Text("المعالج", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ink)
                Num(
                    "${cpu.toInt()}%",
                    style = TextStyle(
                        fontSize = 54.sp, lineHeight = 60.sp,
                        fontWeight = FontWeight.Light, letterSpacing = (-2).sp
                    ),
                    color = ink
                )
            }
            BentoTile(Modifier.weight(0.6f).fillMaxWidth(), UptimeFill, pad = 10.dp) {
                Text("مدة التشغيل", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color(0xFFD9CCFF))
                Text(
                    fmtUptime(r["uptime"].orEmpty()),
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1
                )
            }
            BentoTile(
                Modifier.weight(0.6f).fillMaxWidth(), CardBrush,
                border = GoldBorderBrush, pad = 10.dp, align = Alignment.Start
            ) {
                Num(
                    r["board-name"].orEmpty().ifBlank { "RouterOS" },
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    color = NovaText
                )
                Num(
                    r["version"].orEmpty(),
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    color = Gold2
                )
            }
            BentoTile(
                Modifier.weight(0.7f).fillMaxWidth(), CardBrush,
                border = GoldBorderBrush, pad = 12.dp, align = Alignment.Start
            ) {
                if (hddTotal > 0) {
                    val f = (hddUsed / hddTotal).toFloat().coerceIn(0f, 1f)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("التخزين", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = NovaMuted)
                        Num(
                            "${fmtBytes(hddUsed)} / ${fmtBytes(hddTotal)}",
                            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                            color = NovaMuted
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.fillMaxWidth().height(20.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.07f))
                    ) {
                        Box(
                            Modifier.fillMaxHeight().fillMaxWidth(f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Brush.horizontalGradient(listOf(Gold3, Gold1))),
                            contentAlignment = Alignment.Center
                        ) {
                            if (f >= 0.15f) {
                                Num(
                                    "${(f * 100).toInt()}%",
                                    style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                    color = NovaInk
                                )
                            }
                        }
                    }
                } else {
                    Text("التخزين غير متاح", fontSize = 11.sp, color = NovaMuted)
                }
            }
        }

        // العمود الثاني
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = gap) {
            Row(Modifier.weight(0.6f).fillMaxWidth(), horizontalArrangement = gap) {
                BentoTile(Modifier.weight(1f).fillMaxHeight(), VoltFill, pad = 8.dp) {
                    Text("الفولت", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color(0xFFC6F5E2))
                    val v = ds.volt
                    if (v != null) {
                        Num(
                            "${"%.1f".format(Locale.US, v)} V",
                            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    } else {
                        Text("غير متاح", fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
                    }
                }
                BentoTile(Modifier.weight(1f).fillMaxHeight(), TempFill, pad = 8.dp) {
                    val t = ds.temp
                    if (t != null) {
                        Num(
                            "%.0f".format(Locale.US, t),
                            style = TextStyle(fontSize = 30.sp, lineHeight = 32.sp, fontWeight = FontWeight.Light),
                            color = Color.White
                        )
                        Text("مئوية", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = Color(0xFFFFE0CB))
                    } else {
                        Text("الحرارة", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color(0xFFFFE0CB))
                        Text("غير متاح", fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
                    }
                }
            }

            BentoTile(
                Modifier.weight(1.2f).fillMaxWidth(), SpeedFill,
                spark = rxHist, sparkColor = Color(0xFFCFE0FF), sparkFloor = 1000f
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("الحركة", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xFFCFE0FF))
                    if (sel != null) {
                        Spacer(Modifier.width(6.dp))
                        Num(
                            sel,
                            style = TextStyle(fontSize = 11.sp),
                            color = Color(0xFFCFE0FF).copy(alpha = 0.8f)
                        )
                    }
                }
                val (rv, ru) = bitsParts(cur?.rx ?: 0.0)
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontSize = 30.sp, fontWeight = FontWeight.Light)) { append(rv) }
                        append(" ")
                        withStyle(SpanStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xFFCFE0FF))) { append(ru) }
                    },
                    color = Color.White,
                    style = TextStyle(textDirection = TextDirection.Ltr, lineHeight = 36.sp)
                )
                val (tv, tu) = bitsParts(cur?.tx ?: 0.0)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ArrowUpward, null, Modifier.size(14.dp), tint = Gold1)
                    Spacer(Modifier.width(4.dp))
                    Num(
                        "$tv $tu",
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = Color.White
                    )
                }
            }

            Row(Modifier.weight(0.6f).fillMaxWidth(), horizontalArrangement = gap) {
                CountTile("هوتسبوت", ds.hotspot, Icons.Default.Wifi, Modifier.weight(1f).fillMaxHeight())
                CountTile("PPP", ds.ppp, Icons.Default.People, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

// ---------- حالة الاتصال وآخر تحديث ----------

@Composable
private fun StatusPill(ds: DashState) {
    val ok = ds.error == null
    val inf = rememberInfiniteTransition(label = "status")
    val a by inf.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(1000), RepeatMode.Reverse),
        label = "dot"
    )
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .background(CardBrush, shape)
            .border(1.dp, GoldBorderBrush, shape)
            .padding(13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Dot(if (ok) Gold2.copy(alpha = a) else NovaRed)
        Spacer(Modifier.width(10.dp))
        Text(
            if (ok) "متصل" else "غير متصل",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (ok) Gold1 else NovaRed
        )
        Spacer(Modifier.width(10.dp))
        Text("آخر تحديث", fontSize = 12.sp, color = NovaMuted)
        Spacer(Modifier.width(6.dp))
        Num(ds.updatedAt, style = TextStyle(fontSize = 12.sp), color = NovaMuted)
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
                    label = { Num(i.name) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Gold2.copy(alpha = 0.18f),
                        selectedLabelColor = Gold1
                    )
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Legend("استقبال", cur?.rx ?: 0.0, Gold2)
            Legend("إرسال", cur?.tx ?: 0.0, NovaBlue)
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

        plot(rx, Gold2)
        plot(tx, NovaBlue)
    }
}

// ---------- الذاكرة ----------

@Composable
private fun MemoryCard(ds: DashState) {
    val r = ds.res
    val total = r["total-memory"]?.toDoubleOrNull() ?: 0.0
    if (total <= 0) return
    val used = (total - (r["free-memory"]?.toDoubleOrNull() ?: 0.0)).coerceAtLeast(0.0)
    NCard {
        Text(
            ds.identity.ifBlank { "الراوتر" },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        StatRow("الذاكرة", "${fmtBytes(used)} / ${fmtBytes(total)}", (used / total).toFloat())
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
