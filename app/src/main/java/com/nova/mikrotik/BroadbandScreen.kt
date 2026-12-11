package com.nova.mikrotik

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.ConnectException
import java.net.SocketTimeoutException

private const val BB_POLL_MS = 4000L

class Sub(
    val id: String,
    val name: String,
    val profile: String,
    val disabled: Boolean,
    val comment: String,
    val activeId: String?,
    val address: String,
    val down: Double,
    val up: Double
) {
    val online: Boolean get() = activeId != null
}

class Plan(val name: String, val rate: String)

private class SecretRow(
    val id: String,
    val name: String,
    val profile: String,
    val disabled: Boolean,
    val comment: String
)

enum class BbFilter(val label: String) {
    ALL("الكل"),
    ONLINE("متصل"),
    OFFLINE("غير متصل"),
    DISABLED("معطّل");

    fun matches(s: Sub): Boolean = when (this) {
        ALL -> true
        ONLINE -> s.online
        OFFLINE -> !s.online && !s.disabled
        DISABLED -> s.disabled
    }
}

sealed interface BbAction {
    data object Enable : BbAction
    data object Disable : BbAction
    data object Kick : BbAction
    data class SetProfile(val profile: String) : BbAction
}

private fun bbErr(e: Exception): String = when (e) {
    is SocketTimeoutException -> "انتهت المهلة: الراوتر لا يستجيب"
    is ConnectException -> "تعذّر الاتصال بالراوتر"
    else -> e.message ?: e.javaClass.simpleName
}

class BbState {
    var subs by mutableStateOf<List<Sub>>(emptyList())
        private set
    var plans by mutableStateOf<List<Plan>>(emptyList())
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set
    var busy by mutableStateOf<String?>(null)
        private set
    var selected by mutableStateOf<Set<String>>(emptySet())
    var notice by mutableStateOf<String?>(null)

    private val lock = Mutex()
    private var secrets: List<SecretRow> = emptyList()
    private var lastAt = 0L
    private var lastBytes: Map<String, Pair<Long, Long>> = emptyMap()
    private var tick = 0

    fun resetClock() {
        lastAt = 0L
        lastBytes = emptyMap()
    }

    suspend fun refresh(api: RouterApi, full: Boolean = false) {
        lock.withLock { doRefresh(api, full) }
    }

    private suspend fun doRefresh(api: RouterApi, full: Boolean) {
        try {
            if (full || tick % 5 == 0) {
                secrets = api.list("ppp/secret").map {
                    SecretRow(
                        id = it[".id"].orEmpty(),
                        name = it["name"].orEmpty(),
                        profile = it["profile"].orEmpty(),
                        disabled = it["disabled"] == "true",
                        comment = it["comment"].orEmpty()
                    )
                }
                plans = api.list("ppp/profile").map {
                    Plan(it["name"].orEmpty(), it["rate-limit"].orEmpty())
                }
            }
            val act = api.list("ppp/active")
            val ifs = api.list("interface?type=pppoe-in")
            tick++

            val now = SystemClock.elapsedRealtime()
            val dt = if (lastAt == 0L) 0.0 else (now - lastAt) / 1000.0
            val cur = HashMap<String, Pair<Long, Long>>()
            val rt = HashMap<String, Pair<Double, Double>>()
            for (i in ifs) {
                val n = i["name"] ?: continue
                val rx = i["rx-byte"]?.toLongOrNull() ?: continue
                val tx = i["tx-byte"]?.toLongOrNull() ?: continue
                cur[n] = rx to tx
                val p = lastBytes[n]
                if (p != null && dt > 0.2) {
                    val a = (rx - p.first).coerceAtLeast(0L) * 8 / dt
                    val b = (tx - p.second).coerceAtLeast(0L) * 8 / dt
                    rt[n] = a to b
                }
            }
            lastBytes = cur
            lastAt = now

            val actByName = act.associateBy { it["name"].orEmpty() }
            val list = secrets.map { s ->
                val a = actByName[s.name]
                val r = rt["<pppoe-${s.name}>"]
                Sub(
                    id = s.id,
                    name = s.name,
                    profile = s.profile,
                    disabled = s.disabled,
                    comment = s.comment,
                    activeId = a?.get(".id"),
                    address = a?.get("address").orEmpty(),
                    down = r?.second ?: 0.0,
                    up = r?.first ?: 0.0
                )
            }.sortedBy { it.name.lowercase() }
            subs = list

            if (selected.isNotEmpty()) {
                val ids = list.mapTo(HashSet()) { it.id }
                selected = selected.filterTo(HashSet()) { it in ids }
            }
            error = null
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = bbErr(e)
        }
    }

    private suspend fun kick(api: RouterApi, s: Sub) {
        val a = s.activeId ?: return
        api.remove("ppp/active/$a")
    }

    suspend fun perform(api: RouterApi, action: BbAction) {
        val targets = subs.filter { it.id in selected }
        if (targets.isEmpty()) return
        var ok = 0
        var fail = 0
        var firstErr: String? = null
        try {
            for ((i, s) in targets.withIndex()) {
                busy = "${i + 1} / ${targets.size}"
                try {
                    when (action) {
                        BbAction.Enable ->
                            api.set("ppp/secret/${s.id}", mapOf("disabled" to "false"))
                        BbAction.Disable -> {
                            api.set("ppp/secret/${s.id}", mapOf("disabled" to "true"))
                            kick(api, s)
                        }
                        BbAction.Kick -> kick(api, s)
                        is BbAction.SetProfile -> {
                            api.set("ppp/secret/${s.id}", mapOf("profile" to action.profile))
                            kick(api, s)
                        }
                    }
                    ok++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    fail++
                    if (firstErr == null) firstErr = bbErr(e)
                }
            }
        } finally {
            busy = null
        }
        notice = if (fail == 0) {
            "تم التنفيذ على $ok مشترك"
        } else {
            "نجح $ok وفشل $fail. أول خطأ: $firstErr"
        }
        selected = emptySet()
        refresh(api, full = true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BroadbandScreen(app: AppState) {
    val cfg = app.active
    val api = app.api
    if (cfg == null || api == null) return

    val st = remember(api) { BbState() }
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(BbFilter.ALL) }
    var pending by remember { mutableStateOf<BbAction?>(null) }
    var pickPlan by remember { mutableStateOf(false) }

    LaunchedEffect(api, st, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            st.resetClock()
            while (true) {
                if (st.busy == null) st.refresh(api)
                delay(BB_POLL_MS)
            }
        }
    }

    val q = query.trim()
    val shown = remember(st.subs, q, filter) {
        st.subs.filter { s ->
            val textOk = q.isEmpty() ||
                s.name.contains(q, ignoreCase = true) ||
                s.comment.contains(q, ignoreCase = true)
            filter.matches(s) && textOk
        }
    }
    val counts = remember(st.subs) {
        BbFilter.entries.associateWith { f -> st.subs.count { f.matches(it) } }
    }
    val rateOf = remember(st.plans) { st.plans.associate { it.name to it.rate } }
    val shownIds = shown.map { it.id }
    val allSel = shownIds.isNotEmpty() && shownIds.all { it in st.selected }

    fun toggle(id: String) {
        st.selected = if (id in st.selected) st.selected - id else st.selected + id
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("بحث بالاسم أو الملاحظة") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BbFilter.entries.forEach { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text("${f.label} (${counts[f] ?: 0})") }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = allSel,
                    onCheckedChange = {
                        st.selected = if (allSel) st.selected - shownIds.toSet() else st.selected + shownIds
                    }
                )
                Text("تحديد كل المعروض (${shown.size})", style = MaterialTheme.typography.bodyMedium)
            }
            st.error?.let { Banner("تعذّر التحديث: $it", NovaRed) }
            st.notice?.let { Banner(it, NovaGreen) { st.notice = null } }
        }

        when {
            !st.loaded -> Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (st.error == null) CircularProgressIndicator()
            }
            shown.isEmpty() -> Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text("لا يوجد مشتركون مطابقون", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(shown, key = { it.id }) { s ->
                    SubRow(
                        s = s,
                        checked = s.id in st.selected,
                        rate = rateOf[s.profile].orEmpty(),
                        onToggle = { toggle(s.id) }
                    )
                }
            }
        }

        if (st.selected.isNotEmpty() || st.busy != null) {
            BulkBar(
                count = st.selected.size,
                busy = st.busy,
                onClear = { st.selected = emptySet() },
                onEnable = { pending = BbAction.Enable },
                onDisable = { pending = BbAction.Disable },
                onKick = { pending = BbAction.Kick },
                onPlan = { pickPlan = true }
            )
        }
    }

    pending?.let { act ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("تأكيد") },
            text = { Text(confirmText(act, st.selected.size)) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    scope.launch { st.perform(api, act) }
                }) { Text("تنفيذ") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("إلغاء") } }
        )
    }

    if (pickPlan) {
        AlertDialog(
            onDismissRequest = { pickPlan = false },
            title = { Text("اختر الباقة") },
            text = {
                LazyColumn {
                    items(st.plans, key = { it.name }) { p ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    pickPlan = false
                                    pending = BbAction.SetProfile(p.name)
                                }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Num(p.name, weight = FontWeight.Bold)
                            if (p.rate.isBlank()) {
                                Text("بدون حد", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Num(p.rate, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pickPlan = false }) { Text("إلغاء") } }
        )
    }
}

private fun confirmText(a: BbAction, n: Int): String = when (a) {
    BbAction.Enable -> "تفعيل $n مشترك؟"
    BbAction.Disable -> "تعطيل $n مشترك وقطع اتصال المتصلين منهم؟"
    BbAction.Kick -> "قطع اتصال $n مشترك؟ سيعيدون الاتصال تلقائياً."
    is BbAction.SetProfile ->
        "نقل $n مشترك إلى الباقة «${a.profile}» وقطع اتصال المتصلين منهم ليبدأ تطبيقها؟"
}

@Composable
private fun Num(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = Color.Unspecified,
    weight: FontWeight? = null
) {
    Text(
        text,
        modifier,
        color = color,
        fontWeight = weight,
        style = style.copy(textDirection = TextDirection.Ltr),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun Dot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

@Composable
private fun Banner(text: String, color: Color, onClick: (() -> Unit)? = null) {
    Text(
        text,
        color = color,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp)
    )
}

@Composable
private fun SubRow(s: Sub, checked: Boolean, rate: String, onToggle: () -> Unit) {
    val variant = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall
    NCard(Modifier.clickable(onClick = onToggle)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(
                        when {
                            s.disabled -> NovaRed
                            s.online -> NovaGreen
                            else -> MaterialTheme.colorScheme.outline
                        }
                    )
                    Spacer(Modifier.width(6.dp))
                    Num(s.name, weight = FontWeight.Bold)
                }
                Row {
                    Num(s.profile, style = small, color = variant)
                    if (rate.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Num(rate, style = small, color = variant)
                    }
                }
                if (s.comment.isNotBlank()) {
                    Text(
                        s.comment,
                        style = small,
                        color = variant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                when {
                    s.disabled -> Text("معطّل", style = small, color = NovaRed)
                    s.online -> {
                        Num("↓ ${fmtBits(s.down)}", style = small)
                        Num("↑ ${fmtBits(s.up)}", style = small)
                        if (s.address.isNotBlank()) {
                            Num(s.address, style = MaterialTheme.typography.labelSmall, color = variant)
                        }
                    }
                    else -> Text("غير متصل", style = small, color = variant)
                }
            }
        }
    }
}

@Composable
private fun BulkBar(
    count: Int,
    busy: String?,
    onClear: () -> Unit,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onKick: () -> Unit,
    onPlan: () -> Unit
) {
    val idle = busy == null
    Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (idle) {
                    Text("المحدد: $count", fontWeight = FontWeight.Bold)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("جارٍ التنفيذ ")
                        Num(busy.orEmpty())
                    }
                }
                TextButton(onClick = onClear, enabled = idle) { Text("إلغاء التحديد") }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(onClick = onPlan, enabled = idle) { Text("تغيير الباقة") }
                FilledTonalButton(onClick = onEnable, enabled = idle) { Text("تفعيل") }
                FilledTonalButton(onClick = onDisable, enabled = idle) { Text("تعطيل") }
                FilledTonalButton(onClick = onKick, enabled = idle) { Text("قطع الاتصال") }
            }
        }
    }
}
