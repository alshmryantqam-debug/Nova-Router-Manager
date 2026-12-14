package com.saifnet.routermanager

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.saifnet.routermanager.data.alerts.RouterConnectionConfig
import com.saifnet.routermanager.ui.alerts.SmartAlertsScreen
import com.saifnet.routermanager.ui.alerts.SmartAlertsViewModel
import com.saifnet.routermanager.ui.components.MainNavTab
import com.saifnet.routermanager.ui.components.TacticalFloatingBottomBar
import com.saifnet.routermanager.ui.theme.TacticalCard
import com.saifnet.routermanager.ui.theme.TacticalColors
import com.saifnet.routermanager.ui.theme.tactileClickable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.math.max

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.statusBarColor = AndroidColor.parseColor("#05080F")
        @Suppress("DEPRECATION")
        window.navigationBarColor = AndroidColor.parseColor("#05080F")

        setContent {
            val darkScheme = darkColorScheme(
                primary = TacticalColors.CyanTelemetry,
                secondary = TacticalColors.EmeraldLive,
                background = TacticalColors.Obsidian,
                surface = TacticalColors.Gunmetal,
                error = TacticalColors.CrimsonThreat,
                onBackground = TacticalColors.TextHigh,
                onSurface = TacticalColors.TextHigh
            )
            MaterialTheme(colorScheme = darkScheme) {
                SaifNocApplicationRoot()
            }
        }
    }
}

// =========================================================================
// نماذج البيانات وحفظ الإعدادات (Persistence + Core Telemetry Models)
// =========================================================================

private data class SavedRouterPrefs(
    val host: String = "192.168.88.1",
    val port: Int = 443,
    val useHttps: Boolean = true,
    val username: String = "admin",
    val password: String = "",
    val wanInterface: String = "ether1"
) {
    fun toConfig(): RouterConnectionConfig = RouterConnectionConfig(
        host = host.trim(),
        port = port,
        useHttps = useHttps,
        username = username.trim(),
        password = password
    )
}

private data class DashboardTelemetry(
    val identity: String = "SAIF.NET CORE",
    val boardName: String = "MikroTik RouterOS",
    val version: String = "--",
    val uptime: String = "--",
    val cpuLoad: Int = 0,
    val ramUsagePercent: Int = 0,
    val ramUsedMb: Long = 0,
    val ramTotalMb: Long = 0,
    val activePppoeCount: Int = 0,
    val totalSecretsCount: Int = 0,
    val rxMbps: Float = 0f,
    val txMbps: Float = 0f,
    val rxHistory: List<Float> = List(24) { 0f },
    val txHistory: List<Float> = List(24) { 0f },
    val isConnected: Boolean = false,
    val errorText: String? = null
)

private data class PppoeSubscriber(
    val username: String,
    val secretId: String?,
    val activeId: String?,
    val isOnline: Boolean,
    val isDisabled: Boolean,
    val profile: String,
    val ipAddress: String,
    val callerId: String,
    val uptime: String,
    val comment: String
)

private object RouterPrefsStore {
    private const val PREF_NAME = "saif_noc_router_prefs"

    fun load(context: Context): SavedRouterPrefs {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return SavedRouterPrefs(
            host = sp.getString("host", "192.168.88.1") ?: "192.168.88.1",
            port = sp.getInt("port", 443),
            useHttps = sp.getBoolean("useHttps", true),
            username = sp.getString("username", "admin") ?: "admin",
            password = sp.getString("password", "") ?: "",
            wanInterface = sp.getString("wanInterface", "ether1") ?: "ether1"
        )
    }

    fun save(context: Context, prefs: SavedRouterPrefs) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString("host", prefs.host.trim())
            .putInt("port", prefs.port)
            .putBoolean("useHttps", prefs.useHttps)
            .putString("username", prefs.username.trim())
            .putString("password", prefs.password)
            .putString("wanInterface", prefs.wanInterface.trim().ifEmpty { "ether1" })
            .apply()
    }
}

// =========================================================================
// عميل REST API المركزي للداشبورد والمشتركين والتحكم بالراوتر
// =========================================================================

private object CoreRouterRestClient {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient by lazy {
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        )
        val ssl = SSLContext.getInstance("TLS").apply { init(null, trustAll, SecureRandom()) }
        OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, trustAll[0] as X509TrustManager)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private fun get(config: RouterConnectionConfig, path: String): String {
        val req = Request.Builder()
            .url("${config.baseUrl}$path")
            .header("Authorization", Credentials.basic(config.username, config.password))
            .get()
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IllegalStateException("خطأ راوتر (${res.code})")
            return body
        }
    }

    private fun post(config: RouterConnectionConfig, path: String, json: String): String {
        val req = Request.Builder()
            .url("${config.baseUrl}$path")
            .header("Authorization", Credentials.basic(config.username, config.password))
            .post(json.toRequestBody(jsonType))
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IllegalStateException("فشل الأمر (${res.code})")
            return body
        }
    }

    private fun patch(config: RouterConnectionConfig, path: String, json: String): String {
        val req = Request.Builder()
            .url("${config.baseUrl}$path")
            .header("Authorization", Credentials.basic(config.username, config.password))
            .patch(json.toRequestBody(jsonType))
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IllegalStateException("فشل التعديل (${res.code})")
            return body
        }
    }

    suspend fun fetchDashboard(
        config: RouterConnectionConfig,
        wanInterface: String,
        prevRx: List<Float>,
        prevTx: List<Float>
    ): Result<DashboardTelemetry> = withContext(Dispatchers.IO) {
        runCatching {
            val resObj = JSONObject(get(config, "/rest/system/resource"))
            val identityObj = runCatching { JSONObject(get(config, "/rest/system/identity")) }.getOrNull()
            val activeArr = runCatching { JSONArray(get(config, "/rest/ppp/active")) }.getOrNull()
            val secretArr = runCatching { JSONArray(get(config, "/rest/ppp/secret")) }.getOrNull()

            var rxMbps = 0f
            var txMbps = 0f
            runCatching {
                val payload = JSONObject()
                    .put("interface", wanInterface.ifBlank { "ether1" })
                    .put("once", "")
                val trafficArr = JSONArray(post(config, "/rest/interface/monitor-traffic", payload.toString()))
                if (trafficArr.length() > 0) {
                    val t = trafficArr.getJSONObject(0)
                    val rxBps = t.optString("rx-bits-per-second", "0").toDoubleOrNull() ?: 0.0
                    val txBps = t.optString("tx-bits-per-second", "0").toDoubleOrNull() ?: 0.0
                    rxMbps = (rxBps / 1_000_000.0).toFloat()
                    txMbps = (txBps / 1_000_000.0).toFloat()
                }
            }

            val totalMem = resObj.optString("total-memory", "1").toLongOrNull()?.coerceAtLeast(1L) ?: 1L
            val freeMem = resObj.optString("free-memory", "0").toLongOrNull() ?: 0L
            val usedMem = (totalMem - freeMem).coerceAtLeast(0L)
            val ramPct = ((usedMem.toDouble() / totalMem.toDouble()) * 100.0).toInt().coerceIn(0, 100)

            DashboardTelemetry(
                identity = identityObj?.optString("name")?.ifBlank { "SAIF.NET CORE" } ?: "SAIF.NET CORE",
                boardName = resObj.optString("board-name", "MikroTik"),
                version = resObj.optString("version", "--"),
                uptime = resObj.optString("uptime", "--"),
                cpuLoad = resObj.optString("cpu-load", "0").toIntOrNull()?.coerceIn(0, 100) ?: 0,
                ramUsagePercent = ramPct,
                ramUsedMb = usedMem / (1024 * 1024),
                ramTotalMb = totalMem / (1024 * 1024),
                activePppoeCount = activeArr?.length() ?: 0,
                totalSecretsCount = secretArr?.length() ?: 0,
                rxMbps = rxMbps,
                txMbps = txMbps,
                rxHistory = (prevRx.drop(1) + rxMbps),
                txHistory = (prevTx.drop(1) + txMbps),
                isConnected = true,
                errorText = null
            )
        }
    }

    suspend fun fetchPppoeSubscribers(config: RouterConnectionConfig): Result<List<PppoeSubscriber>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val activeArr = JSONArray(get(config, "/rest/ppp/active"))
                val secretArr = JSONArray(get(config, "/rest/ppp/secret"))

                val activeMap = mutableMapOf<String, JSONObject>()
                for (i in 0 until activeArr.length()) {
                    val o = activeArr.optJSONObject(i) ?: continue
                    val name = o.optString("name")
                    if (name.isNotBlank()) activeMap[name] = o
                }

                val merged = mutableListOf<PppoeSubscriber>()
                val seen = mutableSetOf<String>()

                for (i in 0 until secretArr.length()) {
                    val s = secretArr.optJSONObject(i) ?: continue
                    val name = s.optString("name")
                    if (name.isBlank()) continue
                    seen.add(name)
                    val act = activeMap[name]
                    merged.add(
                        PppoeSubscriber(
                            username = name,
                            secretId = s.optString(".id").ifBlank { null },
                            activeId = act?.optString(".id")?.ifBlank { null },
                            isOnline = act != null,
                            isDisabled = s.optString("disabled") == "true",
                            profile = s.optString("profile", "default"),
                            ipAddress = act?.optString("address")?.ifBlank { "--" } ?: "--",
                            callerId = act?.optString("caller-id")?.ifBlank { "--" }
                                ?: s.optString("caller-id", "--").ifBlank { "--" },
                            uptime = act?.optString("uptime")?.ifBlank { "غير متصل" } ?: "غير متصل",
                            comment = s.optString("comment", "")
                        )
                    )
                }

                // أي جلسة نشطة غير موجودة في Secrets (مثل Radius)
                activeMap.forEach { (name, act) ->
                    if (name !in seen) {
                        merged.add(
                            PppoeSubscriber(
                                username = name,
                                secretId = null,
                                activeId = act.optString(".id").ifBlank { null },
                                isOnline = true,
                                isDisabled = false,
                                profile = "Active",
                                ipAddress = act.optString("address", "--"),
                                callerId = act.optString("caller-id", "--"),
                                uptime = act.optString("uptime", "--"),
                                comment = ""
                            )
                        )
                    }
                }

                merged.sortedWith(compareByDescending<PppoeSubscriber> { it.isOnline }.thenBy { it.username.lowercase() })
            }
        }

    suspend fun kickActiveSession(config: RouterConnectionConfig, activeId: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                post(config, "/rest/ppp/active/remove", JSONObject().put(".id", activeId).toString())
                "تم فصل الجلسة وإجبار المشترك على إعادة الاتصال"
            }
        }

    suspend fun setSecretDisabled(
        config: RouterConnectionConfig,
        secretId: String,
        disable: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            patch(
                config,
                "/rest/ppp/secret/$secretId",
                JSONObject().put("disabled", if (disable) "true" else "false").toString()
            )
            if (disable) "تم إيقاف الاشتراك بنجاح" else "تم إعادة تفعيل الاشتراك بنجاح"
        }
    }

    suspend fun rebootRouter(config: RouterConnectionConfig): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                post(config, "/rest/system/reboot", "{}")
                "تم إرسال أمر إعادة تشغيل الراوتر"
            }
        }
}

// =========================================================================
// الغلاف الرئيسي للتطبيق (Root Navigation + Live State Orchestration)
// =========================================================================

@Composable
private fun SaifNocApplicationRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val alertsViewModel: SmartAlertsViewModel = viewModel()
    val alertsState by alertsViewModel.uiState.collectAsState()

    var routerPrefs by remember { mutableStateOf(RouterPrefsStore.load(context)) }
    var currentTab by remember { mutableStateOf(MainNavTab.DASHBOARD) }
    var telemetry by remember { mutableStateOf(DashboardTelemetry()) }
    var subscribers by remember { mutableStateOf<List<PppoeSubscriber>>(emptyList()) }
    var subsLoading by remember { mutableStateOf(false) }
    var subsError by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    fun showToast(msg: String) {
        scope.launch {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    // ربط رادار التنبيهات تلقائياً عند تغيير إعدادات الراوتر
    LaunchedEffect(routerPrefs) {
        val cfg = routerPrefs.toConfig()
        alertsViewModel.attachRouter(cfg)
    }

    // نبض التليميتري الحي للداشبورد كل 3 ثوانٍ عندما تكون الشاشة الرئيسية مفتوحة
    LaunchedEffect(routerPrefs, currentTab) {
        val cfg = routerPrefs.toConfig()
        while (isActive) {
            if (currentTab == MainNavTab.DASHBOARD) {
                CoreRouterRestClient.fetchDashboard(
                    config = cfg,
                    wanInterface = routerPrefs.wanInterface,
                    prevRx = telemetry.rxHistory,
                    prevTx = telemetry.txHistory
                ).onSuccess { fresh ->
                    telemetry = fresh
                }.onFailure { err ->
                    telemetry = telemetry.copy(
                        isConnected = false,
                        errorText = err.message ?: "تعذر الاتصال بالراوتر"
                    )
                }
            }
            delay(3_000L)
        }
    }

    fun reloadSubscribers() {
        scope.launch {
            subsLoading = true
            subsError = null
            CoreRouterRestClient.fetchPppoeSubscribers(routerPrefs.toConfig())
                .onSuccess { list ->
                    subscribers = list
                    subsLoading = false
                }
                .onFailure { err ->
                    subsError = err.message ?: "فشل تحميل قائمة المشتركين"
                    subsLoading = false
                }
        }
    }

    // تحميل المشتركين تلقائياً عند دخول التبويب
    LaunchedEffect(currentTab, routerPrefs) {
        if (currentTab == MainNavTab.SUBSCRIBERS) {
            reloadSubscribers()
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(TacticalColors.Obsidian)
                .statusBarsPadding()
                .navigationBarsPadding(),
            containerColor = TacticalColors.Obsidian,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = 86.dp)
                ) { data ->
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
            ) {
                Crossfade(
                    targetState = currentTab,
                    animationSpec = tween(220),
                    label = "tabCrossfade"
                ) { tab ->
                    when (tab) {
                        MainNavTab.DASHBOARD -> TacticalDashboardScreen(
                            telemetry = telemetry,
                            wanInterface = routerPrefs.wanInterface,
                            criticalAlertsCount = alertsState.unreadCriticalCount,
                            onManualRefresh = {
                                scope.launch {
                                    CoreRouterRestClient.fetchDashboard(
                                        config = routerPrefs.toConfig(),
                                        wanInterface = routerPrefs.wanInterface,
                                        prevRx = telemetry.rxHistory,
                                        prevTx = telemetry.txHistory
                                    ).onSuccess { telemetry = it }
                                        .onFailure {
                                            telemetry = telemetry.copy(
                                                isConnected = false,
                                                errorText = it.message
                                            )
                                        }
                                }
                            },
                            onOpenAlerts = { currentTab = MainNavTab.ALERTS },
                            onOpenSubscribers = { currentTab = MainNavTab.SUBSCRIBERS },
                            onOpenSettings = { currentTab = MainNavTab.SETTINGS }
                        )

                        MainNavTab.SUBSCRIBERS -> TacticalSubscribersScreen(
                            subscribers = subscribers,
                            isLoading = subsLoading,
                            errorText = subsError,
                            onRefresh = { reloadSubscribers() },
                            onKick = { sub ->
                                val actId = sub.activeId ?: return@TacticalSubscribersScreen
                                scope.launch {
                                    CoreRouterRestClient.kickActiveSession(routerPrefs.toConfig(), actId)
                                        .onSuccess {
                                            showToast(it)
                                            reloadSubscribers()
                                        }
                                        .onFailure { showToast(it.message ?: "فشل الفصل") }
                                }
                            },
                            onToggleDisable = { sub ->
                                val secId = sub.secretId ?: return@TacticalSubscribersScreen
                                scope.launch {
                                    CoreRouterRestClient.setSecretDisabled(
                                        routerPrefs.toConfig(),
                                        secId,
                                        !sub.isDisabled
                                    ).onSuccess {
                                        showToast(it)
                                        reloadSubscribers()
                                    }.onFailure { showToast(it.message ?: "فشل تعديل الحساب") }
                                }
                            }
                        )

                        MainNavTab.ALERTS -> SmartAlertsScreen(viewModel = alertsViewModel)

                        MainNavTab.SETTINGS -> TacticalRouterSettingsScreen(
                            currentPrefs = routerPrefs,
                            isConnected = telemetry.isConnected,
                            onSaveAndConnect = { newPrefs ->
                                RouterPrefsStore.save(context, newPrefs)
                                routerPrefs = newPrefs
                                showToast("تم حفظ بيانات الراوتر وجاري المزامنة...")
                                currentTab = MainNavTab.DASHBOARD
                            },
                            onRebootRouter = {
                                scope.launch {
                                    CoreRouterRestClient.rebootRouter(routerPrefs.toConfig())
                                        .onSuccess { showToast(it) }
                                        .onFailure { showToast(it.message ?: "فشل إرسال أمر إعادة التشغيل") }
                                }
                            }
                        )
                    }
                }

                // الشريط السفلي العائم الموحّد (بدون طرفية — مع شارة التنبيهات الحية)
                TacticalFloatingBottomBar(
                    selectedTab = currentTab,
                    criticalAlertsCount = alertsState.unreadCriticalCount,
                    onTabSelected = { currentTab = it },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

// =========================================================================
// 1. شاشة القيادة الرئيسية (Tactical Dashboard + Canvas Gauges & Live Graph)
// =========================================================================

@Composable
private fun TacticalDashboardScreen(
    telemetry: DashboardTelemetry,
    wanInterface: String,
    criticalAlertsCount: Int,
    onManualRefresh: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenSubscribers: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val pulseTransition = rememberInfiniteTransition(label = "dashPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A1222), TacticalColors.Obsidian))
            ),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // الهيدر
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(contentAlignment = Alignment.Center) {
                            if (telemetry.isConnected) {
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
                                    .background(
                                        if (telemetry.isConnected) TacticalColors.EmeraldLive
                                        else TacticalColors.CrimsonThreat
                                    )
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = telemetry.identity,
                            color = TacticalColors.TextHigh,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${telemetry.boardName}  •  v${telemetry.version}",
                        color = TacticalColors.TextMuted,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Surface(
                    modifier = Modifier.tactileClickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onManualRefresh()
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = TacticalColors.GunmetalHigh,
                    border = BorderStroke(1.dp, TacticalColors.SteelBorder)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "تحديث",
                        tint = TacticalColors.CyanTelemetry,
                        modifier = Modifier
                            .padding(9.dp)
                            .size(19.dp)
                    )
                }
            }
        }

        // تنبيه عدم الاتصال
        if (!telemetry.isConnected && telemetry.errorText != null) {
            item {
                TacticalCard(
                    accentColor = TacticalColors.CrimsonThreat,
                    containerColor = Color(0xFF260D15),
                    onClick = onOpenSettings
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = TacticalColors.CrimsonThreat,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "الراوتر غير متصل",
                                    color = TacticalColors.CrimsonThreat,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${telemetry.errorText} — اضغط لضبط الـ IP وكلمة المرور",
                                    color = TacticalColors.TextHigh,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = TacticalColors.TextMid,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // بطاقة العدادات الدائرية (CPU & RAM Canvas Gauges)
        item {
            TacticalCard(accentColor = TacticalColors.CyanTelemetry) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "حالة العتاد والموارد",
                            color = TacticalColors.TextHigh,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "UPTIME ${telemetry.uptime}",
                            color = TacticalColors.CyanTelemetry,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        GlowingArcGauge(
                            label = "المعالج CPU",
                            percent = telemetry.cpuLoad,
                            detail = "${telemetry.cpuLoad}% LOAD",
                            color = when {
                                telemetry.cpuLoad >= 80 -> TacticalColors.CrimsonThreat
                                telemetry.cpuLoad >= 55 -> TacticalColors.AmberSecurity
                                else -> TacticalColors.CyanTelemetry
                            }
                        )
                        GlowingArcGauge(
                            label = "الذاكرة RAM",
                            percent = telemetry.ramUsagePercent,
                            detail = "${telemetry.ramUsedMb}/${telemetry.ramTotalMb} MB",
                            color = when {
                                telemetry.ramUsagePercent >= 85 -> TacticalColors.CrimsonThreat
                                telemetry.ramUsagePercent >= 65 -> TacticalColors.AmberSecurity
                                else -> TacticalColors.EmeraldLive
                            }
                        )
                    }
                }
            }
        }

        // مخطط الترافيك الحي (Live Rx/Tx Sparkline Canvas)
        item {
            TacticalCard(accentColor = TacticalColors.EmeraldLive) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "نبض السحب والرفع الحي",
                                color = TacticalColors.TextHigh,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "المنفذ المراقب: $wanInterface",
                                color = TacticalColors.TextMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TrafficReadout(
                                tag = "RX",
                                mbps = telemetry.rxMbps,
                                color = TacticalColors.CyanTelemetry
                            )
                            TrafficReadout(
                                tag = "TX",
                                mbps = telemetry.txMbps,
                                color = TacticalColors.EmeraldLive
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    LiveDualTrafficCanvas(
                        rxPoints = telemetry.rxHistory,
                        txPoints = telemetry.txHistory,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                    )
                }
            }
        }

        // بطاقات الوصول السريع (المشتركين + التنبيهات الحرجة)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TacticalCard(
                    modifier = Modifier.weight(1f),
                    accentColor = TacticalColors.EmeraldLive,
                    onClick = onOpenSubscribers
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "متصلون PPPoE",
                            color = TacticalColors.TextMid,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = telemetry.activePppoeCount.toString(),
                            color = TacticalColors.EmeraldLive,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "من أصل ${telemetry.totalSecretsCount} مشترك",
                            color = TacticalColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                val alertAccent = if (criticalAlertsCount > 0) TacticalColors.CrimsonThreat else TacticalColors.CyanTelemetry
                TacticalCard(
                    modifier = Modifier.weight(1f),
                    accentColor = alertAccent,
                    onClick = onOpenAlerts
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "إنذارات حرجة",
                            color = TacticalColors.TextMid,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = criticalAlertsCount.toString(),
                            color = alertAccent,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = if (criticalAlertsCount > 0) "اضغط للفحص الفوري" else "الرادار مستقر",
                            color = TacticalColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlowingArcGauge(
    label: String,
    percent: Int,
    detail: String,
    color: Color
) {
    val sweep by animateFloatAsState(
        targetValue = (percent.coerceIn(0, 100) / 100f) * 250f,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "gaugeAnim"
    )

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(112.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 9.dp.toPx()
                val pad = stroke / 2f
                val arcSize = Size(size.width - stroke, size.height - stroke)

                drawArc(
                    color = TacticalColors.SteelBorder.copy(alpha = 0.45f),
                    startAngle = 145f,
                    sweepAngle = 250f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = color.copy(alpha = 0.22f),
                    startAngle = 145f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = Stroke(width = stroke + 6.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = color,
                    startAngle = 145f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$percent%",
                    color = TacticalColors.TextHigh,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = label,
                    color = TacticalColors.TextMuted,
                    fontSize = 10.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = detail,
            color = TacticalColors.TextMid,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun TrafficReadout(tag: String, mbps: Float, color: Color) {
    Column(horizontalAlignment = Alignment.End) {
        Text(
            text = tag,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = String.format(Locale.US, "%.1f Mbps", mbps),
            color = TacticalColors.TextHigh,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun LiveDualTrafficCanvas(
    rxPoints: List<Float>,
    txPoints: List<Float>,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(TacticalColors.Obsidian)
            .border(1.dp, TacticalColors.SteelBorder.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(vertical = 8.dp)
    ) {
        val maxVal = max(5f, max(rxPoints.maxOrNull() ?: 0f, txPoints.maxOrNull() ?: 0f) * 1.15f)
        val w = size.width
        val h = size.height

        // خطوط الشبكة الخلفية
        for (i in 1..3) {
            val y = h * (i / 4f)
            drawLine(
                color = TacticalColors.SteelBorder.copy(alpha = 0.3f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        fun drawSeries(points: List<Float>, lineColor: Color, fillArea: Boolean) {
            if (points.size < 2) return
            val stepX = w / (points.size - 1).toFloat()
            val path = Path()
            points.forEachIndexed { idx, v ->
                val x = idx * stepX
                val y = h - ((v / maxVal).coerceIn(0f, 1f) * h)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            if (fillArea) {
                val fillPath = Path().apply {
                    addPath(path)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
            }
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        drawSeries(txPoints, TacticalColors.EmeraldLive, fillArea = false)
        drawSeries(rxPoints, TacticalColors.CyanTelemetry, fillArea = true)
    }
}

// =========================================================================
// 2. شاشة إدارة مشتركي PPPoE (بحث فوري + تحكم عبر ModalBottomSheet)
// =========================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TacticalSubscribersScreen(
    subscribers: List<PppoeSubscriber>,
    isLoading: Boolean,
    errorText: String?,
    onRefresh: () -> Unit,
    onKick: (PppoeSubscriber) -> Unit,
    onToggleDisable: (PppoeSubscriber) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    var query by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf(0) } // 0 = الكل, 1 = متصل, 2 = مفصول
    var selectedSub by remember { mutableStateOf<PppoeSubscriber?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val filtered = remember(subscribers, query, filterMode) {
        val q = query.trim().lowercase()
        subscribers.filter { sub ->
            val matchStatus = when (filterMode) {
                1 -> sub.isOnline
                2 -> !sub.isOnline
                else -> true
            }
            val matchQuery = q.isEmpty() ||
                sub.username.lowercase().contains(q) ||
                sub.ipAddress.lowercase().contains(q) ||
                sub.callerId.lowercase().contains(q) ||
                sub.profile.lowercase().contains(q)
            matchStatus && matchQuery
        }
    }

    val onlineCount = remember(subscribers) { subscribers.count { it.isOnline } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1222), TacticalColors.Obsidian)))
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "مشتركو PPPoE",
                            color = TacticalColors.TextHigh,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = "متصل: $onlineCount  •  الإجمالي: ${subscribers.size}",
                            color = TacticalColors.TextMuted,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Surface(
                        modifier = Modifier.tactileClickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRefresh()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = TacticalColors.GunmetalHigh,
                        border = BorderStroke(1.dp, TacticalColors.SteelBorder)
                    ) {
                        Box(modifier = Modifier.padding(9.dp)) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = TacticalColors.CyanTelemetry
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = "تحديث",
                                    tint = TacticalColors.CyanTelemetry,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            // شريط البحث والفلاتر
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = TacticalColors.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    "ابحث باسم المشترك، IP، أو MAC...",
                                    color = TacticalColors.TextMuted,
                                    fontSize = 13.sp
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(color = TacticalColors.TextHigh, fontSize = 13.sp),
                                cursorBrush = SolidColor(TacticalColors.CyanTelemetry),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        AnimatedVisibility(visible = query.isNotEmpty()) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "مسح",
                                tint = TacticalColors.TextMid,
                                modifier = Modifier
                                    .size(18.dp)
                                    .tactileClickable { query = "" }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubFilterChip("الكل (${subscribers.size})", filterMode == 0, TacticalColors.CyanTelemetry) {
                            filterMode = 0
                        }
                        SubFilterChip("متصل ($onlineCount)", filterMode == 1, TacticalColors.EmeraldLive) {
                            filterMode = 1
                        }
                        SubFilterChip(
                            "غير متصل (${subscribers.size - onlineCount})",
                            filterMode == 2,
                            TacticalColors.CrimsonThreat
                        ) {
                            filterMode = 2
                        }
                    }
                }
            }

            if (errorText != null) {
                item {
                    TacticalCard(accentColor = TacticalColors.CrimsonThreat) {
                        Text(
                            text = errorText,
                            color = TacticalColors.CrimsonThreat,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (filtered.isEmpty() && !isLoading) {
                item {
                    TacticalCard(accentColor = TacticalColors.SteelBorder) {
                        Text(
                            text = "لا يوجد مشتركين مطابقين حالياً",
                            color = TacticalColors.TextMid,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }
            } else {
                items(filtered, key = { it.username }) { sub ->
                    val accent = when {
                        sub.isDisabled -> TacticalColors.AmberSecurity
                        sub.isOnline -> TacticalColors.EmeraldLive
                        else -> TacticalColors.SteelBorder
                    }
                    TacticalCard(
                        accentColor = accent,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectedSub = sub
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = sub.username,
                                        color = TacticalColors.TextHigh,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${sub.ipAddress}  •  ${sub.profile}",
                                        color = TacticalColors.TextMid,
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = when {
                                        sub.isDisabled -> "موقوف"
                                        sub.isOnline -> "متصل"
                                        else -> "فصل"
                                    },
                                    color = accent,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = sub.uptime,
                                    color = TacticalColors.TextMuted,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }

        // نافذة التحكم بالمشترك
        selectedSub?.let { sub ->
            ModalBottomSheet(
                onDismissRequest = { selectedSub = null },
                sheetState = sheetState,
                containerColor = TacticalColors.GunmetalHigh,
                contentColor = TacticalColors.TextHigh,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = sub.username,
                        color = TacticalColors.TextHigh,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "الباقة: ${sub.profile}  |  IP: ${sub.ipAddress}\nMAC: ${sub.callerId}  |  مدة الاتصال: ${sub.uptime}",
                        color = TacticalColors.TextMid,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    if (sub.isOnline && sub.activeId != null) {
                        Button(
                            onClick = {
                                onKick(sub)
                                selectedSub = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.VioletFlap)
                        ) {
                            Text("فصل الجلسة الآن (Kick)", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (sub.secretId != null) {
                        Button(
                            onClick = {
                                onToggleDisable(sub)
                                selectedSub = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (sub.isDisabled) TacticalColors.EmeraldLive else TacticalColors.CrimsonThreat
                            )
                        ) {
                            Text(
                                text = if (sub.isDisabled) "إعادة تفعيل الاشتراك" else "إيقاف / حجب الاشتراك",
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString("${sub.username} | ${sub.ipAddress} | ${sub.callerId}"))
                            selectedSub = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, TacticalColors.SteelBorder)
                    ) {
                        Text("نسخ بيانات المشترك", color = TacticalColors.TextHigh)
                    }
                }
            }
        }
    }
}

@Composable
private fun SubFilterChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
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

// =========================================================================
// 3. شاشة إعدادات الاتصال والتحكم بالراوتر (Router Control Deck)
// =========================================================================

@Composable
private fun TacticalRouterSettingsScreen(
    currentPrefs: SavedRouterPrefs,
    isConnected: Boolean,
    onSaveAndConnect: (SavedRouterPrefs) -> Unit,
    onRebootRouter: () -> Unit
) {
    var host by remember(currentPrefs) { mutableStateOf(currentPrefs.host) }
    var portText by remember(currentPrefs) { mutableStateOf(currentPrefs.port.toString()) }
    var useHttps by remember(currentPrefs) { mutableStateOf(currentPrefs.useHttps) }
    var username by remember(currentPrefs) { mutableStateOf(currentPrefs.username) }
    var password by remember(currentPrefs) { mutableStateOf(currentPrefs.password) }
    var wanInterface by remember(currentPrefs) { mutableStateOf(currentPrefs.wanInterface) }
    var showRebootDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1222), TacticalColors.Obsidian))),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "إعدادات اتصال الراوتر",
                        color = TacticalColors.TextHigh,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "RouterOS v7 REST API Direct Link",
                        color = TacticalColors.TextMuted,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Icon(
                    imageVector = if (isConnected) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = if (isConnected) TacticalColors.EmeraldLive else TacticalColors.AmberSecurity,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        item {
            TacticalCard(accentColor = TacticalColors.CyanTelemetry) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TacticalInputField(
                        label = "عنوان الراوتر (IP أو Host)",
                        value = host,
                        onValueChange = { host = it },
                        placeholder = "192.168.88.1"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            TacticalInputField(
                                label = "المنفذ (Port)",
                                value = portText,
                                onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                                placeholder = "443",
                                keyboardType = KeyboardType.Number
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("HTTPS", color = TacticalColors.TextMid, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            Switch(
                                checked = useHttps,
                                onCheckedChange = {
                                    useHttps = it
                                    if (portText == "443" && !it) portText = "80"
                                    if (portText == "80" && it) portText = "443"
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = TacticalColors.Obsidian,
                                    checkedTrackColor = TacticalColors.CyanTelemetry
                                )
                            )
                        }
                    }

                    TacticalInputField(
                        label = "اسم المستخدم (API User)",
                        value = username,
                        onValueChange = { username = it },
                        placeholder = "admin"
                    )

                    TacticalInputField(
                        label = "كلمة المرور",
                        value = password,
                        onValueChange = { password = it },
                        placeholder = "••••••••",
                        isPassword = true
                    )

                    TacticalInputField(
                        label = "منفذ التغذية للرسم البياني (WAN)",
                        value = wanInterface,
                        onValueChange = { wanInterface = it },
                        placeholder = "ether1 أو sfp-sfpplus1"
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Button(
                        onClick = {
                            val parsedPort = portText.toIntOrNull() ?: if (useHttps) 443 else 80
                            onSaveAndConnect(
                                SavedRouterPrefs(
                                    host = host.trim(),
                                    port = parsedPort,
                                    useHttps = useHttps,
                                    username = username.trim(),
                                    password = password,
                                    wanInterface = wanInterface.trim().ifEmpty { "ether1" }
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.CyanTelemetry)
                    ) {
                        Text(
                            text = "حفظ البيانات والاتصال الآن",
                            color = Color.Black,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        }

        // بطاقة أوامر الطاقة الحساسة
        item {
            TacticalCard(accentColor = TacticalColors.CrimsonThreat) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "تحكم الطاقة والنظام",
                        color = TacticalColors.CrimsonThreat,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "إعادة تشغيل الراوتر ستفصل جميع المشتركين مؤقتاً حتى اكتمال الإقلاع.",
                        color = TacticalColors.TextMid,
                        fontSize = 12.sp
                    )
                    OutlinedButton(
                        onClick = { showRebootDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, TacticalColors.CrimsonThreat)
                    ) {
                        Text(
                            text = "إعادة تشغيل الراوتر (Reboot)",
                            color = TacticalColors.CrimsonThreat,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showRebootDialog) {
        AlertDialog(
            onDismissRequest = { showRebootDialog = false },
            containerColor = TacticalColors.GunmetalHigh,
            title = {
                Text("تأكيد إعادة التشغيل", color = TacticalColors.TextHigh, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "هل أنت متأكد من إعادة تشغيل الراوتر الآن؟",
                    color = TacticalColors.TextMid
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRebootDialog = false
                        onRebootRouter()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TacticalColors.CrimsonThreat)
                ) {
                    Text("نعم، أعد التشغيل", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRebootDialog = false }) {
                    Text("إلغاء", color = TacticalColors.TextMid)
                }
            }
        )
    }
}

@Composable
private fun TacticalInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(text = label, color = TacticalColors.TextMid, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(TacticalColors.Obsidian)
                .border(1.dp, TacticalColors.SteelBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            if (value.isEmpty()) {
                Text(text = placeholder, color = TacticalColors.TextMuted, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = TacticalColors.TextHigh,
                    fontSize = 13.5.sp,
                    fontFamily = FontFamily.Monospace
                ),
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                cursorBrush = SolidColor(TacticalColors.CyanTelemetry),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
