package com.saifnet.routermanager.data.api

import com.saifnet.routermanager.data.alerts.AlertAnalysisBundle
import com.saifnet.routermanager.data.alerts.RouterConnectionConfig
import com.saifnet.routermanager.data.alerts.SmartAlertEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class MikroTikAlertsApi {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient by lazy { buildMikroTikOkHttpClient() }

    /**
     * جلب السجل الكامل وتحليله عبر المحرك الجنائي
     */
    suspend fun fetchAndAnalyzeLogs(config: RouterConnectionConfig): Result<AlertAnalysisBundle> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawJson = executeGet(config, "/rest/log")
                val entries = SmartAlertEngine.parseRawJson(rawJson)
                SmartAlertEngine.analyze(entries)
            }
        }

    /**
     * حظر IP مهاجم مباشرة في Address List بالفايروول
     * @param timeout مثال "24h" للحظر المؤقت أو null للحظر الدائم
     */
    suspend fun blockAttackerIp(
        config: RouterConnectionConfig,
        ip: String,
        timeout: String? = "24h"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("list", "SAIF_BLOCKED")
                put("address", ip)
                put("comment", "Blocked via SAIF NOC")
                if (!timeout.isNullOrBlank()) {
                    put("timeout", timeout)
                }
            }
            executePost(config, "/rest/ip/firewall/address-list/add", payload.toString())
            if (timeout != null) "تم حظر $ip لمدة $timeout بنجاح" else "تم الحظر الدائم للعنوان $ip بنجاح"
        }
    }

    /**
     * فصل جلسة مشترك PPPoE (يستعلم عن الـ .id الحي ثم ينفذ الفصل النظيف)
     */
    suspend fun kickPppoeUser(
        config: RouterConnectionConfig,
        username: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(username, "UTF-8")
            val activeJson = executeGet(config, "/rest/ppp/active?name=$encoded")
            val arr = JSONArray(activeJson)
            if (arr.length() == 0) {
                return@runCatching "المشترك $username غير متصل حالياً"
            }
            val sessionId = arr.getJSONObject(0).getString(".id")
            val payload = JSONObject().put(".id", sessionId)
            executePost(config, "/rest/ppp/active/remove", payload.toString())
            "تم فصل جلسة المشترك $username وإجباره على إعادة الاتصال"
        }
    }

    /**
     * فحص حالة منفذ حقيقي (السرعة، الحالة، عدد السقطات، حجم الترافيك)
     */
    suspend fun inspectInterface(
        config: RouterConnectionConfig,
        ifaceName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(ifaceName, "UTF-8")
            val json = executeGet(config, "/rest/interface?name=$encoded")
            val arr = JSONArray(json)
            if (arr.length() == 0) return@runCatching "لم يتم العثور على المنفذ $ifaceName"
            val obj = arr.getJSONObject(0)
            val running = if (obj.optString("running") == "true") "شغّال (UP)" else "مفصول (DOWN)"
            val linkDowns = obj.optString("link-downs", "0")
            val rxMb = (obj.optString("rx-byte", "0").toLongOrNull() ?: 0L) / (1024 * 1024)
            val txMb = (obj.optString("tx-byte", "0").toLongOrNull() ?: 0L) / (1024 * 1024)
            "$ifaceName: $running | سقطات: $linkDowns | سحب: ${rxMb}MB / رفع: ${txMb}MB"
        }
    }

    private fun executeGet(config: RouterConnectionConfig, path: String): String {
        val request = Request.Builder()
            .url("${config.baseUrl}$path")
            .header("Authorization", Credentials.basic(config.username, config.password))
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("خطأ راوتر (${response.code}): ${body.take(120)}")
            }
            return body
        }
    }

    private fun executePost(config: RouterConnectionConfig, path: String, jsonBody: String): String {
        val request = Request.Builder()
            .url("${config.baseUrl}$path")
            .header("Authorization", Credentials.basic(config.username, config.password))
            .post(jsonBody.toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("فشل التنفيذ (${response.code}): ${body.take(120)}")
            }
            return body
        }
    }

    private fun buildMikroTikOkHttpClient(): OkHttpClient {
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        )
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }
        return OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustAll[0] as X509TrustManager)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}
