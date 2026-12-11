package com.nova.mikrotik

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val HS_POLL_MS = 5000L
private const val MAX_BATCH = 500

// ---------- النماذج ----------

class HsProfile(val name: String, val rate: String)

class HsUser(
    val id: String,
    val name: String,
    val password: String,
    val profile: String,
    val comment: String,
    val disabled: Boolean,
    val uptime: String,
    val usedMs: Double,
    val limitUptime: String,
    val limitMs: Double,
    val bytes: Double,
    val limitBytes: Double,
    val activeId: String?,
    val address: String
) {
    val online: Boolean get() = activeId != null
    val unused: Boolean get() = usedMs == 0.0 && bytes == 0.0
    val expired: Boolean
        get() = (limitMs > 0 && usedMs >= limitMs) || (limitBytes > 0 && bytes >= limitBytes)
}

private fun HsUser.toCard() = HsCard(
    name = name,
    password = password,
    time = if (limitMs > 0) limitUptime else "",
    data = if (limitBytes > 0) fmtBytes(limitBytes) else ""
)

enum class HsFilter(val label: String) {
    ALL("الكل"),
    ONLINE("متصل"),
    UNUSED("غير مستخدم"),
    EXPIRED("منتهي"),
    DISABLED("معطّل");

    fun matches(u: HsUser): Boolean = when (this) {
        ALL -> true
        ONLINE -> u.online
        UNUSED -> u.unused && !u.disabled
        EXPIRED -> u.expired
        DISABLED -> u.disabled
    }
}

sealed interface HsAction {
    data object Enable : HsAction
    data object Disable : HsAction
    data object Kick : HsAction
    data object Delete : HsAction
}

class GenSpec(
    val count: Int,
    val prefix: String,
    val length: Int,
    val digitsOnly: Boolean,
    val samePass: Boolean,
    val profile: String,
    val limitUptime: String,
    val limitBytes: String,
    val comment: String,
    val title: String
)

class GenResult(
    val cards: List<HsCard>,
    val title: String,
    val failed: Int,
    val error: String?
)

private fun hsErr(e: Exception): String {
    val m = when (e) {
        is SocketTimeoutException -> "انتهت المهلة: الراوتر لا يستجيب"
        is ConnectException -> "تعذّر الاتصال بالراوتر"
        else -> e.message ?: e.javaClass.simpleName
    }
    return if (m.contains("no such command", ignoreCase = true)) {
        "حزمة الهوتسبوت غير موجودة أو غير مفعّلة على الراوتر"
    } else m
}

// ---------- الحالة ----------

class HsState {
    var users by mutableStateOf<List<HsUser>>(emptyList())
        private set
    var profiles by mutableStateOf<List<HsProfile>>(emptyList())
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
    private var raw: List<Map<String, String>> = emptyList()
    private var tick = 0

    suspend fun refresh(api: RouterApi, full: Boolean = false) {
        lock.withLock { doRefresh(api, full) }
    }

    private suspend fun doRefresh(api: RouterApi, full: Boolean) {
        try {
            // المستخدمون قد يكونون بالآلاف: نحمّلهم أول مرة ثم كل 6 دورات (30 ثانية)
            if (full || tick % 6 == 0) {
                raw = api.list("ip/hotspot/user")
                profiles = api.list("ip/hotspot/user/profile").map {
                    HsProfile(it["name"].orEmpty(), it["rate-limit"].orEmpty())
                }
            }
            val act = api.list("ip/hotspot/active")
            tick++

            val actByUser = act.associateBy { it["user"].orEmpty() }
            val list = raw.map { u ->
                val name = u["name"].orEmpty()
                val a = actByUser[name]
                val up = u["uptime"].orEmpty()
                val lim = u["limit-uptime"].orEmpty()
                HsUser(
                    id = u[".id"].orEmpty(),
                    name = name,
                    password = u["password"].orEmpty(),
                    profile = u["profile"].orEmpty(),
                    comment = u["comment"].orEmpty(),
                    disabled = u["disabled"] == "true",
                    uptime = up,
                    usedMs = rosMs(up),
                    limitUptime = lim,
                    limitMs = rosMs(lim),
                    bytes = (u["bytes-in"]?.toDoubleOrNull() ?: 0.0) +
                        (u["bytes-out"]?.toDoubleOrNull() ?: 0.0),
                    limitBytes = u["limit-bytes-total"]?.toDoubleOrNull() ?: 0.0,
                    activeId = a?.get(".id"),
                    address = a?.get("address").orEmpty()
                )
            }.sortedBy { it.name.lowercase() }
            users = list

            if (selected.isNotEmpty()) {
                val ids = list.mapTo(HashSet()) { it.id }
                selected = selected.filterTo(HashSet()) { it in ids }
            }
            error = null
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = hsErr(e)
        }
    }

    private suspend fun kick(api: RouterApi, u: HsUser) {
        val a = u.activeId ?: return
        api.remove("ip/hotspot/active/$a")
    }

    suspend fun perform(api: RouterApi, action: HsAction) {
        val targets = users.filter { it.id in selected }
        if (targets.isEmpty()) return
        var ok = 0
        var fail = 0
        var firstErr: String? = null
        try {
            for ((i, u) in targets.withIndex()) {
                busy = "${i + 1} / ${targets.size}"
                try {
                    when (action) {
                        HsAction.Enable ->
                            api.set("ip/hotspot/user/${u.id}", mapOf("disabled" to "false"))
                        HsAction.Disable -> {
                            api.set("ip/hotspot/user/${u.id}", mapOf("disabled" to "true"))
                            kick(api, u)
                        }
                        HsAction.Kick -> kick(api, u)
                        HsAction.Delete -> {
                            kick(api, u)
                            api.remove("ip/hotspot/user/${u.id}")
                        }
                    }
                    ok++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    fail++
                    if (firstErr == null) firstErr = hsErr(e)
                }
            }
        } finally {
            busy = null
        }
        notice = if (fail == 0) "تم التنفيذ على $ok بطاقة" else "نجح $ok وفشل $fail. أول خطأ: $firstErr"
        selected = emptySet()
        refresh(api, full = true)
    }

    suspend fun generate(api: RouterApi, spec: GenSpec): GenResult {
        val rnd = SecureRandom()
        val charset = if (spec.digitsOnly) "0123456789" else "abcdefghjkmnpqrstuvwxyz23456789"
        fun rand(n: Int): String {
            val sb = StringBuilder()
            repeat(n) { sb.append(charset[rnd.nextInt(charset.length)]) }
            return sb.toString()
        }

        val taken = HashSet<String>()
        users.mapTo(taken) { it.name }
        val cards = ArrayList<HsCard>()
        var fail = 0
        var firstErr: String? = null
        try {
            for (i in 0 until spec.count) {
                busy = "${i + 1} / ${spec.count}"
                var created = false
                var attempts = 0
                while (!created && attempts < 6) {
                    attempts++
                    val name = spec.prefix + rand(spec.length)
                    if (name in taken) continue
                    val pass = if (spec.samePass) name else rand(spec.length)
                    val f = HashMap<String, String>()
                    f["name"] = name
                    f["password"] = pass
                    f["profile"] = spec.profile
                    if (spec.limitUptime.isNotBlank()) f["limit-uptime"] = spec.limitUptime
                    if (spec.limitBytes.isNotBlank()) f["limit-bytes-total"] = spec.limitBytes
                    if (spec.comment.isNotBlank()) f["comment"] = spec.comment
                    try {
                        api.add("ip/hotspot/user", f)
                        taken.add(name)
                        cards.add(HsCard(name, pass, spec.limitUptime, spec.limitBytes))
                        created = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val m = hsErr(e)
                        if (m.contains("already", ignoreCase = true)) {
                            taken.add(name)   // اسم مكرر: نجرب اسماً آخر
                        } else {
                            fail++
                            if (firstErr == null) firstErr = m
                            break
                        }
                    }
                }
                if (fail >= 3) break   // خطأ متكرر (باقة خاطئة أو صيغة حد غير صحيحة): نتوقف
            }
        } finally {
            busy = null
        }
        refresh(api, full = true)
        return GenResult(cards, spec.title, fail, firstErr)
    }
}

// ---------- الشاشة ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HotspotScreen(app: AppState) {
    val cfg = app.active
    val api = app.api
    if (cfg == null || api == null) return

    val st = remember(api) { HsState() }
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(HsFilter.ALL) }
    var pending by remember { mutableStateOf<HsAction?>(null) }
    var genOpen by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<GenResult?>(null) }

    LaunchedEffect(api, st, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (st.busy == null) st.refresh(api)
                delay(HS_POLL_MS)
            }
        }
    }

    val q = query.trim()
    val shown = remember(st.users, q, filter) {
        st.users.filter { u ->
            val textOk = q.isEmpty() ||
                u.name.contains(q, ignoreCase = true) ||
                u.comment.contains(q, ignoreCase = true)
            filter.matches(u) && textOk
        }
    }
    val counts = remember(st.users) {
        HsFilter.entries.associateWith { f -> st.users.count { f.matches(it) } }
    }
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
                placeholder = { Text("بحث بالاسم أو الدفعة (الملاحظة)") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HsFilter.entries.forEach { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text("${f.label} (${counts[f] ?: 0})") }
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = allSel,
                    onCheckedChange = {
                        st.selected = if (allSel) st.selected - shownIds.toSet() else st.selected + shownIds
                    }
                )
                Text("تحديد المعروض (${shown.size})", modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { genOpen = true }, enabled = st.busy == null) {
                    Text("توليد بطاقات")
                }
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
                Text("لا توجد بطاقات مطابقة", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            else -> LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(shown, key = { it.id }) { u ->
                    HsRow(u, u.id in st.selected) { toggle(u.id) }
                }
            }
        }

        if (st.selected.isNotEmpty() || st.busy != null) {
            HsBulkBar(
                count = st.selected.size,
                busy = st.busy,
                onClear = { st.selected = emptySet() },
                onPrint = {
                    val cards = st.users.filter { it.id in st.selected }.map { it.toCard() }
                    printCards(ctx, cfg.name, cards)
                },
                onEnable = { pending = HsAction.Enable },
                onDisable = { pending = HsAction.Disable },
                onKick = { pending = HsAction.Kick },
                onDelete = { pending = HsAction.Delete }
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
                }) {
                    Text(
                        "تنفيذ",
                        color = if (act == HsAction.Delete) NovaRed else Color.Unspecified
                    )
                }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("إلغاء") } }
        )
    }

    if (genOpen) {
        GenDialog(
            profiles = st.profiles,
            defaultTitle = cfg.name,
            onDismiss = { genOpen = false },
            onGo = { spec ->
                genOpen = false
                scope.launch { result = st.generate(api, spec) }
            }
        )
    }

    result?.let { r ->
        AlertDialog(
            onDismissRequest = { result = null },
            title = { Text("نتيجة التوليد") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("أُنشئت ${r.cards.size} بطاقة" + if (r.failed > 0) " وتعذّر ${r.failed}" else "")
                    r.error?.let { Banner(it, NovaRed) }
                    r.cards.firstOrNull()?.let { c ->
                        Text("مثال:", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Num(
                            if (c.name == c.password) c.name else "${c.name}  /  ${c.password}",
                            weight = FontWeight.Bold
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = r.cards.isNotEmpty(),
                    onClick = { printCards(ctx, r.title, r.cards) }
                ) { Text("طباعة") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        enabled = r.cards.isNotEmpty(),
                        onClick = { shareCards(ctx, r.title, r.cards) }
                    ) { Text("مشاركة") }
                    TextButton(onClick = { result = null }) { Text("إغلاق") }
                }
            }
        )
    }
}

private fun confirmText(a: HsAction, n: Int): String = when (a) {
    HsAction.Enable -> "تفعيل $n بطاقة؟"
    HsAction.Disable -> "تعطيل $n بطاقة وقطع اتصال المتصلين منها؟"
    HsAction.Kick -> "قطع اتصال $n بطاقة؟"
    HsAction.Delete -> "حذف $n بطاقة نهائياً؟ لا يمكن التراجع عن الحذف."
}

// ---------- نافذة توليد البطاقات ----------

private fun defaultBatch(): String =
    "Nova-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())

@Composable
private fun GField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    numeric: Boolean = false,
    ltr: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(
            textDirection = if (ltr) TextDirection.Ltr else TextDirection.Content
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun GenDialog(
    profiles: List<HsProfile>,
    defaultTitle: String,
    onDismiss: () -> Unit,
    onGo: (GenSpec) -> Unit
) {
    var count by rememberSaveable { mutableStateOf("50") }
    var prefix by rememberSaveable { mutableStateOf("") }
    var length by rememberSaveable { mutableStateOf("6") }
    var digits by rememberSaveable { mutableStateOf(true) }
    var same by rememberSaveable { mutableStateOf(true) }
    var profile by rememberSaveable { mutableStateOf(profiles.firstOrNull()?.name ?: "default") }
    var time by rememberSaveable { mutableStateOf("") }
    var data by rememberSaveable { mutableStateOf("") }
    var comment by rememberSaveable { mutableStateOf(defaultBatch()) }
    var title by rememberSaveable { mutableStateOf(defaultTitle) }

    val n = count.toIntOrNull()
    val len = length.toIntOrNull()
    val valid = n != null && n in 1..MAX_BATCH && len != null && len in 3..12 && profile.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("توليد بطاقات") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GField(count, { count = it.filter(Char::isDigit) }, "عدد البطاقات (حتى $MAX_BATCH)", numeric = true)
                GField(length, { length = it.filter(Char::isDigit) }, "طول الاسم (3 إلى 12)", numeric = true)
                GField(prefix, { prefix = it.trim() }, "بادئة الاسم (اختياري)")

                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(selected = digits, onClick = { digits = true }, label = { Text("أرقام فقط") })
                    FilterChip(selected = !digits, onClick = { digits = false }, label = { Text("حروف وأرقام") })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("كلمة المرور نفس الاسم", modifier = Modifier.weight(1f))
                    Switch(checked = same, onCheckedChange = { same = it })
                }

                Text("الباقة", style = MaterialTheme.typography.labelMedium)
                if (profiles.isEmpty()) {
                    GField(profile, { profile = it.trim() }, "اسم الباقة")
                } else {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        profiles.forEach { p ->
                            FilterChip(
                                selected = profile == p.name,
                                onClick = { profile = p.name },
                                label = { Num(p.name) }
                            )
                        }
                    }
                }

                GField(time, { time = it.trim() }, "المدة مثل 1h أو 1d (اختياري)")
                GField(data, { data = it.trim() }, "الحجم مثل 500M أو 1G (اختياري)")
                GField(comment, { comment = it }, "اسم الدفعة (يُحفظ في الملاحظة)", ltr = false)
                GField(title, { title = it }, "العنوان على البطاقة", ltr = false)
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = {
                    onGo(
                        GenSpec(
                            count = n ?: 0,
                            prefix = prefix,
                            length = len ?: 6,
                            digitsOnly = digits,
                            samePass = same,
                            profile = profile,
                            limitUptime = time,
                            limitBytes = data,
                            comment = comment.trim(),
                            title = title.ifBlank { defaultTitle }
                        )
                    )
                }
            ) { Text("توليد") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

// ---------- مكونات ----------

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
private fun HsRow(u: HsUser, checked: Boolean, onToggle: () -> Unit) {
    val variant = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall
    val outline = MaterialTheme.colorScheme.outline

    val (label, color) = when {
        u.disabled -> "معطّل" to NovaRed
        u.online -> "متصل" to NovaGreen
        u.expired -> "منتهي" to NovaAmber
        u.unused -> "غير مستخدم" to variant
        else -> "مستخدم" to variant
    }
    val timeTxt = when {
        u.unused -> if (u.limitMs > 0) u.limitUptime else ""
        u.limitMs > 0 -> "${u.uptime} / ${u.limitUptime}"
        else -> u.uptime
    }
    val dataTxt = when {
        u.unused -> if (u.limitBytes > 0) fmtBytes(u.limitBytes) else ""
        u.limitBytes > 0 -> "${fmtBytes(u.bytes)} / ${fmtBytes(u.limitBytes)}"
        else -> fmtBytes(u.bytes)
    }

    NCard(Modifier.clickable(onClick = onToggle)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(
                        when {
                            u.disabled -> NovaRed
                            u.online -> NovaGreen
                            u.expired -> NovaAmber
                            else -> outline
                        }
                    )
                    Spacer(Modifier.width(6.dp))
                    Num(u.name, weight = FontWeight.Bold)
                }
                Num(u.profile, style = small, color = variant)
                if (u.comment.isNotBlank()) {
                    Text(
                        u.comment,
                        style = small,
                        color = variant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(label, style = small, color = color)
                if (timeTxt.isNotBlank()) Num(timeTxt, style = small)
                if (dataTxt.isNotBlank()) Num(dataTxt, style = small)
            }
        }
    }
}

@Composable
private fun HsBulkBar(
    count: Int,
    busy: String?,
    onClear: () -> Unit,
    onPrint: () -> Unit,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onKick: () -> Unit,
    onDelete: () -> Unit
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
                if (count > 0) TextButton(onClick = onClear, enabled = idle) { Text("إلغاء التحديد") }
            }
            if (count > 0) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(onClick = onPrint, enabled = idle) { Text("طباعة") }
                    FilledTonalButton(onClick = onEnable, enabled = idle) { Text("تفعيل") }
                    FilledTonalButton(onClick = onDisable, enabled = idle) { Text("تعطيل") }
                    FilledTonalButton(onClick = onKick, enabled = idle) { Text("قطع الاتصال") }
                    FilledTonalButton(
                        onClick = onDelete,
                        enabled = idle,
                        colors = ButtonDefaults.filledTonalButtonColors(contentColor = NovaRed)
                    ) { Text("حذف") }
                }
            }
        }
    }
}
