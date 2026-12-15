package com.saifnet.routermanager.network

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object NetworkToolsNative {

    private val tgClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * Real MikroTik Neighbor Discovery Protocol (MNDP - UDP Port 5678).
     */
    fun discoverMndpRouters(listenMs: Long = 3200L): JSONArray {
        val discovered = LinkedHashMap<String, JSONObject>()
        val sock = try {
            DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(5678))
                soTimeout = 450
            }
        } catch (_: Exception) {
            DatagramSocket().apply {
                broadcast = true
                soTimeout = 450
            }
        }

        sock.use { s ->
            runCatching {
                val probe = byteArrayOf(0, 0, 0, 0)
                val bcast = InetAddress.getByName("255.255.255.255")
                s.send(DatagramPacket(probe, probe.size, bcast, 5678))
            }
            val deadline = System.currentTimeMillis() + listenMs
            val buf = ByteArray(2048)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val pkt = DatagramPacket(buf, buf.size)
                    s.receive(pkt)
                    if (pkt.length <= 4) continue
                    val parsed = parseMndpPacket(pkt.data, pkt.length, pkt.address?.hostAddress.orEmpty())
                    val key = parsed.optString("mac").ifBlank { parsed.optString("ip") }
                    if (key.isNotBlank()) discovered[key] = parsed
                } catch (_: Exception) {}
            }
        }

        val out = JSONArray()
        discovered.values.forEach { out.put(it) }
        return out
    }

    private fun parseMndpPacket(data: ByteArray, length: Int, senderIp: String): JSONObject {
        val obj = JSONObject()
        obj.put("ip", senderIp)
        var offset = 4
        while (offset + 4 <= length) {
            val type = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
            val len = ((data[offset + 2].toInt() and 0xFF) shl 8) or (data[offset + 3].toInt() and 0xFF)
            offset += 4
            if (len < 0 || offset + len > length) break
            when (type) {
                1 -> if (len == 6) {
                    val mac = (0 until 6).joinToString(":") { "%02X".format(data[offset + it].toInt() and 0xFF) }
                    obj.put("mac", mac)
                }
                5 -> obj.put("identity", String(data, offset, len, Charsets.UTF_8))
                7 -> obj.put("version", String(data, offset, len, Charsets.UTF_8))
                8 -> obj.put("platform", String(data, offset, len, Charsets.UTF_8))
                12 -> obj.put("board", String(data, offset, len, Charsets.UTF_8))
                16 -> obj.put("iface", String(data, offset, len, Charsets.UTF_8))
                17 -> if (len == 4) {
                    val ip4 = (0 until 4).joinToString(".") { (data[offset + it].toInt() and 0xFF).toString() }
                    if (ip4 != "0.0.0.0") obj.put("ip", ip4)
                }
            }
            offset += len
        }
        return obj
    }

    /**
     * Parallel SNMP + Ping Telemetry for Ubiquiti / Mimosa / MikroTik / Starlink towers.
     */
    fun pollTowersParallel(towersJson: String): JSONArray {
        val arr = JSONArray(towersJson)
        val count = arr.length()
        if (count == 0) return JSONArray()
        val pool = Executors.newFixedThreadPool(minOf(8, count))
        val futures = (0 until count).map { idx ->
            val obj = arr.getJSONObject(idx)
            val ip = obj.optString("ip")
            val vendor = obj.optString("vendor", "auto")
            val community = obj.optString("community", "public")
            pool.submit<JSONObject> {
                SnmpClient.pollTower(ip, vendor, community)
            }
        }
        val out = JSONArray()
        for (f in futures) {
            runCatching { out.put(f.get(5, TimeUnit.SECONDS)) }
        }
        pool.shutdownNow()
        return out
    }

    fun sendTelegramMessage(botToken: String, chatId: String, text: String): JSONObject {
        val cleanToken = botToken.trim()
        val cleanChat = chatId.trim()
        if (cleanToken.isBlank() || cleanChat.isBlank()) {
            throw IllegalArgumentException("يرجى إدخال Bot Token و Chat ID")
        }
        val payload = JSONObject()
            .put("chat_id", cleanChat)
            .put("text", text)
            .put("parse_mode", "HTML")

        val req = Request.Builder()
            .url("https://api.telegram.org/bot$cleanToken/sendMessage")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        tgClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val obj = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
            if (!resp.isSuccessful || !obj.optBoolean("ok", false)) {
                val desc = obj.optString("description").ifBlank { "HTTP ${resp.code}" }
                throw IllegalStateException("خطأ تيليغرام: $desc")
            }
            return obj
        }
    }
}
