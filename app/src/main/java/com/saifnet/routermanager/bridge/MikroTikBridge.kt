package com.saifnet.routermanager.bridge

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowInsetsControllerCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.saifnet.routermanager.data.NovaDatabase
import com.saifnet.routermanager.network.ConnectionConfig
import com.saifnet.routermanager.network.NetworkToolsNative
import com.saifnet.routermanager.network.RouterOsEngine
import com.saifnet.routermanager.worker.HealthMonitorWorker
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MikroTikBridge(
    private val activity: AppCompatActivity,
    private val webView: WebView
) {
    private val engine = RouterOsEngine()
    private val db = NovaDatabase(activity.applicationContext)
    // True concurrent thread pool — RouterOsEngine multiplexes requests over .tag= without blocking!
    private val apiPool = Executors.newFixedThreadPool(6)
    private val auxPool = Executors.newCachedThreadPool()

    private fun reply(id: String, ok: Boolean, data: Any? = null, err: String? = null) {
        val obj = JSONObject()
        obj.put("ok", ok)
        if (ok) obj.put("data", data ?: JSONArray())
        else obj.put("err", err ?: "خطأ غير معروف")
        val quotedId = JSONObject.quote(id)
        val quotedPayload = JSONObject.quote(obj.toString())
        webView.post {
            webView.evaluateJavascript("window.__r && window.__r($quotedId,$quotedPayload);", null)
        }
    }

    private fun pushStreamEvent(streamId: String, payload: JSONObject) {
        val qId = JSONObject.quote(streamId)
        val qData = JSONObject.quote(payload.toString())
        webView.post {
            webView.evaluateJavascript("window.__s && window.__s($qId,$qData);", null)
        }
    }

    fun deliverSharedText(text: String) {
        val qText = JSONObject.quote(text)
        webView.post {
            webView.evaluateJavascript("window.__shared && window.__shared($qText);", null)
        }
    }

    @JavascriptInterface
    fun connect(id: String, host: String, port: Int, user: String, password: String, tls: Boolean) {
        connectEx(id, host, port, user, password, if (tls) "api-ssl" else "api")
    }

    @JavascriptInterface
    fun connectEx(id: String, host: String, port: Int, user: String, password: String, mode: String) {
        apiPool.execute {
            try {
                engine.connect(ConnectionConfig(host, port, user, password, mode))
                reply(id, true, JSONObject()
                    .put("connected", true)
                    .put("supportsPush", engine.isBinaryMode()))
            } catch (e: Exception) {
                reply(id, false, err = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    @JavascriptInterface
    fun disconnect() {
        apiPool.execute { engine.disconnect() }
    }

    @JavascriptInterface
    fun cmd(id: String, wordsJson: String) {
        apiPool.execute {
            try {
                val arr = JSONArray(wordsJson)
                val words = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) words.add(arr.getString(i))
                val result = engine.execute(words)
                reply(id, true, result)
            } catch (e: Exception) {
                reply(id, false, err = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    @JavascriptInterface
    fun subscribeStream(streamId: String, wordsJson: String) {
        apiPool.execute {
            runCatching {
                val arr = JSONArray(wordsJson)
                val words = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) words.add(arr.getString(i))
                engine.subscribe(streamId, words) { eventObj ->
                    pushStreamEvent(streamId, eventObj)
                }
            }
        }
    }

    @JavascriptInterface
    fun unsubscribeStream(streamId: String) {
        apiPool.execute { engine.unsubscribe(streamId) }
    }

    @JavascriptInterface
    fun runBatchScript(id: String, chunksJson: String) {
        apiPool.execute {
            try {
                val arr = JSONArray(chunksJson)
                val chunks = (0 until arr.length()).map { arr.getString(it) }
                engine.executeBatchScript(chunks)
                reply(id, true, JSONObject().put("chunks", chunks.size))
            } catch (e: Exception) {
                reply(id, false, err = e.message ?: "فشل تنفيذ الدفعة")
            }
        }
    }

    // ---------------------------------------------------------
    // NATIVE SQLITE DATABASE + ROUTER-SIDE CLOUD SYNC
    // ---------------------------------------------------------
    @JavascriptInterface
    fun dbLoadState(): String = runCatching { db.getStateJson() }.getOrDefault("{}")

    @JavascriptInterface
    fun dbSaveState(json: String) {
        auxPool.execute { runCatching { db.saveStateJson(json) } }
    }

    @JavascriptInterface
    fun dbAudit(actor: String, role: String, action: String) {
        auxPool.execute { runCatching { db.appendAudit(actor, role, action) } }
    }

    @JavascriptInterface
    fun dbGetAudit(limit: Int): String = runCatching { db.getAuditLog(limit).toString() }.getOrDefault("[]")

    @JavascriptInterface
    fun dbRecordVoltage(routerHost: String, volts: Double, temp: Double) {
        auxPool.execute {
            runCatching { db.recordVoltageSample(routerHost, volts, if (temp > -99.0) temp else null) }
        }
    }

    @JavascriptInterface
    fun dbGetVoltageAnalytics(routerHost: String): String =
        runCatching { db.getVoltageAnalytics(routerHost).toString() }.getOrDefault("{}")

    /**
     * Syncs Nova SQLite state (debts, phones, agents, towers, prices, pins) directly into RouterOS
     * scripts named `NOVA_V6_SYNC_0..N` (Base64 encoded, 16KB per chunk) so switching phones or
     * syncing a Collector's phone takes 1 second without any external server!
     */
    @JavascriptInterface
    fun dbSyncToRouter(id: String, snapshotJson: String) {
        apiPool.execute {
            try {
                val b64 = Base64.encodeToString(snapshotJson.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                val chunkSize = 14000
                val chunks = b64.chunked(chunkSize)

                // Remove old sync chunks
                val existing = engine.execute(listOf("/system/script/print"))
                for (i in 0 until existing.length()) {
                    val obj = existing.optJSONObject(i) ?: continue
                    val n = obj.optString("name")
                    val sid = obj.optString(".id")
                    if (n.startsWith("NOVA_V6_SYNC_") && sid.isNotBlank()) {
                        engine.execute(listOf("/system/script/remove", "=.id=$sid"))
                    }
                }

                // Store fresh chunks as comments inside non-executable placeholder scripts
                for ((idx, ch) in chunks.withIndex()) {
                    engine.execute(listOf(
                        "/system/script/add",
                        "=name=NOVA_V6_SYNC_$idx",
                        "=comment=Nova v6 DB Sync (${idx + 1}/${chunks.size})",
                        "=source=#NOVA:$ch"
                    ))
                }
                reply(id, true, JSONObject().put("chunks", chunks.size).put("bytes", b64.length))
            } catch (e: Exception) {
                reply(id, false, err = e.message ?: "فشلت المزامنة مع الراوتر")
            }
        }
    }

    @JavascriptInterface
    fun dbRestoreFromRouter(id: String) {
        apiPool.execute {
            try {
                val existing = engine.execute(listOf("/system/script/print"))
                val parts = mutableListOf<Pair<Int, String>>()
                for (i in 0 until existing.length()) {
                    val obj = existing.optJSONObject(i) ?: continue
                    val n = obj.optString("name")
                    if (n.startsWith("NOVA_V6_SYNC_")) {
                        val idx = n.removePrefix("NOVA_V6_SYNC_").toIntOrNull() ?: continue
                        val src = obj.optString("source").removePrefix("#NOVA:").trim()
                        parts.add(idx to src)
                    }
                }
                if (parts.isEmpty()) {
                    throw IllegalStateException("لا توجد نسخة مزامنة محفوظة على هذا الراوتر بعد")
                }
                parts.sortBy { it.first }
                val b64 = parts.joinToString("") { it.second }
                val jsonStr = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
                reply(id, true, JSONObject(jsonStr))
            } catch (e: Exception) {
                reply(id, false, err = e.message ?: "فشلت الاستعادة من الراوتر")
            }
        }
    }

    // ---------------------------------------------------------
    // MNDP, SNMP TOWERS, TELEGRAM, BIOMETRICS & EXPORTS
    // ---------------------------------------------------------
    @JavascriptInterface
    fun discoverMndp(id: String) {
        auxPool.execute {
            try {
                reply(id, true, NetworkToolsNative.discoverMndpRouters(3200L))
            } catch (e: Exception) {
                reply(id, false, err = e.message ?: "فشل الاكتشاف")
            }
        }
    }

    @JavascriptInterface
    fun pollTowersSnmp(id: String, towersJson: String) {
        auxPool.execute {
            try {
                reply(id, true, NetworkToolsNative.pollTowersParallel(towersJson))
            } catch (e: Exception) {
                reply(id, false, err = e.message ?: "فشل فحص الأبراج")
            }
        }
    }

    @JavascriptInterface
    fun sendTelegram(id: String, botToken: String, chatId: String, text: String) {
        auxPool.execute {
            try {
                reply(id, true, NetworkToolsNative.sendTelegramMessage(botToken, chatId, text))
            } catch (e: Exception) {
                reply(id, false, err = e.message ?: "فشل إرسال تيليغرام")
            }
        }
    }

    @JavascriptInterface
    fun canUseBiometric(): Boolean {
        val bm = BiometricManager.from(activity)
        val res = bm.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        return res == BiometricManager.BIOMETRIC_SUCCESS
    }

    @JavascriptInterface
    fun authenticateBiometric(id: String, title: String, subtitle: String) {
        activity.runOnUiThread {
            try {
                val executor = ContextCompat.getMainExecutor(activity)
                val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        reply(id, true, JSONObject().put("verified", true))
                    }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        reply(id, false, err = errString.toString())
                    }
                })
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title.ifBlank { "فتح Nova v6" })
                    .setSubtitle(subtitle.ifBlank { "تحقق بالبصمة للوصول إلى الشبكة" })
                    .setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                    .build()
                prompt.authenticate(info)
            } catch (e: Exception) {
                reply(id, false, err = e.message ?: "البصمة غير متاحة")
            }
        }
    }

    @JavascriptInterface
    fun shareImageBase64(dataUrl: String, fileName: String, caption: String): Boolean {
        return try {
            val clean = dataUrl.substringAfter("base64,", dataUrl)
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            require(bytes.isNotEmpty()) { "الصورة فارغة" }
            val dir = File(activity.cacheDir, "proof_cards").apply { mkdirs() }
            dir.listFiles()?.forEach { old ->
                if (old.isFile && System.currentTimeMillis() - old.lastModified() > TimeUnit.DAYS.toMillis(1)) {
                    runCatching { old.delete() }
                }
            }
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .let { if (it.endsWith(".png", true)) it else "$it.png" }
            val file = File(dir, safeName)
            file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
            activity.runOnUiThread {
                runCatching {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    activity.startActivity(Intent.createChooser(intent, "مشاركة بطاقة إثبات البراءة"))
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    // Compatibility adapter for the existing VIP and payment-receipt sharing flows.
    @JavascriptInterface
    fun shareLegacyImage(title: String, base64Png: String, caption: String) {
        auxPool.execute {
            runCatching {
                val clean = base64Png.substringAfter("base64,", base64Png)
                val bytes = Base64.decode(clean, Base64.DEFAULT)
                val dir = File(activity.cacheDir, "exports").apply { mkdirs() }
                val file = File(dir, "nova_receipt_${System.currentTimeMillis()}.png")
                file.writeBytes(bytes)
                val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
                activity.runOnUiThread {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    activity.startActivity(Intent.createChooser(intent, title.ifBlank { "مشاركة الوصل" }))
                }
            }
        }
    }

    @JavascriptInterface
    fun exportFile(filename: String, mime: String, content: String) {
        auxPool.execute {
            runCatching {
                val dir = File(activity.cacheDir, "exports").apply { mkdirs() }
                val safeName = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "nova_export.txt" }
                val file = File(dir, safeName)
                val prefix = if (safeName.endsWith(".csv")) "\uFEFF" else ""
                file.writeText(prefix + content, Charsets.UTF_8)
                val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
                activity.runOnUiThread {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = mime.ifBlank { "text/plain" }
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, safeName)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    activity.startActivity(Intent.createChooser(intent, "تصدير $safeName"))
                }
            }
        }
    }

    @JavascriptInterface
    fun printHtml(title: String, html: String) {
        activity.runOnUiThread {
            val printView = WebView(activity)
            printView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = false
                override fun onPageFinished(view: WebView?, url: String?) {
                    val pm = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                    val adapter = printView.createPrintDocumentAdapter(title.ifBlank { "Nova_Vouchers" })
                    pm.print(title.ifBlank { "كروت Nova v6" }, adapter, PrintAttributes.Builder().build())
                }
            }
            printView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
        }
    }

    @JavascriptInterface
    fun openExternal(url: String): Boolean {
        val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false

        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(activity.packageManager) == null) return false
            activity.runOnUiThread {
                runCatching { activity.startActivity(intent) }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    @JavascriptInterface
    fun openUrl(url: String) {
        openExternal(url)
    }

    @JavascriptInterface
    fun copyText(text: String) {
        activity.runOnUiThread {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return@runOnUiThread
            cm.setPrimaryClip(ClipData.newPlainText("Nova v6", text))
        }
    }

    @JavascriptInterface
    fun shareText(title: String, text: String) {
        activity.runOnUiThread {
            runCatching {
                val i = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                activity.startActivity(Intent.createChooser(i, title))
            }
        }
    }

    @JavascriptInterface
    fun vibrate(ms: Int) {
        activity.runOnUiThread {
            runCatching {
                @Suppress("DEPRECATION")
                val v = activity.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return@runCatching
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(ms.toLong().coerceIn(5, 40), VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(ms.toLong().coerceIn(5, 40))
                }
            }
        }
    }

    @JavascriptInterface
    fun saveMonitorConfig(jsonConfig: String) {
        val prefs = activity.getSharedPreferences("nova_monitor_v6", Context.MODE_PRIVATE)
        prefs.edit().putString("cfg", jsonConfig).apply()
        runCatching {
            val obj = JSONObject(jsonConfig)
            val enabled = obj.optBoolean("enabled", false)
            val wm = WorkManager.getInstance(activity.applicationContext)
            if (enabled) {
                val req = PeriodicWorkRequestBuilder<HealthMonitorWorker>(15, TimeUnit.MINUTES).build()
                wm.enqueueUniquePeriodicWork("nova_v6_watchdog", ExistingPeriodicWorkPolicy.UPDATE, req)
            } else {
                wm.cancelUniqueWork("nova_v6_watchdog")
            }
        }
    }


    @JavascriptInterface
    fun setSystemBars(bgHex: String, lightIconsDarkText: Boolean) {
        activity.runOnUiThread {
            runCatching {
                val color = Color.parseColor(bgHex)
                activity.window.statusBarColor = color
                activity.window.navigationBarColor = color
                webView.setBackgroundColor(color)
                val ctrl = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                ctrl.isAppearanceLightStatusBars = lightIconsDarkText
                ctrl.isAppearanceLightNavigationBars = lightIconsDarkText
            }
        }
    }

    fun destroy() {
        apiPool.execute { engine.disconnect() }
        apiPool.shutdown()
        auxPool.shutdownNow()
        db.close()
    }
}
