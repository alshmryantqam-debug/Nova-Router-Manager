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
                1 
