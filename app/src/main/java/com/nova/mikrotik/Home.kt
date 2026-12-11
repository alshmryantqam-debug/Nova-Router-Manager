package com.nova.mikrotik

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// =====================================================================
// الفحص: كل بند مبني على قراءة فعلية من الراوتر (لا نتائج ثابتة)
// =====================================================================

class Finding(val level: Int, val text: String) // 0 معلومة، 1 تنبيه، 2 مشكلة

private suspend fun pingStat(api: RouterApi, host: String): Pair<Int, Double>? =
    try {
        val rows = api.ping(host, 3)
        if (rows.isEmpty()) {
            null
        } else {
            val times = rows.mapNotNull { r -> r["time"]?.let { t -> rosMs(t) } }.filter { it > 0 }
            val loss = rows.last()["packet-loss"]?.toIntOrNull() ?: (if (times.isEmpty()) 100 else 0)
            loss to (if (times.isEmpty()) 0.0 else times.average())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

suspend fun runDiagnostics(api: RouterApi, ds: DashState): List<Finding> {
    val out = ArrayList<Finding>()
    val r = ds.res

    val cpu = r["cpu-load"]?.toFloatOrNull() ?: 0f
    if (cpu >= 85f) out += Finding(2, "حمل المعالج مرتفع جدًا: ${cpu.toInt()}%")
    else if (cpu >= 60f) out += Finding(1, "حمل المعالج مرتفع: ${cpu.toInt()}%")

    val mt = r["total-memory"]?.toDoubleOrNull() ?: 0.0
    if (mt > 0) {
        val used = (mt - (r["free-memory"]?.toDoubleOrNull() ?: 0.0)) / mt * 100
        if (used >= 90) out += Finding(2, "الذاكرة شبه ممتلئة: ${used.toInt()}%")
        else if (used >= 80) out += Finding(1, "استهلاك الذاكرة مرتفع: ${used.toInt()}%")
    }

    val ht = r["total-hdd-space"]?.toDoubleOrNull() ?: 0.0
    if (ht > 0) {
        val used = (ht - (r["free-hdd-space"]?.toDoubleOrNull() ?: 0.0)) / ht * 100
        if (used >= 95) out += Finding(2, "مساحة التخزين شبه ممتلئة: ${used.toInt()}%")
        else if (used >= 85) out += Finding(1, "مساحة التخزين تقل: ${used.toInt()}% مستخدمة")
    }

    val temp = ds.temp
    if (temp != null) {
        if (temp >= 80) out += Finding(2, "حرارة الراوتر عالية: ${temp.toInt()}°")
        else if (temp >= 70) out += Finding(1, "حرارة الراوتر مرتفعة: ${temp.toInt()}°")
    }

    val down = ds.ifaces.filter { !it.disabled && !it.running && it.type == "ether" }
    if (down.isNotEmpty()) {
        out += Finding(1, "منافذ غير موصولة: " + down.joinToString("، ") { it.name })
    }

    val pa = ds.ppp
    val pt = ds.pppTotal
    if (pa != null && pt != null && pt > 0 && pa == 0) {
        out += Finding(1, "لا يوجد مشترك PPP متصل من أصل $pt")
    }

    val net = pingStat(api, "8.8.8.8")
    if (net == null || net.first >= 100) {
        out += Finding(2, "لا يوجد إنترنت: فشل ping من الراوتر إلى 8.8.8.8")
    } else {
        if (net.first > 0) out += Finding(1, "فقدان حزم نحو الإنترنت: ${net.first}%")
        else if (net.second > 150) out += Finding(1, "زمن استجابة الإنترنت مرتفع: ${net.second.toInt()} ms")
        val dns = pingStat(api, "google.com")
        if (dns == null || dns.first >= 100) {
            out += Finding(2, "الـ DNS لا يعمل: الإنترنت يعمل لكن تعذّر الوصول إلى google.com")
        }
    }
    return out.sortedByDescending { it.level }
}

// =====================================================================
// الواجهة
// =====================================================================

private class Svc(
    val title: String,
    val sub: String?,
    val icon: ImageVector,
    val gold: Boolean = false,
    val green: Boolean = false,
    val soon: Boolean = false,
    val onClick: () -> Unit
)

@Composable
fun HomeSection(app: AppState, api: RouterApi, ds: DashState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanning by remember { mutableStateOf(false) }
    var findings by remember { mutableStateOf<List<Finding>?>(null) }
    var sheet by remember { mutableStateOf<String?>(null) }
    val soon: () -> Unit = {
        Toast.makeText(ctx, "هذه الميزة قيد التطوير", Toast.LENGTH_SHORT).show()
    }

    val hs = ds.hotspot
    val pp = ds.ppp
    val pt = ds.pppTotal
    val active = if (hs == null && pp == null) null else ((hs ?: 0) + (pp ?: 0)).toString()
    val pppSub = if (pp != null && pt != null) "$pp من $pt" else null
    val offline = if (pp != null && pt != null) (pt - pp).coerceAtLeast(0).toString() else null
    val runningIf = ds.ifaces.count { !it.disabled && it.running }
    val allIf = ds.ifaces.count { !it.disabled }

    val items = listOf(
        Svc("الأكتف", active, Icons.Default.PhoneAndroid, gold = true) { app.goTo = 1 },
        Svc("البرودباند", pppSub, Icons.Default.Router) { app.goTo = 1 },
        Svc("يوزر منجر", null, Icons.Default.Groups, soon = true, onClick = soon),
        Svc("هوتسبوت", ds.hsUsers?.toString(), Icons.Default.WifiTethering, gold = true) { app.goTo = 2 },
        Svc("الإضافات", null, Icons.Default.BarChart, gold = true, soon = true, onClick = soon),
        Svc("نسخة/استعادة", null, Icons.Default.Backup) { sheet = "backup" },
        Svc("المبيعات", null, Icons.Default.TrendingUp, soon = true, onClick = soon),
        Svc("الاشعارات", null, Icons.Default.Notifications, gold = true, soon = true, onClick = soon),
        Svc("قطع البث", offline, Icons.Default.WifiOff, gold = true) { app.goTo = 1 },
        Svc("تكامل واتساب", null, Icons.Default.Forum, green = true, soon = true, onClick = soon)
    )

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(10.dp))
        ScanCircle(scanning) {
            if (!scanning) {
                scanning = true
                scope.launch {
                    findings = try {
                        runDiagnostics(api, ds)
                    } finally {
                        scanning = false
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        items.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().height(158.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { s -> ServiceCard(s, Modifier.weight(1f).fillMaxHeight()) }
            }
        }

        // خريطة العملاء — بطاقة بعرض كامل
        MapCard(Modifier.fillMaxWidth(), soon)

        // الواجهات
        InterfacesTile(
            if (allIf > 0) "$runningIf من $allIf تعمل" else null,
            Modifier.fillMaxWidth()
        ) { sheet = "ifaces" }
    }

    findings?.let { f -> FindingsSheet(f) { findings = null } }
    when (sheet) {
        "backup" -> BackupSheet(api) { sheet = null }
        "ifaces" -> IfacesSheet(ds) { sheet = null }
    }
}

@Composable
private fun LText(text: String, size: Int, weight: FontWeight, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        color = color,
        style = TextStyle(fontSize = size.sp, fontWeight = weight, textDirection = TextDirection.Ltr)
    )
}

@Composable
private fun IconBox(icon: ImageVector, size: Dp = 62.dp, green: Boolean = false) {
    val shape = RoundedCornerShape(size * 0.34f)
    val fill = if (green) Brush.linearGradient(listOf(Color(0xFF0F4A31), Color(0xFF1FA971)))
    else Brush.linearGradient(listOf(Color(0xFF232530), Color(0xFF0D0E14)))
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(fill)
            .border(1.dp, Gold1.copy(alpha = 0.3f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, Modifier.size(size * 0.48f), tint = if (green) Color.White else Gold2)
    }
}

private val GoldTint = Brush.linearGradient(listOf(Gold2.copy(alpha = 0.15f), Color.Transparent))

@Composable
private fun ServiceCard(s: Svc, modifier: Modifier) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier
            .clip(shape)
            .background(CardBrush)
            .background(if (s.gold) GoldTint else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
            .border(1.dp, GoldBorderBrush, shape)
            .clickable(onClick = s.onClick)
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            IconBox(s.icon, green = s.green)
            Spacer(Modifier.height(10.dp))
            Text(
                s.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = NovaText, textAlign = TextAlign.Center, maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            when {
                s.sub != null -> LText(s.sub, 15, FontWeight.Medium, Gold2)
                s.soon -> Text("قريبًا", fontSize = 11.sp, color = NovaMuted)
                else -> Spacer(Modifier.height(15.dp))
            }
        }
    }
}

@Composable
private fun MapCard(modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier
            .clip(shape)
            .background(CardBrush)
            .background(GoldTint)
            .border(1.dp, GoldBorderBrush, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("خريطة العملاء", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NovaText)
            Spacer(Modifier.height(4.dp))
            Text("مواقع المشتركين والقطع وشجرة التوزيع", fontSize = 12.sp, color = NovaMuted)
            Spacer(Modifier.height(4.dp))
            Text("قريبًا", fontSize = 11.sp, color = Gold2)
        }
        IconBox(Icons.Default.AddLocationAlt)
    }
}

@Composable
private fun InterfacesTile(sub: String?, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier
            .clip(shape)
            .background(CardBrush)
            .background(GoldTint)
            .border(1.dp, GoldBorderBrush, shape)
            .clickable(onClick = onClick)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBox(Icons.Default.Cable, 54.dp)
            IconBox(Icons.Default.Cable, 54.dp)
        }
        Spacer(Modifier.height(12.dp))
        Text("الواجهات", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = NovaText)
        if (sub != null) Text(sub, fontSize = 12.sp, color = Gold2)
    }
}

// ---------- دائرة الفحص ----------

@Composable
private fun ScanCircle(scanning: Boolean, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "scan")
    val slow by inf.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "slow"
    )
    val ring by inf.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(30000, easing = LinearEasing)), label = "ring"
    )
    val fast by inf.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)), label = "fast"
    )

    Box(
        Modifier
            .fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val r = 85.dp.toPx()
                rotate(slow, c) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            listOf(Gold3, Gold1, Color(0xFFFFF6DC), Gold2, Gold3), center = c
                        ),
                        radius = r, center = c
                    )
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF241D10), NovaBg),
                        center = Offset(c.x, c.y - r * 0.44f), radius = r * 1.3f
                    ),
                    radius = r - 3.dp.toPx(), center = c
                )
                rotate(-ring, c) {
                    drawCircle(
                        Gold2.copy(alpha = 0.35f), radius = r + 11.dp.toPx(), center = c,
                        style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
                    )
                }
                if (scanning) {
                    rotate(fast, c) {
                        val rr = r - 8.dp.toPx()
                        drawArc(
                            Gold1, startAngle = 0f, sweepAngle = 80f, useCenter = false,
                            topLeft = Offset(c.x - rr, c.y - rr), size = Size(rr * 2, rr * 2),
                            style = Stroke(4.dp.toPx())
                        )
                    }
                }
            }
            Text(
                if (scanning) "جارٍ الفحص…" else "البحث عن المشاكل",
                Modifier.width(118.dp),
                textAlign = TextAlign.Center,
                fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 27.sp,
                color = Gold1
            )
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 4.dp, bottom = 2.dp)
                    .size(56.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(GoldBrush)
                    .border(3.dp, NovaBg, RoundedCornerShape(19.dp)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.Search, null, Modifier.size(27.dp), tint = NovaInk) }
        }
    }
}

// ---------- الأوراق السفلية ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF11131A),
        contentColor = NovaText
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            content = content
        )
    }
}

@Composable
private fun FindingsSheet(list: List<Finding>, onClose: () -> Unit) {
    Sheet(onClose) {
        Text("نتيجة الفحص", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        if (list.isEmpty()) {
            Text("لم يُعثر على مشاكل", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Gold1)
        } else {
            list.forEach { f ->
                val c = when (f.level) {
                    2 -> NovaRed
                    1 -> NovaAmber
                    else -> NovaGreen
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 7.dp).size(9.dp).clip(CircleShape).background(c))
                    Spacer(Modifier.width(12.dp))
                    Text(f.text, fontSize = 14.sp, lineHeight = 22.sp)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "تم فحص: المعالج، الذاكرة، التخزين، الحرارة (إن توفّرت)، المنافذ، مشتركي PPP، الإنترنت، الـ DNS.",
            fontSize = 11.sp, color = NovaMuted, lineHeight = 17.sp
        )
    }
}

@Composable
private fun IfacesSheet(ds: DashState, onClose: () -> Unit) {
    Sheet(onClose) {
        Text("الواجهات", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        ds.ifaces.forEachIndexed { idx, i ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(9.dp).clip(CircleShape).background(
                        when {
                            i.disabled -> MaterialTheme.colorScheme.outline
                            i.running -> NovaGreen
                            else -> NovaRed
                        }
                    )
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    LText(i.name, 14, FontWeight.SemiBold, NovaText)
                    LText(i.type, 11, FontWeight.Normal, NovaMuted)
                }
                Column(horizontalAlignment = Alignment.End) {
                    LText("↓ ${fmtBits(i.rx)}", 12, FontWeight.Normal, NovaText)
                    LText("↑ ${fmtBits(i.tx)}", 12, FontWeight.Normal, NovaText)
                }
            }
        }
    }
}

private suspend fun backupFiles(api: RouterApi): List<Map<String, String>> =
    api.list("file").filter { it["name"].orEmpty().endsWith(".backup") }

@Composable
private fun BackupSheet(api: RouterApi, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<Map<String, String>>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var ok by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var restore by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            files = backupFiles(api)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            err = e.message ?: e.javaClass.simpleName
        }
        busy = false
    }

    Sheet(onClose) {
        Text("نسخة احتياطية / استعادة", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("تُحفظ النسخة على الراوتر نفسه (ملف .backup).", fontSize = 12.sp, color = NovaMuted)
        Spacer(Modifier.height(14.dp))
        ok?.let { Text(it, color = NovaGreen, fontSize = 13.sp, lineHeight = 20.sp); Spacer(Modifier.height(8.dp)) }
        err?.let { Text(it, color = NovaRed, fontSize = 13.sp, lineHeight = 20.sp); Spacer(Modifier.height(8.dp)) }

        Button(
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                busy = true; ok = null; err = null
                scope.launch {
                    val name = "nova-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    try {
                        api.run("system/backup/save", mapOf("name" to name, "dont-encrypt" to "yes"))
                        files = backupFiles(api)
                        if (files.any { it["name"] == "$name.backup" }) ok = "تم إنشاء النسخة $name.backup وظهرت في ملفات الراوتر."
                        else err = "أُرسل الأمر لكن النسخة لم تظهر في ملفات الراوتر. تحقق من الراوتر."
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        err = e.message ?: e.javaClass.simpleName
                    }
                    busy = false
                }
            }
        ) { Text(if (busy) "جارٍ العمل…" else "إنشاء نسخة احتياطية الآن") }

        Spacer(Modifier.height(16.dp))
        if (files.isEmpty() && !busy) {
            Text("لا توجد نسخ احتياطية على الراوتر.", fontSize = 13.sp, color = NovaMuted)
        }
        files.forEachIndexed { idx, f ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    LText(f["name"].orEmpty(), 13, FontWeight.SemiBold, NovaText)
                    LText(
                        listOfNotNull(
                            f["size"]?.toDoubleOrNull()?.let { fmtBytes(it) },
                            f["creation-time"]
                        ).joinToString("   "),
                        11, FontWeight.Normal, NovaMuted
                    )
                }
                TextButton(onClick = { restore = f["name"] }, enabled = !busy) {
                    Text("استعادة", color = NovaRed)
                }
            }
        }
    }

    restore?.let { name ->
        AlertDialog(
            onDismissRequest = { restore = null },
            title = { Text("استعادة النسخة؟") },
            text = {
                Text(
                    "ستُستبدل إعدادات الراوتر كلها بمحتوى $name ثم يعيد الراوتر التشغيل وينقطع الاتصال عدة دقائق.",
                    lineHeight = 22.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    restore = null
                    busy = true; ok = null; err = null
                    scope.launch {
                        try {
                            api.run("system/backup/load", mapOf("name" to name))
                            ok = "أُرسل أمر الاستعادة. سيعيد الراوتر التشغيل الآن؛ تحقق منه بعد دقائق."
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: IOException) {
                            ok = "انقطع الاتصال بعد إرسال الأمر، وهذا متوقع أثناء إعادة التشغيل. تحقق من الراوتر بعد دقائق."
                        } catch (e: Exception) {
                            err = e.message ?: e.javaClass.simpleName
                        }
                        busy = false
                    }
                }) { Text("استعادة", color = NovaRed) }
            },
            dismissButton = { TextButton(onClick = { restore = null }) { Text("إلغاء") } }
        )
    }
}
