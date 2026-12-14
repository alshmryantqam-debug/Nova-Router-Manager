package com.saifnet.routermanager.ui.alerts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saifnet.routermanager.data.alerts.AlertActionType
import com.saifnet.routermanager.data.alerts.AlertSeverity
import com.saifnet.routermanager.data.alerts.NetworkHealthSnapshot
import com.saifnet.routermanager.data.alerts.SmartAlert
import com.saifnet.routermanager.ui.theme.TacticalCard
import com.saifnet.routermanager.ui.theme.TacticalColors
import com.saifnet.routermanager.ui.theme.tactileClickable

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartAlertsScreen(
    viewModel: SmartAlertsViewModel
) {
    val state by viewModel.uiState.collectAsState()
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    var inspectedAlert by remember { mutableStateOf<SmartAlert?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearFeedback()
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            containerColor = TacticalColors.Obsidian,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = TacticalColors.GunmetalHigh,
                        contentColor = TacticalColors.TextHigh,
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF0A1222), TacticalColors.Obsidian)
                        )
                    )
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = 110.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. شريط القيادة العلوي (NOC Header + زر المراقبة الحية)
                    item {
                        NocCommandHeader(
                            lastUpdated = state.lastUpdated,
                            liveWatch = state.liveWatchEnabled,
                            isLoading = state.isLoading,
                            onToggleLive = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleLiveWatch()
                            },
                            onRefresh = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.refreshNow()
                            }
                        )
                    }

                    // 2. رسالة خطأ الاتصال إن وجدت
                    state.errorMessage?.let { err ->
                        item {
                            TacticalCard(
                                accentColor = TacticalColors.CrimsonThreat,
                                containerColor = TacticalColors.CrimsonThreat.copy(alpha = 0.12f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = TacticalColors.CrimsonThreat,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = err,
                                        color = TacticalColors.TextHigh,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }

                    // 3. بانر طوارئ سقوط السيكتور / الانقطاع الجماعي
                    if (state.health.massOutageDetected) {
                        item {
                            MassOutageBanner(droppedCount = state.health.massOutageUsers)
                        }
                    }

                    // 4. لوحة التليميتري والعداد الدائري المرسومة على Canvas
                    item {
                        TacticalTelemetryDeck(
                            health = state.health,
                            selectedFilter = state.selectedFilter,
                            onFilterClick = { severity ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleFilter(severity)
                            }
                        )
                    }

                    // 5. شريط البحث الفوري + فلاتر سريعة
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            TacticalSearchBar(
                                query = state.searchQuery,
                                onQueryChange = viewModel::updateSearchQuery
                            )

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    TacticalFilterPill(
                                        label = "الكل (${state.visibleAlerts.size})",
                                        selected = state.selectedFilter == null,
                                        accent = TacticalColors.CyanTelemetry,
                                        onClick = { viewModel.toggleFilter(null) }
                                    )
                                }
                                items(AlertSeverity.entries) { severity ->
                                    TacticalFilterPill(
                                        label = severity.label,
                                        selected = state.selectedFilter == severity,
                                        accent = severityColor(severity),
                                        onClick = { viewModel.toggleFilter(severity) }
                                    )
                                }
                            }
                        }
                    }

                    // 6. قائمة الحوادث الذكية أو حالة الاستقرار
                    if (state.isLoading && state.alerts.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(
                                        color = TacticalColors.CyanTelemetry,
                                        strokeWidth = 3.dp
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        "جاري فحص سجل الراوتر وتحليل الأنماط...",
                                        color = TacticalColors.TextMid,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    } else if (state.visibleAlerts.isEmpty()) {
                        item { HealthyNocState() }
                    } else {
                        items(state.visibleAlerts, key = { it.id }) { alert ->
                            IncidentTacticalCard(
                                alert = alert,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    inspectedAlert = alert
                                }
                            )
                        }
                    }
                }

                // 7. نافذة التحقيق والتنفيذ المباشر (Forensic BottomSheet)
                inspectedAlert?.let { alert ->
                    ModalBottomSheet(
                        onDismissRequest = { inspectedAlert = null },
                        sheetState = sheetState,
                        containerColor = TacticalColors.GunmetalHigh,
                        contentColor = TacticalColors.TextHigh,
                        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                    ) {
                        ForensicActionSheet(
                            alert = alert,
                            isExecuting = state.isExecutingAction,
                            onCopyRaw = {
                                clipboard.setText(AnnotatedString(alert.rawMessage))
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onBlockIp24h = { ip ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.blockIp(ip, "24h")
                                inspectedAlert = null
                            },
                            onBlockIpPermanent = { ip ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.blockIp(ip, null)
                                inspectedAlert = null
                            },
                            onKickPppoe = { user ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.kickPppoe(user)
                                inspectedAlert = null
                            },
                            onInspectIface = { iface ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.inspectInterface(iface)
                                inspectedAlert = null
                            },
                            onDismissIncident = {
                                viewModel.acknowledgeAlert(alert.id)
                                inspectedAlert = null
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NocCommandHeader(
    lastUpdated: String,
    liveWatch: Boolean,
    isLoading: Boolean,
    onToggleLive: () -> Unit,
    onRefresh: () -> Unit
) {
    val pulseTransition = rememberInfiniteTransition(label = "radarPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    if (liveWatch) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(TacticalColors.EmeraldLive.copy(alpha = 0.28f))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (liveWatch) TacticalColors.EmeraldLive else TacticalColors.TextMuted)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "رادار التنبيهات",
                    color = TacticalColors.TextHigh,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "SYNC $lastUpdated  •  ${if (liveWatch) "مراقبة حية 10s" else "وضع يدوي"}",
                color = TacticalColors.TextMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // زر تشغيل/إيقاف المراقبة الحية
            Surface(
                modifier = Modifier.tactileClickable(onClick = onToggleLive),
                shape = RoundedCornerShape(12.dp),
                color = if (liveWatch) TacticalColors.EmeraldLive.copy(alpha = 0.14f) else TacticalColors.Gunmetal,
                border = BorderStroke(
                    1.dp,
                    if (liveWatch) TacticalColors.EmeraldLive.copy(alpha = 0.6f) else TacticalColors.SteelBorder
                )
            ) {
                Text(
                    text = if (liveWatch) "LIVE" else "PAUSED",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    color = if (liveWatch) TacticalColors.EmeraldLive else TacticalColors.TextMid,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
            }

            // زر الفحص الفوري
            Surface(
                modifier = Modifier.tactileClickable(onClick = onRefresh),
                shape = RoundedCornerShape(12.dp),
                color = TacticalColors.GunmetalHigh,
                border = BorderStroke(1.dp, TacticalColors.SteelBorder)
            ) {
                Box(
                    modifier = Modifier.padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = TacticalColors.CyanTelemetry
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "تحديث",
                            tint = TacticalColors.CyanTelemetry,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * لوحة التليميتري: عداد استقرار دائري Canvas + مخطط ضغط 16 عمود + عدادات KPI تفاعلية
 */
@Composable
private fun TacticalTelemetryDeck(
    health: NetworkHealthSnapshot,
    selectedFilter: AlertSeverity?,
    onFilterClick: (AlertSeverity) -> Unit
) {
    val scoreColor = when {
        health.stabilityScore >= 85 -> TacticalColors.EmeraldLive
        health.stabilityScore >= 55 -> TacticalColors.AmberSecurity
        else -> TacticalColors.CrimsonThreat
    }

    val animatedSweep by animateFloatAsState(
        targetValue = (health.stabilityScore / 100f) * 260f,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "gaugeSweep"
    )

    TacticalCard(accentColor = scoreColor) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // عداد دائري تكتيكي مرسوم على Canvas
                Box(
                    modifier = Modifier.size(102.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 9.dp.toPx()
                        val pad = stroke / 2f
                        val arcSize = Size(size.width - stroke, size.height - stroke)

                        // المسار الخلفي
                        drawArc(
                            color = TacticalColors.SteelBorder.copy(alpha = 0.45f),
                            startAngle = 140f,
                            sweepAngle = 260f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )

                        // هالة التوهج
                        drawArc(
                            color = scoreColor.copy(alpha = 0.22f),
                            startAngle = 140f,
                            sweepAngle = animatedSweep,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = stroke + 6.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // القوس النشط
                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(scoreColor.copy(alpha = 0.7f), scoreColor, Color.White)
                            ),
                            startAngle = 140f,
                            sweepAngle = animatedSweep,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${health.stabilityScore}%",
                            color = TacticalColors.TextHigh,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "STABILITY",
                            color = TacticalColors.TextMuted,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                // الحالة + مخطط أعمدة التذبذب الحي (Canvas)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = health.statusLabel,
                        color = scoreColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "نبض الأحداث الحرجة بالسجل",
                        color = TacticalColors.TextMuted,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                    ) {
                        val bars = health.activityBuckets
                        val count = bars.size.coerceAtLeast(1)
                        val gap = 4.dp.toPx()
                        val barWidth = (size.width - gap * (count - 1)) / count
                        bars.forEachIndexed { idx, value ->
                            val barH = (size.height * value).coerceAtLeast(4.dp.toPx())
                            val x = idx * (barWidth + gap)
                            val y = size.height - barH
                            val barColor = when {
                                value >= 0.75f -> TacticalColors.CrimsonThreat
                                value >= 0.45f -> TacticalColors.AmberSecurity
                                else -> TacticalColors.CyanTelemetry.copy(alpha = 0.55f)
                            }
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(x, y),
                                size = Size(barWidth, barH),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = TacticalColors.SteelBorder.copy(alpha = 0.4f))
            Spacer(modifier = Modifier.height(12.dp))

            // مصفوفة العدادات السريعة القابلة للفلترة
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MiniKpiTile(
                    modifier = Modifier.weight(1f),
                    label = "حرج",
                    value = health.criticalCount,
                    accent = TacticalColors.CrimsonThreat,
                    selected = selectedFilter == AlertSeverity.CRITICAL,
                    onClick = { onFilterClick(AlertSeverity.CRITICAL) }
                )
                MiniKpiTile(
                    modifier = Modifier.weight(1f),
                    label = "أمان",
                    value = health.securityCount,
                    accent = TacticalColors.AmberSecurity,
                    selected = selectedFilter == AlertSeverity.SECURITY,
                    onClick = { onFilterClick(AlertSeverity.SECURITY) }
                )
                MiniKpiTile(
                    modifier = Modifier.weight(1f),
                    label = "تقطيع",
                    value = health.flappingCount,
                    accent = TacticalColors.VioletFlap,
                    selected = selectedFilter == AlertSeverity.FLAPPING,
                    onClick = { onFilterClick(AlertSeverity.FLAPPING) }
                )
                MiniKpiTile(
                    modifier = Modifier.weight(1f),
                    label = "نظام",
                    value = health.systemCount,
                    accent = TacticalColors.CyanTelemetry,
                    selected = selectedFilter == AlertSeverity.SYSTEM,
                    onClick = { onFilterClick(AlertSeverity.SYSTEM) }
                )
            }
        }
    }
}

@Composable
private fun MiniKpiTile(
    modifier: Modifier,
    label: String,
    value: Int,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.tactileClickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accent.copy(alpha = 0.2f) else TacticalColors.Carbon,
        border = BorderStroke(1.dp, if (selected) accent else TacticalColors.SteelBorder.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value.toString(),
                color = if (value > 0) accent else TacticalColors.TextMuted,
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = label,
                color = TacticalColors.TextMid,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun MassOutageBanner(droppedCount: Int) {
    TacticalCard(
        accentColor = TacticalColors.CrimsonThreat,
        containerColor = Color(0xFF280D16)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(TacticalColors.CrimsonThreat.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = TacticalColors.CrimsonThreat,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = "إنذار هبوط سيكتور / انقطاع جماعي",
                    color = TacticalColors.CrimsonThreat,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "فصل $droppedCount مشترك PPPoE بشكل متزامن — افحص برج البث أو سويتش التغذية فوراً",
                    color = TacticalColors.TextHigh,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun TacticalSearchBar(
    query: String,
    onQueryChange: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(TacticalColors.Carbon)
            .border(1.dp, TacticalColors.SteelBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = TacticalColors.TextMuted,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = "ابحث باسم مشترك، IP، منفذ (مثال: ether3)...",
                    color = TacticalColors.TextMuted,
                    fontSize = 13.sp
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = TacticalColors.TextHigh,
                    fontSize = 13.sp
                ),
                cursorBrush = SolidColor(TacticalColors.CyanTelemetry),
                modifier = Modifier.fillMaxWidth()
            )
        }
        AnimatedVisibility(visible = query.isNotEmpty()) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "مسح",
                tint = TacticalColors.TextMid,
                modifier = Modifier
                    .size(18.dp)
                    .tactileClickable { onQueryChange("") }
            )
        }
    }
}

@Composable
private fun TacticalFilterPill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.tactileClickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent.copy(alpha = 0.22f) else TacticalColors.Gunmetal,
        border = BorderStroke(1.dp, if (selected) accent else TacticalColors.SteelBorder)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            color = if (selected) TacticalColors.TextHigh else TacticalColors.TextMid,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun IncidentTacticalCard(
    alert: SmartAlert,
    onClick: () -> Unit
) {
    val accent = severityColor(alert.severity)

    TacticalCard(
        accentColor = accent,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(accent)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = severityIcon(alert.severity),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = alert.title,
                            color = TacticalColors.TextHigh,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (alert.repeatCount > 1) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = accent.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = "×${alert.repeatCount}",
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = alert.subtitle,
                    color = TacticalColors.TextMid,
                    fontSize = 12.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        alert.entityTag?.let { tag ->
                            MonoBadge(text = tag, color = TacticalColors.CyanTelemetry)
                        }
                        alert.vectorTag?.let { vec ->
                            MonoBadge(text = vec, color = accent)
                        }
                    }

                    Text(
                        text = alert.time,
                        color = TacticalColors.TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@Composable
private fun MonoBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(TacticalColors.Obsidian)
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(7.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ForensicActionSheet(
    alert: SmartAlert,
    isExecuting: Boolean,
    onCopyRaw: () -> Unit,
    onBlockIp24h: (String) -> Unit,
    onBlockIpPermanent: (String) -> Unit,
    onKickPppoe: (String) -> Unit,
    onInspectIface: (String) -> Unit,
    onDismissIncident: () -> Unit
) {
    val accent = severityColor(alert.severity)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = severityIcon(alert.severity),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = alert.title,
                    color = TacticalColors.TextHigh,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black
                )
            }
            if (isExecuting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = TacticalColors.CyanTelemetry
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(text = alert.subtitle, color = TacticalColors.TextMid, fontSize = 13.5.sp)

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "السجل الجنائي المجمّع (${alert.history.size.coerceAtLeast(1)} حدث)",
            color = TacticalColors.TextMuted,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(TacticalColors.Obsidian)
                .border(1.dp, TacticalColors.SteelBorder, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val lines = if (alert.history.isNotEmpty()) alert.history else listOf()
                if (lines.isEmpty()) {
                    Text(
                        text = "[${alert.time}] ${alert.rawMessage}",
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                } else {
                    lines.forEach { entry ->
                        Text(
                            text = "[${entry.time}] ${entry.message}",
                            color = Color(0xFFCBD5E1),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // أزرار التنفيذ المباشر على الراوتر حسب نوع الحادث
        val tag = alert.entityTag
        when (alert.actionType) {
            AlertActionType.BLOCK_IP -> if (tag != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onBlockIp24h(tag) },
                        enabled = !isExecuting,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.AmberSecurity)
                    ) {
                        Text("حظر 24 ساعة", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onBlockIpPermanent(tag) },
                        enabled = !isExecuting,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.CrimsonThreat)
                    ) {
                        Text("حظر دائم", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            AlertActionType.KICK_PPPOE -> if (tag != null) {
                Button(
                    onClick = { onKickPppoe(tag) },
                    enabled = !isExecuting,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.VioletFlap)
                ) {
                    Text("فصل الجلسة وإعادة ربط ($tag)", color = Color.White, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            AlertActionType.INSPECT_INTERFACE -> if (tag != null) {
                Button(
                    onClick = { onInspectIface(tag) },
                    enabled = !isExecuting,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.CyanTelemetry)
                ) {
                    Text("فحص حالة المنفذ $tag الآن", color = Color.Black, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            AlertActionType.NONE -> Unit
        }

        // أزرار النسخ والأرشفة
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onCopyRaw,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, TacticalColors.SteelBorder)
            ) {
                Text("نسخ الدليل", color = TacticalColors.TextHigh)
            }
            OutlinedButton(
                onClick = onDismissIncident,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, TacticalColors.EmeraldLive.copy(alpha = 0.6f))
            ) {
                Text("تمت المعالجة", color = TacticalColors.EmeraldLive, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HealthyNocState() {
    TacticalCard(accentColor = TacticalColors.EmeraldLive) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 36.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(TacticalColors.EmeraldLive.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = TacticalColors.EmeraldLive,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "الرادار نظيف — الشبكة مستقرة",
                color = TacticalColors.TextHigh,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "لا توجد انقطاعات أو محاولات اختراق مطابقة لبحثك",
                color = TacticalColors.TextMid,
                fontSize = 12.5.sp
            )
        }
    }
}

private fun severityColor(severity: AlertSeverity): Color = when (severity) {
    AlertSeverity.CRITICAL -> TacticalColors.CrimsonThreat
    AlertSeverity.SECURITY -> TacticalColors.AmberSecurity
    AlertSeverity.FLAPPING -> TacticalColors.VioletFlap
    AlertSeverity.SYSTEM -> TacticalColors.CyanTelemetry
}

private fun severityIcon(severity: AlertSeverity): ImageVector = when (severity) {
    AlertSeverity.CRITICAL -> Icons.Rounded.Warning
    AlertSeverity.SECURITY -> Icons.Rounded.Lock
    AlertSeverity.FLAPPING -> Icons.Rounded.Refresh
    AlertSeverity.SYSTEM -> Icons.Rounded.Info
}
