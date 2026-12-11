package com.nova.mikrotik

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class RouterCfg(val id: Long, val name: String, val url: String, val user: String, val pass: String)

typealias Row = Map<String, String>

class RouterApi(private val cfg: RouterCfg) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json".toMediaType()

    private suspend fun call(method: String, path: String, body: JSONObject? = null): Any =
        withContext(Dispatchers.IO) {
            val b = if (method == "GET" || method == "DELETE") null
            else (body ?: JSONObject()).toString().toRequestBody(jsonType)
            val req = Request.Builder()
                .url(cfg.url.trimEnd('/') + "/rest/" + path)
                .header("Authorization", Credentials.basic(cfg.user, cfg.pass))
                .method(method, b)
                .build()
            http.newCall(req).execute().use { r ->
                val txt = r.body?.string().orEmpty()
                if (r.code == 401) error("بيانات الدخول خاطئة")
                if (!r.isSuccessful) {
                    val msg = try { JSONObject(txt).optString("detail", txt) } catch (_: Exception) { txt }
                    error(msg.ifBlank { "HTTP ${r.code}" })
                }
                when {
                    txt.startsWith("[") -> JSONArray(txt)
                    txt.startsWith("{") -> JSONObject(txt)
                    else -> JSONObject()
                }
            }
        }

    private fun toRow(o: JSONObject): Row {
        val m = LinkedHashMap<String, String>()
        for (k in o.keys()) m[k] = o.optString(k)
        return m
    }

    suspend fun list(path: String): List<Row> {
        val a = call("GET", path) as? JSONArray ?: return emptyList()
        return (0 until a.length()).map { toRow(a.getJSONObject(it)) }
    }

    suspend fun one(path: String): Row = toRow(call("GET", path) as? JSONObject ?: JSONObject())

    suspend fun add(path: String, f: Row) { call("PUT", path, JSONObject(f)) }

    suspend fun set(path: String, f: Row) { call("PATCH", path, JSONObject(f)) }

    suspend fun remove(path: String) { call("DELETE", path) }

    suspend fun run(path: String, f: Row = emptyMap()) { call("POST", path, JSONObject(f)) }

    suspend fun ping(address: String, count: Int = 1): List<Row> {
        val a = call("POST", "ping", JSONObject(mapOf("address" to address, "count" to count.toString()))) as? JSONArray
            ?: return emptyList()
        return (0 until a.length()).map { toRow(a.getJSONObject(it)) }
    }

    suspend fun count(path: String): Int {
        val r = call("POST", "$path/print", JSONObject().put("count-only", "")) as? JSONArray
        return r?.optJSONObject(0)?.optString("ret")?.toIntOrNull() ?: 0
    }
}
