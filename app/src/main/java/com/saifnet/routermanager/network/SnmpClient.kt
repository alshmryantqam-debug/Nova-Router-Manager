package com.saifnet.routermanager.network

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure-Kotlin lightweight SNMP v2c/v1 UDP 161 client (zero external libraries).
 * Queries Ubiquiti airMAX/AC, Mimosa C5c/C6x/B5c, and MikroTik Wireless OIDs directly.
 */
object SnmpClient {
    private val reqIdGen = AtomicInteger(1000)

    private val BASE_OIDS = listOf(
        "1.3.6.1.2.1.1.5.0", // sysName
        "1.3.6.1.2.1.1.1.0", // sysDescr
        "1.3.6.1.2.1.1.3.0"  // sysUpTime (hundredths of sec)
    )

    private val UBNT_OIDS = listOf(
        "1.3.6.1.4.1.41112.1.4.5.1.5.1",  // ubntStaSignal (dBm)
        "1.3.6.1.4.1.41112.1.4.5.1.8.1",  // ubntStaNoiseFloor (dBm)
        "1.3.6.1.4.1.41112.1.4.5.1.7.1",  // ubntStaCcq (%)
        "1.3.6.1.4.1.41112.1.4.5.1.9.1",  // ubntStaTxRate (bps)
        "1.3.6.1.4.1.41112.1.4.5.1.10.1", // ubntStaRxRate (bps)
        "1.3.6.1.4.1.41112.1.4.5.1.15.1", // ubntWlStatStaCount
        "1.3.6.1.4.1.41112.1.4.1.1.4.1"   // ubntRadioFreq (MHz)
    )

    private val MIMOSA_OIDS = listOf(
        "1.3.6.1.4.1.43356.2.1.2.6.1.1.2.1", // mimosaRxSignal / chain1 dBm
        "1.3.6.1.4.1.43356.2.1.2.6.1.1.3.1", // mimosaNoiseFloor / chain2
        "1.3.6.1.4.1.43356.2.1.2.6.2.1.1.1", // mimosaPhyTxRate
        "1.3.6.1.4.1.43356.2.1.2.6.2.1.2.1", // mimosaPhyRxRate
        "1.3.6.1.4.1.43356.2.1.2.1.8.0"      // mimosaInternalTemp
    )

    private val MIKROTIK_WL_OIDS = listOf(
        "1.3.6.1.4.1.14988.1.1.1.1.1.4.1", // mtxrWlStatStrength
        "1.3.6.1.4.1.14988.1.1.1.1.1.2.1", // mtxrWlStatTxRate
        "1.3.6.1.4.1.14988.1.1.1.1.1.3.1", // mtxrWlStatRxRate
        "1.3.6.1.4.1.14988.1.1.3.10.0",    // mtxrHlTemperature (tenths C)
        "1.3.6.1.4.1.14988.1.1.3.8.0"      // mtxrHlVoltage (tenths V)
    )

    fun pollTower(ip: String, vendor: String, community: String = "public"): JSONObject {
        val result = JSONObject()
        result.put("ip", ip)
        result.put("vendor", vendor)

        // 1. Measure reachability + latency first
        val t0 = System.nanoTime()
        var reachable = false
        try {
            val addr = InetAddress.getByName(ip.trim())
            reachable = addr.isReachable(1200)
            if (!reachable) {
                for (p in intArrayOf(80, 443, 8728)) {
                    try {
                        Socket().use { s -> s.connect(InetSocketAddress(addr, p), 750) }
                        reachable = true
                        break
                    } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {}
        val ms = ((System.nanoTime() - t0) / 1_000_000L).toInt()
        result.put("online", reachable)
        result.put("ms", if (reachable) ms else -1)

        if (vendor.equals("starlink", ignoreCase = true)) {
            result.put("snmpOk", false)
            result.put("sysName", "Starlink Dishy")
            result.put("extra", if (reachable) "بوابة Starlink متصلة ($ms ms)" else "بوابة Starlink غير مستجيبة")
            return result
        }

        // 2. Query SNMP v2c (with v1 fallback)
        val oids = mutableListOf<String>().apply {
            addAll(BASE_OIDS)
            when (vendor.lowercase()) {
                "ubiquiti", "ubnt" -> addAll(UBNT_OIDS)
                "mimosa" -> addAll(MIMOSA_OIDS)
                "mikrotik" -> addAll(MIKROTIK_WL_OIDS)
                else -> {
                    addAll(UBNT_OIDS.take(5))
                    addAll(MIMOSA_OIDS.take(3))
                }
            }
        }

        val values = runCatching { snmpGet(ip.trim(), community.ifBlank { "public" }, oids, version = 1) }
            .recoverCatching { snmpGet(ip.trim(), community.ifBlank { "public" }, oids, version = 0) }
            .getOrNull()

        if (values != null && values.isNotEmpty()) {
            result.put("online", true)
            result.put("snmpOk", true)
            values["1.3.6.1.2.1.1.5.0"]?.let { result.put("sysName", it) }
            values["1.3.6.1.2.1.1.1.0"]?.let { result.put("sysDescr", it.take(80)) }
            values["1.3.6.1.2.1.1.3.0"]?.toLongOrNull()?.let { ticks ->
                val sec = ticks / 100
                val d = sec / 86400
                val h = (sec % 86400) / 3600
                val m = (sec % 3600) / 60
                result.put("uptime", if (d > 0) "${d}ي ${h}س" else "${h}س ${m}د")
            }

            // Parse Signal / Noise / CCQ / PHY Rates
            val sig = values["1.3.6.1.4.1.41112.1.4.5.1.5.1"]
                ?: values["1.3.6.1.4.1.43356.2.1.2.6.1.1.2.1"]
                ?: values["1.3.6.1.4.1.14988.1.1.1.1.1.4.1"]
            val noise = values["1.3.6.1.4.1.41112.1.4.5.1.8.1"]
                ?: values["1.3.6.1.4.1.43356.2.1.2.6.1.1.3.1"]
            val ccq = values["1.3.6.1.4.1.41112.1.4.5.1.7.1"]
            val txRate = values["1.3.6.1.4.1.41112.1.4.5.1.9.1"]
                ?: values["1.3.6.1.4.1.43356.2.1.2.6.2.1.1.1"]
                ?: values["1.3.6.1.4.1.14988.1.1.1.1.1.2.1"]
            val rxRate = values["1.3.6.1.4.1.41112.1.4.5.1.10.1"]
                ?: values["1.3.6.1.4.1.43356.2.1.2.6.2.1.2.1"]
                ?: values["1.3.6.1.4.1.14988.1.1.1.1.1.3.1"]
            val stations = values["1.3.6.1.4.1.41112.1.4.5.1.15.1"]
            val freq = values["1.3.6.1.4.1.41112.1.4.1.1.4.1"]

            sig?.toIntOrNull()?.let { s ->
                val dbm = if (s > 0 && s < 120) -s else s
                result.put("signalDbm", dbm)
            }
            noise?.toIntOrNull()?.let { n ->
                val dbm = if (n > 0 && n < 120) -n else n
                result.put("noiseDbm", dbm)
            }
            ccq?.toIntOrNull()?.let { result.put("ccq", if (it > 100) it / 10 else it) }
            txRate?.toLongOrNull()?.let { r -> result.put("txMbps", if (r > 10000) r / 1_000_000 else r) }
            rxRate?.toLongOrNull()?.let { r -> result.put("rxMbps", if (r > 10000) r / 1_000_000 else r) }
            stations?.toIntOrNull()?.let { result.put("stations", it) }
            freq?.toIntOrNull()?.let { result.put("freqMhz", it) }

            values["1.3.6.1.4.1.14988.1.1.3.8.0"]?.toIntOrNull()?.let { v ->
                result.put("voltage", if (v > 100) "${v / 10.0}V" else "${v}V")
            }
            values["1.3.6.1.4.1.14988.1.1.3.10.0"]?.toIntOrNull()?.let { t ->
                result.put("tempC", if (t > 120) t / 10 else t)
            }
        } else {
            result.put("snmpOk", false)
        }
        return result
    }

    private fun snmpGet(ip: String, community: String, oids: List<String>, version: Int = 1): Map<String, String> {
        val reqId = reqIdGen.incrementAndGet()
        val packetBytes = encodeGetRequest(version, community, reqId, oids)
        DatagramSocket().use { sock ->
            sock.soTimeout = 1600
            val addr = InetAddress.getByName(ip)
            sock.send(DatagramPacket(packetBytes, packetBytes.size, addr, 161))
            val buf = ByteArray(4096)
            val resp = DatagramPacket(buf, buf.size)
            sock.receive(resp)
            return decodeResponse(resp.data, resp.length)
        }
    }

    // ---------------------------------------------------------
    // ASN.1 BER ENCODER / DECODER
    // ---------------------------------------------------------
    private fun encodeGetRequest(version: Int, community: String, reqId: Int, oids: List<String>): ByteArray {
        val varBinds = ByteArrayOutputStream()
        for (oid in oids) {
            val oidEnc = encodeTlv(0x06, encodeOid(oid))
            val nullEnc = byteArrayOf(0x05, 0x00)
            varBinds.write(encodeTlv(0x30, oidEnc + nullEnc))
        }
        val pduBody = ByteArrayOutputStream().apply {
            write(encodeInteger(reqId))
            write(encodeInteger(0)) // error-status
            write(encodeInteger(0)) // error-index
            write(encodeTlv(0x30, varBinds.toByteArray()))
        }
        val pdu = encodeTlv(0xA0, pduBody.toByteArray()) // GetRequest-PDU
        val msgBody = ByteArrayOutputStream().apply {
            write(encodeInteger(version)) // 0=v1, 1=v2c
            write(encodeTlv(0x04, community.toByteArray(Charsets.UTF_8)))
            write(pdu)
        }
        return encodeTlv(0x30, msgBody.toByteArray())
    }

    private fun encodeTlv(tag: Int, value: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = value.size
        when {
            len < 0x80 -> out.write(len)
            len < 0x100 -> { out.write(0x81); out.write(len) }
            else -> { out.write(0x82); out.write((len shr 8) and 0xFF); out.write(len and 0xFF) }
        }
        out.write(value)
        return out.toByteArray()
    }

    private fun encodeInteger(v: Int): ByteArray {
        val bytes = mutableListOf<Byte>()
        var n = v
        do {
            bytes.add(0, (n and 0xFF).toByte())
            n = n shr 8
        } while (n != 0 && n != -1)
        if (v >= 0 && (bytes[0].toInt() and 0x80) != 0) bytes.add(0, 0)
        return encodeTlv(0x02, bytes.toByteArray())
    }

    private fun encodeOid(oid: String): ByteArray {
        val parts = oid.split(".").mapNotNull { it.toIntOrNull() }
        if (parts.size < 2) return byteArrayOf()
        val out = ByteArrayOutputStream()
        out.write(parts[0] * 40 + parts[1])
        for (i in 2 until parts.size) {
            var v = parts[i]
            val tmp = mutableListOf<Int>()
            tmp.add(v and 0x7F)
            v = v ushr 7
            while (v > 0) {
                tmp.add(0, (v and 0x7F) or 0x80)
                v = v ushr 7
            }
            tmp.forEach { out.write(it) }
        }
        return out.toByteArray()
    }

    private class BerReader(val data: ByteArray, val limit: Int) {
        var pos = 0
        fun readTag(): Int = if (pos < limit) data[pos++].toInt() and 0xFF else -1
        fun readLen(): Int {
            if (pos >= limit) return 0
            val b = data[pos++].toInt() and 0xFF
            if ((b and 0x80) == 0) return b
            val count = b and 0x7F
            var len = 0
            for (i in 0 until count) {
                if (pos >= limit) break
                len = (len shl 8) or (data[pos++].toInt() and 0xFF)
            }
            return len
        }
        fun skip(n: Int) { pos = minOf(limit, pos + n) }
        fun readBytes(n: Int): ByteArray {
            val end = minOf(limit, pos + n)
            val slice = data.copyOfRange(pos, end)
            pos = end
            return slice
        }
    }

    private fun decodeResponse(data: ByteArray, length: Int): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val r = BerReader(data, length)
        if (r.readTag() != 0x30) return out
        r.readLen()
        // version
        r.readTag(); r.skip(r.readLen())
        // community
        r.readTag(); r.skip(r.readLen())
        // GetResponse PDU (0xA2)
        val pduTag = r.readTag()
        if (pduTag != 0xA2) return out
        r.readLen()
        // request-id, error-status, error-index
        for (i in 0 until 3) { r.readTag(); r.skip(r.readLen()) }
        // VarBindList
        if (r.readTag() != 0x30) return out
        val vbListEnd = minOf(length, r.pos + r.readLen())

        while (r.pos < vbListEnd) {
            if (r.readTag() != 0x30) break
            val vbEnd = minOf(vbListEnd, r.pos + r.readLen())
            if (r.readTag() != 0x06) { r.pos = vbEnd; continue }
            val oidLen = r.readLen()
            val oid = decodeOid(r.readBytes(oidLen))
            val valTag = r.readTag()
            val valLen = r.readLen()
            val valBytes = r.readBytes(valLen)
            val decoded = when (valTag) {
                0x02, 0x41, 0x42, 0x43 -> decodeSignedOrUnsignedLong(valBytes, signed = (valTag == 0x02)).toString()
                0x04 -> String(valBytes, Charsets.UTF_8).trim()
                0x40 -> if (valBytes.size == 4) valBytes.joinToString(".") { (it.toInt() and 0xFF).toString() } else ""
                0x80, 0x81, 0x82, 0x05 -> null // noSuchObject / noSuchInstance / Null
                else -> null
            }
            if (decoded != null && decoded.isNotEmpty()) out[oid] = decoded
            r.pos = vbEnd
        }
        return out
    }

    private fun decodeOid(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder()
        val first = bytes[0].toInt() and 0xFF
        sb.append(first / 40).append('.').append(first % 40)
        var v = 0L
        for (i in 1 until bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            v = (v shl 7) or (b and 0x7F).toLong()
            if ((b and 0x80) == 0) {
                sb.append('.').append(v)
                v = 0L
            }
        }
        return sb.toString()
    }

    private fun decodeSignedOrUnsignedLong(bytes: ByteArray, signed: Boolean): Long {
        if (bytes.isEmpty()) return 0L
        var v = if (signed && (bytes[0].toInt() and 0x80) != 0) -1L else 0L
        for (b in bytes) v = (v shl 8) or (b.toInt() and 0xFF).toLong()
        return v
    }
}
