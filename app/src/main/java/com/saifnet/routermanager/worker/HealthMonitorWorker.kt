package com.saifnet.routermanager.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.saifnet.routermanager.data.NovaDatabase
import com.saifnet.routermanager.network.ConnectionConfig
import com.saifnet.routermanager.network.NetworkToolsNative
import com.saifnet.routermanager.network.RouterOsEngine
import org.json.JSONObject

class HealthMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("nova_monitor_v6", Context.MODE_PRIVATE)
        val raw = prefs.getString("cfg", null) ?: return Result.success()
        val cfg = runCatching { JSONObject(raw) }.getOrNull() ?: return Result.success()
        if (!cfg.optBoolean("enabled", false)) return Result.success()

        val host = cfg.optString("host")
        if (host.isBlank()) return Result.success()
        val name = cfg.optString("name", host)
        val port = cfg.optInt("port", 8728)
        val user = cfg.optString("user", "admin")
        val pass = cfg.optString("pass", "")
        val mode = cfg.optString("mode", "api")
        val cpuLim = cfg.optInt("cpuMax", 85)
        val tempLim = cfg.optInt("tempMax", 68)
        val voltMin = cfg.optDouble("voltMin", 22.0)
        val tgToken = cfg.optString("tgToken", "")
        val tgChat = cfg.optString("tgChat", "")

        val engine = RouterOsEngine()
        val db = NovaDatabase(applicationContext)
        try {
            engine.connect(ConnectionConfig(host, port, user, pass, mode))
            val resArr = engine.execute(listOf("/system/resource/print"))
            val res = resArr.optJSONObject(0) ?: JSONObject()
            val cpu = res.optString("cpu-load", "0").toIntOrNull() ?: 0

            val alerts = mutableListOf<String>()
            if (cpu >= cpuLim) alerts.add("ضغط المعالج مرتفع: $cpu%")

            val healthArr = runCatching { engine.execute(listOf("/system/health/print")) }.getOrNull()
            var measuredTemp: Double? = null
            var measuredVolt: Double? = null
            if (healthArr != null) {
                for (i in 0 until healthArr.length()) {
                    val h = healthArr.optJSONObject(i) ?: continue
                    val n = h.optString("name").lowercase()
                    val v = h.optString("value").toDoubleOrNull()
                    if (n.contains("temp") && v != null) {
                        measuredTemp = v
                        if (v >= tempLim) alerts.add("حرارة الراوتر مرتفعة: ${v.toInt()}°C")
                    } else if (n.contains("volt") && v != null) {
                        val realV = if (v > 100) v / 10.0 else v
                        measuredVolt = realV
                        if (realV > 5.0 && realV <= voltMin) {
                            alerts.add("هبوط فولتية البطارية: ${String.format("%.1f", realV)}V")
                        }
                    }
                }
            }
            if (measuredVolt != null) {
                db.recordVoltageSample(host, measuredVolt, measuredTemp)
            }

            // Check down enabled ethernet ports
            val ifArr = runCatching {
                engine.execute(listOf("/interface/print", "=.proplist=name,type,running,disabled"))
            }.getOrNull()
            if (ifArr != null) {
                val downList = mutableListOf<String>()
                for (i in 0 until ifArr.length()) {
                    val item = ifArr.optJSONObject(i) ?: continue
                    if (item.optString("type") == "ether" &&
                        item.optString("disabled") != "true" &&
                        item.optString("running") == "false"
                    ) {
                        downList.add(item.optString("name"))
                    }
                }
                if (downList.isNotEmpty()) {
                    alerts.add("منافذ مفصولة: ${downList.joinToString(", ")}")
                }
            }

            if (alerts.isNotEmpty()) {
                val summary = alerts.joinToString("\n• ")
                notify("تنبيه راوتر $name", alerts.joinToString(" • "))
                if (tgToken.isNotBlank() && tgChat.isNotBlank()) {
                    runCatching {
                        NetworkToolsNative.sendTelegramMessage(
                            tgToken,
                            tgChat,
                            "⚠️ <b>تنبيه Nova v6 — $name ($host)</b>\n• $summary"
                        )
                    }
                }
            }
        } catch (e: Exception) {
            val msg = "تعذّر الوصول إلى $host:$port (${e.message ?: "انقطاع"})"
            notify("انقطاع الاتصال بـ $name", msg)
            if (tgToken.isNotBlank() && tgChat.isNotBlank()) {
                runCatching {
                    NetworkToolsNative.sendTelegramMessage(
                        tgToken,
                        tgChat,
                        "🔴 <b>انقطاع الاتصال بالراوتر $name</b>\n$msg"
                    )
                }
            }
        } finally {
            engine.disconnect()
            db.close()
        }
        return Result.success()
    }

    private fun notify(title: String, body: String) {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val chId = "nova_v6_alerts"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(chId, "تنبيهات Nova v6", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val n = NotificationCompat.Builder(applicationContext, chId)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify((System.currentTimeMillis() % 9999).toInt(), n)
    }
}
