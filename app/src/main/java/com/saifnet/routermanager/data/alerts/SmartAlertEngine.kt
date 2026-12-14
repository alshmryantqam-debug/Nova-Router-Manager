package com.saifnet.routermanager.data.alerts

import org.json.JSONArray
import kotlin.math.max
import kotlin.math.min

object SmartAlertEngine {

    private val ipRegex = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""")
    private val pppUserRegex = Regex("""<pppoe-([^>]+)>|user\s+([^\s:,]+)|^([^\s:]+):""")
    private val ifaceRegex = Regex(
        """\b(ether\d+|sfp[-\w]*|qsfp[-\w]*|wlan\d+|bridge\d*|vlan\d*|pppoe-out\d*)\b""",
        RegexOption.IGNORE_CASE
    )
    private val viaRegex = Regex("""via\s+(winbox|ssh|api|web|telnet|ftp|local)""", RegexOption.IGNORE_CASE)

    fun parseRawJson(jsonString: String): List<RawLogEntry> {
        val list = mutableListOf<RawLogEntry>()
        val trimmed = jsonString.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        val array = JSONArray(trimmed)
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            list.add(
                RawLogEntry(
                    id = obj.optString(".id", "log_$i"),
                    time = obj.optString("time", "--:--:--"),
                    topics = obj.optString("topics", ""),
                    message = obj.optString("message", "")
                )
            )
        }
        return list
    }

    fun analyze(logs: List<RawLogEntry>): AlertAnalysisBundle {
        if (logs.isEmpty()) {
            return AlertAnalysisBundle(
                alerts = emptyList(),
                health = NetworkHealthSnapshot()
            )
        }

        val alerts = mutableListOf<SmartAlert>()
        val pppDropsByUser = linkedMapOf<String, MutableList<RawLogEntry>>()
        val authFailsByIp = linkedMapOf<String, MutableList<RawLogEntry>>()
        val linkDownByIface = linkedMapOf<String, MutableList<RawLogEntry>>()

        // بناء 16 عمود قياس لكثافة الأحداث على مدار السجل
        val buckets = IntArray(16)
        val bucketSize = max(1, logs.size / 16)

        logs.forEachIndexed { idx, log ->
            val msgLower = log.message.lowercase()
            val topicsLower = log.topics.lowercase()
            val bucketIdx = min(15, idx / bucketSize)

            val isImportant =
                msgLower.contains("link down") ||
                topicsLower.contains("critical") ||
                topicsLower.contains("error") ||
                msgLower.contains("login failure") ||
                msgLower.contains("authentication failed") ||
                msgLower.contains("disconnected") ||
                msgLower.contains("terminating")

            if (isImportant) {
                buckets[bucketIdx]++
            }
        }

        // مسح عكسي حتى تظهر الأحداث الأحدث أولاً
        for (log in logs.reversed()) {
            val msgLower = log.message.lowercase()
            val topicsLower = log.topics.lowercase()

            when {
                // 1. فصل منفذ / لينك فيزيائي
                msgLower.contains("link down") -> {
                    val iface = ifaceRegex.find(log.message)?.value ?: "منفذ غير محدد"
                    linkDownByIface.getOrPut(iface) { mutableListOf() }.add(log)
                }

                // 2. أخطاء حرجة بالنظام (إعادة إقلاع مفاجئة / طاقة / حرارة / Watchdog)
                topicsLower.contains("critical") ||
                msgLower.contains("rebooted without proper shutdown") ||
                msgLower.contains("watchdog") ||
                msgLower.contains("voltage") ||
                msgLower.contains("overheat") -> {
                    alerts.add(
                        SmartAlert(
                            id = "crit_${log.id}",
                            title = if (msgLower.contains("rebooted")) "إعادة إقلاع غير متوقعة للراوتر" else "إنذار نظام حرج",
                            subtitle = if (msgLower.contains("rebooted"))
                                "انقطعت الكهرباء أو أُعيد تشغيل الراوتر قسرياً — راجع البطارية والمحول"
                            else
                                log.message,
                            rawMessage = log.message,
                            topics = log.topics,
                            time = log.time,
                            severity = AlertSeverity.CRITICAL,
                            vectorTag = "SYSTEM-CRIT",
                            history = listOf(log)
                        )
                    )
                }

                // 3. محاولات اختراق ودخول فاشلة
                msgLower.contains("login failure") ||
                msgLower.contains("authentication failed") ||
                msgLower.contains("wrong password") -> {
                    val ip = ipRegex.find(log.message)?.value ?: "مصدر محلي"
                    authFailsByIp.getOrPut(ip) { mutableListOf() }.add(log)
                }

                // 4. انقطاع أو تقطيع PPPoE
                (topicsLower.contains("pppoe") || topicsLower.contains("ppp")) &&
                (msgLower.contains("disconnected") || msgLower.contains("terminating") || msgLower.contains("peer is not responding")) -> {
                    val match = pppUserRegex.find(log.message)
                    val user = match?.groups?.drop(1)?.firstOrNull { it != null }?.value
                        ?.trim('<', '>', ':') ?: "مشترك غير محدد"
                    pppDropsByUser.getOrPut(user) { mutableListOf() }.add(log)
                }

                // 5. مشاكل موارد (DHCP ممتلئ / أخطاء سكربت / تحذيرات)
                topicsLower.contains("error") ||
                msgLower.contains("no free leases") ||
                msgLower.contains("offering lease") && msgLower.contains("failed") -> {
                    alerts.add(
                        SmartAlert(
                            id = "sys_${log.id}",
                            title = if (msgLower.contains("no free leases")) "امتلاء نطاق الـ DHCP Pool" else "خطأ تشغيلي في الراوتر",
                            subtitle = log.message,
                            rawMessage = log.message,
                            topics = log.topics,
                            time = log.time,
                            severity = AlertSeverity.SYSTEM,
                            vectorTag = log.topics.uppercase().take(12),
                            history = listOf(log)
                        )
                    )
                }
            }
        }

        // تجميع فصل المنافذ (Port Flapping Detection)
        linkDownByIface.forEach { (iface, entries) ->
            val latest = entries.first()
            alerts.add(
                SmartAlert(
                    id = "iface_${iface}_${latest.id}",
                    title = if (entries.size > 1) "اهتزاز وفصل متكرر: $iface" else "انقطاع المنفذ: $iface",
                    subtitle = if (entries.size > 1)
                        "فصل المنفذ ${entries.size} مرات — افحص الكابل، الفيشة RJ45/SFP، أو طاقة البور"
                    else
                        "هبط اللينك الفيزيائي على المنفذ $iface",
                    rawMessage = latest.message,
                    topics = latest.topics,
                    time = latest.time,
                    severity = AlertSeverity.CRITICAL,
                    entityTag = iface,
                    vectorTag = "LINK-DOWN",
                    repeatCount = entries.size,
                    actionType = if (iface != "منفذ غير محدد") AlertActionType.INSPECT_INTERFACE else AlertActionType.NONE,
                    history = entries.take(6)
                )
            )
        }

        // تجميع محاولات الاختراق حسب الـ IP
        authFailsByIp.forEach { (ip, entries) ->
            val latest = entries.first()
            val vector = viaRegex.find(latest.message)?.groupValues?.getOrNull(1)?.uppercase() ?: "AUTH"
            alerts.add(
                SmartAlert(
                    id = "sec_${ip}_${latest.id}",
                    title = if (entries.size >= 3) "هجوم تخمين كلمة مرور ($vector)" else "دخول فاشل ($vector)",
                    subtitle = if (entries.size >= 3)
                        "تم رصد ${entries.size} محاولات فاشلة متتالية من $ip — يُنصح بالحظر الفوري"
                    else
                        "محاولة تسجيل دخول غير مصرح بها من العنوان $ip",
                    rawMessage = latest.message,
                    topics = latest.topics,
                    time = latest.time,
                    severity = AlertSeverity.SECURITY,
                    entityTag = ip,
                    vectorTag = vector,
                    repeatCount = entries.size,
                    actionType = if (ip != "مصدر محلي") AlertActionType.BLOCK_IP else AlertActionType.NONE,
                    history = entries.take(6)
                )
            )
        }

        // كاشف الانقطاع الجماعي (هبوط سيكتور أو برج كامل: 5 مشتركين فأكثر فصلوا)
        val distinctDroppedUsers = pppDropsByUser.keys.filter { it != "مشترك غير محدد" }
        val massOutageDetected = distinctDroppedUsers.size >= 5
        if (massOutageDetected) {
            val latestTime = pppDropsByUser.values.firstOrNull()?.firstOrNull()?.time ?: "--:--:--"
            val sampleUsers = distinctDroppedUsers.take(5).joinToString("، ")
            alerts.add(
                SmartAlert(
                    id = "mass_outage_${distinctDroppedUsers.size}",
                    title = "انقطاع جماعي (${distinctDroppedUsers.size} مشترك PPPoE)",
                    subtitle = "احتمال هبوط سيكتور أو برج رئيسي أو كهرباء نقطة بث — عينة: $sampleUsers",
                    rawMessage = "Mass PPPoE disconnect detected across ${distinctDroppedUsers.size} accounts: $sampleUsers",
                    topics = "pppoe,critical",
                    time = latestTime,
                    severity = AlertSeverity.CRITICAL,
                    entityTag = "${distinctDroppedUsers.size} مشترك",
                    vectorTag = "SECTOR-DROP",
                    repeatCount = distinctDroppedUsers.size,
                    actionType = AlertActionType.NONE,
                    history = pppDropsByUser.values.map { it.first() }.take(6)
                )
            )
        }

        // تجميع تقطيع المشتركين الفردي
        pppDropsByUser.forEach { (user, entries) ->
            val latest = entries.first()
            val isFlapping = entries.size >= 2
            alerts.add(
                SmartAlert(
                    id = "ppp_${user}_${latest.id}",
                    title = if (isFlapping) "تقطيع متكرر: $user" else "فصل مشترك: $user",
                    subtitle = if (isFlapping)
                        "فصل وأعاد الاتصال ${entries.size} مرات — تحقق من إشارة الصحن أو سلك الـ LAN"
                    else
                        "انقطعت جلسة الـ PPPoE لهذا الحساب",
                    rawMessage = latest.message,
                    topics = latest.topics,
                    time = latest.time,
                    severity = AlertSeverity.FLAPPING,
                    entityTag = user,
                    vectorTag = "PPPoE",
                    repeatCount = entries.size,
                    actionType = if (user != "مشترك غير محدد") AlertActionType.KICK_PPPOE else AlertActionType.NONE,
                    history = entries.take(6)
                )
            )
        }

        val sorted = alerts.sortedWith(
            compareBy<SmartAlert> { it.severity.priority }
                .thenByDescending { it.repeatCount }
        )

        val critCount = sorted.count { it.severity == AlertSeverity.CRITICAL }
        val secCount = sorted.count { it.severity == AlertSeverity.SECURITY }
        val flapCount = sorted.count { it.severity == AlertSeverity.FLAPPING }
        val sysCount = sorted.count { it.severity == AlertSeverity.SYSTEM }

        // حساب مؤشر الاستقرار الفعلي (0 إلى 100)
        var score = 100
        if (massOutageDetected) score -= 35
        score -= (critCount * 14)
        score -= (secCount * 8)
        score -= (min(flapCount, 10) * 3)
        score -= (sysCount * 4)
        score = score.coerceIn(5, 100)

        val statusLabel = when {
            score >= 88 -> "أداء مثالي"
            score >= 65 -> "استقرار جيد"
            score >= 40 -> "تذبذب يحتاج متابعة"
            else -> "حالة طوارئ بالشبكة"
        }

        val maxBucket = max(1, buckets.maxOrNull() ?: 1)
        val normalizedBuckets = buckets.map { count ->
            if (count == 0) 0.12f else (count.toFloat() / maxBucket.toFloat()).coerceIn(0.2f, 1f)
        }

        return AlertAnalysisBundle(
            alerts = sorted,
            health = NetworkHealthSnapshot(
                stabilityScore = score,
                statusLabel = statusLabel,
                criticalCount = critCount,
                securityCount = secCount,
                flappingCount = flapCount,
                systemCount = sysCount,
                massOutageDetected = massOutageDetected,
                massOutageUsers = distinctDroppedUsers.size,
                activityBuckets = normalizedBuckets
            )
        )
    }
}
