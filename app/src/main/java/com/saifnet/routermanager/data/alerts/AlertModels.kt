package com.saifnet.routermanager.data.alerts

enum class AlertSeverity(val label: String, val priority: Int) {
    CRITICAL("حرج / فصل", 0),
    SECURITY("أمان واختراق", 1),
    FLAPPING("تقطيع PPPoE", 2),
    SYSTEM("نظام وموارد", 3)
}

enum class AlertActionType {
    NONE,
    BLOCK_IP,
    KICK_PPPOE,
    INSPECT_INTERFACE
}

data class RouterConnectionConfig(
    val host: String,          // مثال: 192.168.88.1
    val port: Int = 443,       // 443 لـ HTTPS أو 80 لـ HTTP
    val useHttps: Boolean = true,
    val username: String,
    val password: String
) {
    val baseUrl: String
        get() = "${if (useHttps) "https" else "http"}://$host:$port"
}

data class RawLogEntry(
    val id: String,
    val time: String,
    val topics: String,
    val message: String
)

data class SmartAlert(
    val id: String,
    val title: String,
    val subtitle: String,
    val rawMessage: String,
    val topics: String,
    val time: String,
    val severity: AlertSeverity,
    val entityTag: String? = null,
    val vectorTag: String? = null,      // نوع الهجوم أو البروتوكول (WinBox / SSH / PPPoE / SFP)
    val repeatCount: Int = 1,
    val actionType: AlertActionType = AlertActionType.NONE,
    val history: List<RawLogEntry> = emptyList()
)

data class NetworkHealthSnapshot(
    val stabilityScore: Int = 100,
    val statusLabel: String = "مستقر تماماً",
    val criticalCount: Int = 0,
    val securityCount: Int = 0,
    val flappingCount: Int = 0,
    val systemCount: Int = 0,
    val massOutageDetected: Boolean = false,
    val massOutageUsers: Int = 0,
    val activityBuckets: List<Float> = List(16) { 0.1f }
)

data class AlertAnalysisBundle(
    val alerts: List<SmartAlert>,
    val health: NetworkHealthSnapshot
)
