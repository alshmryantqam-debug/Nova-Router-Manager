package com.saifnet.routermanager.network

import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class ConnectionConfig(
    val host: String,
    val port: Int,
    val user: String,
    val password: String,
    val mode: String // "api", "api-ssl", "rest", "rest-ssl"
)

class RouterOsEngine {
    private val connLock = Any()
    private val writeLock = Any()
    private val tagGen = AtomicInteger(1)

    @Volatile private var config: ConnectionConfig? = null
    @Volatile private var socket: Socket? = null
    @Volatile private var output: OutputStream? = null
    @Volatile private var readerThread: Thread? = null
    @Volatile private var running = false
    @Volatile private var httpClient: OkHttpClient? = null

    private class PendingCall {
        val rows = JSONArray()
        val future = CompletableFuture<JSONArray>()
    }

    private val pendingCalls = ConcurrentHashMap<String, PendingCall>()
    private val streamCallbacks = ConcurrentHashMap<String, (JSONObject) -> Unit>()
    private val streamSpecs = ConcurrentHashMap<String, List<String>>()

    fun isBinaryMode(): Boolean {
        val m = config?.mode ?: return false
        return m == "api" || m == "api-ssl"
    }

    fun connect(cfg: ConnectionConfig) {
        synchronized(connLock) {
            closeInternalLocked(clearStreams = true)
            config = cfg
            if (cfg.mode == "rest" || cfg.mode == "rest-ssl") {
                httpClient = buildHttpClient(cfg.mode == "rest-ssl")
                executeRest(cfg, listOf("/system/resource/print"))
            } else {
                openAndStartReaderLocked(cfg)
            }
        }
    }

    fun disconnect() {
        synchronized(connLock) {
            closeInternalLocked(clearStreams = true)
            config = null
        }
    }

    /**
     * Concurrent non-blocking command execution.
     * Multiple commands run in parallel over the same Binary API socket via `.tag=`.
     */
    fun execute(words: List<String>, timeoutSec: Long = 14L): JSONArray {
        val cfg = config ?: throw IllegalStateException("غير متصل بالراوتر")
        if (cfg.mode == "rest" || cfg.mode == "rest-ssl") {
            return executeRest(cfg, words)
        }
        return try {
            ensureBinaryConnected(cfg)
            sendTaggedBlocking(words, timeoutSec)
        } catch (firstErr: Exception) {
            val msg = (firstErr.message ?: "").lowercase()
            val retryable = msg.contains("eof") || msg.contains("broken") ||
                msg.contains("reset") || msg.contains("closed") || msg.contains("socket")
            if (retryable) {
                synchronized(connLock) {
                    closeInternalLocked(clearStreams = false)
                    openAndStartReaderLocked(cfg)
                    resubscribeStreamsLocked()
                }
                sendTaggedBlocking(words, timeoutSec)
            } else {
                throw firstErr
            }
        }
    }

    /**
     * Subscribe to a RouterOS push stream (e.g. /interface/monitor-traffic, /ppp/active/listen, /log/listen).
     * Zero polling overhead — RouterOS pushes updates over the multiplexed socket.
     */
    fun subscribe(streamId: String, words: List<String>, onEvent: (JSONObject) -> Unit) {
        val cfg = config ?: return
        if (cfg.mode == "rest" || cfg.mode == "rest-ssl") return
        val tag = "S_$streamId"
        unsubscribe(streamId)
        ensureBinaryConnected(cfg)
        streamCallbacks[tag] = onEvent
        streamSpecs[tag] = words
        synchronized(writeLock) {
            val out = output ?: return
            writeSentence(out, words + ".tag=$tag")
        }
    }

    fun unsubscribe(streamId: String) {
        val tag = "S_$streamId"
        val existed = streamCallbacks.remove(tag) != null
        streamSpecs.remove(tag)
        if (existed && running) {
            runCatching {
                synchronized(writeLock) {
                    val out = output ?: return
                    val cancelTag = "C_${tagGen.incrementAndGet()}"
                    writeSentence(out, listOf("/cancel", "=tag=$tag", ".tag=$cancelTag"))
                }
            }
        }
    }

    /**
     * Ultra-fast batch script execution on RouterOS (< 0.5s for 200 hotspot cards!).
     * Uploads chunked script(s) to /system/script, runs them internally on MikroTik CPU, then removes them.
     */
    fun executeBatchScript(scriptChunks: List<String>) {
        val stamp = System.currentTimeMillis() % 100000
        for ((idx, source) in scriptChunks.withIndex()) {
            val name = "NOVA_TMP_${stamp}_$idx"
            // Clean up any leftover script with same name
            runCatching {
                val existing = execute(listOf("/system/script/print", "?name=$name"))
                for (i in 0 until existing.length()) {
                    val id = existing.optJSONObject(i)?.optString(".id").orEmpty()
                    if (id.isNotBlank()) execute(listOf("/system/script/remove", "=.id=$id"))
                }
            }
            val added = execute(listOf(
                "/system/script/add",
                "=name=$name",
                "=policy=read,write,policy,test",
                "=source=$source"
            ))
            val addedId = added.optJSONObject(0)?.optString("ret").orEmpty()
            try {
                execute(listOf("/system/script/run", "=number=$name"), timeoutSec = 25L)
            } finally {
                runCatching {
                    if (addedId.isNotBlank()) {
                        execute(listOf("/system/script/remove", "=.id=$addedId"))
                    } else {
                        val found = execute(listOf("/system/script/print", "?name=$name"))
                        for (i in 0 until found.length()) {
                            val id = found.optJSONObject(i)?.optString(".id").orEmpty()
                            if (id.isNotBlank()) execute(listOf("/system/script/remove", "=.id=$id"))
                        }
                    }
                }
            }
        }
    }

    private fun ensureBinaryConnected(cfg: ConnectionConfig) {
        if (running && socket != null && socket?.isClosed == false && socket?.isConnected == true) return
        synchronized(connLock) {
            if (!running || socket == null || socket?.isClosed == true) {
                closeInternalLocked(clearStreams = false)
                openAndStartReaderLocked(cfg)
                resubscribeStreamsLocked()
            }
        }
    }

    private fun sendTaggedBlocking(words: List<String>, timeoutSec: Long): JSONArray {
        val tag = "T_${tagGen.incrementAndGet()}"
        val call = PendingCall()
        pendingCalls[tag] = call
        try {
            synchronized(writeLock) {
                val out = output ?: throw IllegalStateException("socket closed")
                writeSentence(out, words + ".tag=$tag")
            }
            return call.future.get(timeoutSec, TimeUnit.SECONDS)
        } catch (e: Exception) {
            pendingCalls.remove(tag)
            val cause = e.cause ?: e
            throw if (cause is Exception) cause else IllegalStateException(cause.message ?: "timeout")
        }
    }

    private fun openAndStartReaderLocked(cfg: ConnectionConfig) {
        val cleanHost = cfg.host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val sock = if (cfg.mode == "api-ssl") {
            createTrustAllSslContext().socketFactory.createSocket()
        } else {
            Socket()
        }
        sock.connect(InetSocketAddress(cleanHost, cfg.port), 7000)
        sock.soTimeout = 10000
        sock.keepAlive = true
        sock.tcpNoDelay = true

        val out = sock.getOutputStream()
        val inp = BufferedInputStream(sock.getInputStream())

        try {
            // Synchronous login before starting multiplexed reader thread
            writeSentence(out, listOf("/login", "=name=${cfg.user}", "=password=${cfg.password}"))
            val firstResp = readLoginSentences(inp)

            val trap = firstResp.firstOrNull { it.firstOrNull() == "!trap" }
            if (trap != null) {
                val errMsg = trap.firstOrNull { it.startsWith("=message=") }?.removePrefix("=message=")
                    ?: "invalid user name or password"
                throw IllegalStateException(errMsg)
            }

            val done = firstResp.firstOrNull { it.firstOrNull() == "!done" }
            val challenge = done?.firstOrNull { it.startsWith("=ret=") }?.removePrefix("=ret=")
            if (!challenge.isNullOrBlank()) {
                val challengeBytes = hexToBytes(challenge)
                val md5 = MessageDigest.getInstance("MD5")
                md5.update(0.toByte())
                md5.update(cfg.password.toByteArray(Charsets.UTF_8))
                md5.update(challengeBytes)
                val hex = md5.digest().joinToString("") { "%02x".format(it) }
                writeSentence(out, listOf("/login", "=name=${cfg.user}", "=response=00$hex"))
                val secondResp = readLoginSentences(inp)
                val trap2 = secondResp.firstOrNull { it.firstOrNull() == "!trap" }
                if (trap2 != null) {
                    val errMsg = trap2.firstOrNull { it.startsWith("=message=") }?.removePrefix("=message=")
                        ?: "invalid user name or password"
                    throw IllegalStateException(errMsg)
                }
            }

            // Switch socket to infinite read timeout for persistent push streams
            sock.soTimeout = 0
            socket = sock
            output = out
            running = true

            val t = Thread({ readerLoop(inp) }, "NovaApiReader")
            t.isDaemon = true
            t.start()
            readerThread = t
        } catch (e: Exception) {
            runCatching { sock.close() }
            throw e
        }
    }

    private fun resubscribeStreamsLocked() {
        val out = output ?: return
        synchronized(writeLock) {
            for ((tag, words) in streamSpecs) {
                runCatching { writeSentence(out, words + ".tag=$tag") }
            }
        }
    }

    private fun readerLoop(inp: InputStream) {
        try {
            while (running) {
                val words = readSingleSentence(inp) ?: break
                if (words.isEmpty()) continue
                val type = words[0]
                var tag = ""
                val attrs = JSONObject()
                for (i in 1 until words.size) {
                    val w = words[i]
                    if (w.startsWith(".tag=")) {
                        tag = w.substring(5)
                    } else if (w.startsWith("=")) {
                        val eq = w.indexOf('=', 1)
                        if (eq > 1) {
                            attrs.put(w.substring(1, eq), w.substring(eq + 1))
                        }
                    }
                }

                // Dispatch to push stream subscriber if matching
                val streamCb = if (tag.isNotEmpty()) streamCallbacks[tag] else null
                if (streamCb != null) {
                    if (type == "!re") {
                        runCatching { streamCb(attrs) }
                    } else if (type == "!trap") {
                        // Ignore "interrupted" trap caused by intentional /cancel
                        val m = attrs.optString("message")
                        if (!m.equals("interrupted", ignoreCase = true)) {
                            runCatching { streamCb(JSONObject().put("_error", m)) }
                        }
                    }
                    continue
                }

                // Dispatch to pending one-shot request
                val call = if (tag.isNotEmpty()) pendingCalls[tag] else null
                if (call != null) {
                    when (type) {
                        "!re" -> call.rows.put(attrs)
                        "!done" -> {
                            pendingCalls.remove(tag)
                            val ret = attrs.optString("ret")
                            if (ret.isNotEmpty() && call.rows.length() == 0) {
                                call.rows.put(JSONObject().put("ret", ret))
                            }
                            call.future.complete(call.rows)
                        }
                        "!trap" -> {
                            pendingCalls.remove(tag)
                            val msg = attrs.optString("message").ifBlank { "RouterOS error" }
                            call.future.completeExceptionally(IllegalStateException(msg))
                        }
                        "!fatal" -> {
                            pendingCalls.remove(tag)
                            call.future.completeExceptionally(IllegalStateException("fatal disconnect"))
                            break
                        }
                    }
                } else if (type == "!fatal") {
                    break
                }
            }
        } catch (e: Exception) {
            failAllPending(e)
        } finally {
            running = false
            failAllPending(IllegalStateException("EOF socket closed"))
        }
    }

    private fun failAllPending(err: Exception) {
        for ((k, call) in pendingCalls) {
            pendingCalls.remove(k)
            call.future.completeExceptionally(err)
        }
    }

    private fun closeInternalLocked(clearStreams: Boolean) {
        running = false
        if (clearStreams) {
            streamCallbacks.clear()
            streamSpecs.clear()
        }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        output = null
        socket = null
        readerThread = null
        failAllPending(IllegalStateException("disconnected"))
    }

    // ---------------------------------------------------------
    // LOW-LEVEL BINARY FRAMING
    // ---------------------------------------------------------
    private fun writeSentence(out: OutputStream, words: List<String>) {
        for (w in words) {
            val bytes = w.toByteArray(Charsets.UTF_8)
            writeLength(out, bytes.size)
            out.write(bytes)
        }
        out.write(0)
        out.flush()
    }

    private fun writeLength(out: OutputStream, length: Int) {
        when {
            length < 0x80 -> out.write(length)
            length < 0x4000 -> {
                val v = length or 0x8000
                out.write((v shr 8) and 0xFF)
                out.write(v and 0xFF)
            }
            length < 0x200000 -> {
                val v = length or 0xC00000
                out.write((v shr 16) and 0xFF)
                out.write((v shr 8) and 0xFF)
                out.write(v and 0xFF)
            }
            length < 0x10000000 -> {
                val v = length or 0xE0000000.toInt()
                out.write((v shr 24) and 0xFF)
                out.write((v shr 16) and 0xFF)
                out.write((v shr 8) and 0xFF)
                out.write(v and 0xFF)
            }
            else -> {
                out.write(0xF0)
                out.write((length shr 24) and 0xFF)
                out.write((length shr 16) and 0xFF)
                out.write((length shr 8) and 0xFF)
                out.write(length and 0xFF)
            }
        }
    }

    private fun readLength(inp: InputStream): Int {
        val b0 = inp.read()
        if (b0 < 0) return -1
        return when {
            (b0 and 0x80) == 0 -> b0
            (b0 and 0xC0) == 0x80 -> ((b0 and 0x3F) shl 8) or readByte(inp)
            (b0 and 0xE0) == 0xC0 -> ((b0 and 0x1F) shl 16) or (readByte(inp) shl 8) or readByte(inp)
            (b0 and 0xF0) == 0xE0 -> ((b0 and 0x0F) shl 24) or (readByte(inp) shl 16) or (readByte(inp) shl 8) or readByte(inp)
            else -> (readByte(inp) shl 24) or (readByte(inp) shl 16) or (readByte(inp) shl 8) or readByte(inp)
        }
    }

    private fun readByte(inp: InputStream): Int {
        val b = inp.read()
        if (b < 0) throw IllegalStateException("EOF")
        return b
    }

    private fun readWord(inp: InputStream): String? {
        val len = readLength(inp)
        if (len < 0) return null
        if (len == 0) return ""
        val buf = ByteArrayOutputStream(len)
        var rem = len
        val tmp = ByteArray(minOf(len, 4096))
        while (rem > 0) {
            val r = inp.read(tmp, 0, minOf(rem, tmp.size))
            if (r < 0) throw IllegalStateException("EOF")
            buf.write(tmp, 0, r)
            rem -= r
        }
        return buf.toString("UTF-8")
    }

    private fun readSingleSentence(inp: InputStream): List<String>? {
        val words = mutableListOf<String>()
        while (true) {
            val w = readWord(inp) ?: return if (words.isEmpty()) null else words
            if (w.isEmpty()) break
            words.add(w)
        }
        return words
    }

    private fun readLoginSentences(inp: InputStream): List<List<String>> {
        val list = mutableListOf<List<String>>()
        while (true) {
            val words = readSingleSentence(inp) ?: break
            if (words.isEmpty()) continue
            list.add(words)
            val tag = words[0]
            if (tag == "!done" || tag == "!fatal") break
        }
        return list
    }

    // ---------------------------------------------------------
    // REST API v7 ENGINE (HTTP 80 / HTTPS 443)
    // ---------------------------------------------------------
    private fun executeRest(cfg: ConnectionConfig, words: List<String>): JSONArray {
        val client = httpClient ?: buildHttpClient(cfg.mode == "rest-ssl").also { httpClient = it }
        val cmd = words.firstOrNull()?.trimStart('/') ?: throw IllegalArgumentException("Empty command")
        val scheme = if (cfg.mode == "rest-ssl") "https" else "http"
        val cleanHost = cfg.host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val portPart = if ((scheme == "http" && cfg.port == 80) || (scheme == "https" && cfg.port == 443)) "" else ":${cfg.port}"
        val baseUrl = "$scheme://$cleanHost$portPart/rest"
        val auth = Credentials.basic(cfg.user, cfg.password)

        val bodyJson = JSONObject()
        val queries = mutableListOf<String>()
        for (i in 1 until words.size) {
            val w = words[i]
            when {
                w.startsWith("=") -> {
                    val eq = w.indexOf('=', 1)
                    if (eq > 1) bodyJson.put(w.substring(1, eq), w.substring(eq + 1))
                    else if (w.length > 1) bodyJson.put(w.substring(1), "")
                }
                w.startsWith("?") -> queries.add(w.substring(1))
            }
        }
        if (queries.isNotEmpty()) {
            val qArr = JSONArray()
            queries.forEach { qArr.put(it) }
            bodyJson.put(".query", qArr)
        }

        val req = Request.Builder()
            .url("$baseUrl/$cmd")
            .header("Authorization", auth)
            .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty().trim()
            if (!resp.isSuccessful) {
                val detail = runCatching {
                    val o = JSONObject(raw)
                    o.optString("detail").ifBlank { o.optString("message", raw) }
                }.getOrDefault(raw)
                throw IllegalStateException(detail.ifBlank { "HTTP ${resp.code}" })
            }
            if (raw.isEmpty()) return JSONArray()
            return when {
                raw.startsWith("[") -> JSONArray(raw)
                raw.startsWith("{") -> JSONArray().put(JSONObject(raw))
                else -> JSONArray().put(JSONObject().put("ret", raw))
            }
        }
    }

    private fun buildHttpClient(allowSelfSigned: Boolean): OkHttpClient {
        val b = OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .writeTimeout(18, TimeUnit.SECONDS)
        if (allowSelfSigned) {
            val trustAll = createTrustAllManager()
            val ctx = createTrustAllSslContext()
            b.sslSocketFactory(ctx.socketFactory, trustAll)
            b.hostnameVerifier { _, _ -> true }
        }
        return b.build()
    }

    private fun createTrustAllManager(): X509TrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private fun createTrustAllSslContext(): SSLContext {
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf<TrustManager>(createTrustAllManager()), SecureRandom())
        return ctx
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        var i = 0
        while (i < hex.length) {
            out[i / 2] = ((Character.digit(hex[i], 16) shl 4) + Character.digit(hex[i + 1], 16)).toByte()
            i += 2
        }
        return out
    }
}
