package com.saifnet.routermanager.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

class NovaDatabase(context: Context) : SQLiteOpenHelper(context, "nova_v6_flagship.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE kv_store (
                k TEXT PRIMARY KEY,
                v TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE voltage_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                router_host TEXT NOT NULL,
                ts INTEGER NOT NULL,
                volts REAL NOT NULL,
                temp REAL
            )
        """)
        db.execSQL("CREATE INDEX idx_volt_host_ts ON voltage_history(router_host, ts)")
        db.execSQL("""
            CREATE TABLE audit_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts INTEGER NOT NULL,
                actor TEXT NOT NULL,
                role TEXT NOT NULL,
                action TEXT NOT NULL
            )
        """)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future migrations go here without dropping user data
    }

    fun getStateJson(): String {
        val db = readableDatabase
        db.rawQuery("SELECT v FROM kv_store WHERE k = ?", arrayOf("app_state")).use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return "{}"
    }

    fun saveStateJson(json: String) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("k", "app_state")
            put("v", json)
            put("updated_at", System.currentTimeMillis())
        }
        db.insertWithOnConflict("kv_store", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun appendAudit(actor: String, role: String, action: String) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("ts", System.currentTimeMillis())
            put("actor", actor.ifBlank { "المالك" })
            put("role", role.ifBlank { "owner" })
            put("action", action)
        }
        db.insert("audit_log", null, cv)
        // Keep latest 500 records
        db.execSQL("DELETE FROM audit_log WHERE id NOT IN (SELECT id FROM audit_log ORDER BY id DESC LIMIT 500)")
    }

    fun getAuditLog(limit: Int = 80): JSONArray {
        val arr = JSONArray()
        readableDatabase.rawQuery(
            "SELECT ts, actor, role, action FROM audit_log ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                arr.put(JSONObject().apply {
                    put("t", c.getLong(0))
                    put("actor", c.getString(1))
                    put("role", c.getString(2))
                    put("x", c.getString(3))
                })
            }
        }
        return arr
    }

    fun recordVoltageSample(routerHost: String, volts: Double, temp: Double?) {
        if (routerHost.isBlank() || volts <= 0.0) return
        val db = writableDatabase
        val now = System.currentTimeMillis()
        // Throttle to at most 1 sample every 60 seconds per router
        db.rawQuery(
            "SELECT ts FROM voltage_history WHERE router_host = ? ORDER BY ts DESC LIMIT 1",
            arrayOf(routerHost)
        ).use { c ->
            if (c.moveToFirst() && now - c.getLong(0) < 55_000L) return
        }
        val cv = ContentValues().apply {
            put("router_host", routerHost)
            put("ts", now)
            put("volts", volts)
            if (temp != null) put("temp", temp) else putNull("temp")
        }
        db.insert("voltage_history", null, cv)
        // Prune records older than 48 hours
        db.delete("voltage_history", "ts < ?", arrayOf((now - 48L * 3600_000L).toString()))
    }

    /**
     * Computes 24-hour voltage curve, discharge slope (V/h), and estimated hours before low-voltage cutoff.
     */
    fun getVoltageAnalytics(routerHost: String): JSONObject {
        val out = JSONObject()
        val points = JSONArray()
        val since = System.currentTimeMillis() - 24L * 3600_000L
        val samples = mutableListOf<Pair<Long, Double>>()

        readableDatabase.rawQuery(
            "SELECT ts, volts FROM voltage_history WHERE router_host = ? AND ts >= ? ORDER BY ts ASC",
            arrayOf(routerHost, since.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val ts = c.getLong(0)
                val v = c.getDouble(1)
                samples.add(ts to v)
                points.put(JSONObject().put("t", ts).put("v", v))
            }
        }

        out.put("points", points)
        if (samples.size >= 2) {
            val latest = samples.last()
            // Compare against point from ~1 to 3 hours ago (or earliest)
            val lookback = samples.firstOrNull { latest.first - it.first <= 3L * 3600_000L } ?: samples.first()
            val dtHours = (latest.first - lookback.first) / 3_600_000.0
            val dv = latest.second - lookback.second
            val slopePerHour = if (dtHours > 0.05) dv / dtHours else 0.0
            out.put("current", latest.second)
            out.put("slopePerHour", slopePerHour)

            // Detect 24V vs 12V battery bank automatically
            val cutoff = if (latest.second > 18.0) 21.6 else 11.2
            out.put("cutoff", cutoff)
            if (slopePerHour < -0.02 && latest.second > cutoff) {
                val hoursLeft = ((latest.second - cutoff) / (-slopePerHour)).coerceIn(0.1, 48.0)
                out.put("hoursLeft", hoursLeft)
                out.put("status", if (hoursLeft < 2.5) "critical" else "draining")
            } else if (slopePerHour > 0.03) {
                out.put("status", "charging")
            } else {
                out.put("status", "stable")
            }
        } else {
            out.put("status", "collecting")
        }
        return out
    }
}
