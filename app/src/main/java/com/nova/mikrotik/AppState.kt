package com.nova.mikrotik

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel

class AppState(app: Application) : AndroidViewModel(app) {
    val store = Store(app)

    var routers by mutableStateOf(store.routers())
        private set
    private var activeId by mutableStateOf(store.activeId)

    val active: RouterCfg?
        get() = routers.firstOrNull { it.id == activeId } ?: routers.firstOrNull()

    private val apis = HashMap<RouterCfg, RouterApi>()
    val api: RouterApi?
        get() = active?.let { c -> apis.getOrPut(c) { RouterApi(c) } }

    private val dashes = HashMap<Long, DashState>()
    fun dash(id: Long): DashState = dashes.getOrPut(id) { DashState() }

    /** طلب انتقال إلى تبويب (من بطاقات الرئيسية). يستهلكه NovaApp. */
    var goTo by mutableStateOf<Int?>(null)

    var editorOpen by mutableStateOf(false)
        private set
    var editing by mutableStateOf<RouterCfg?>(null)
        private set

    fun select(id: Long) {
        store.activeId = id
        activeId = id
    }

    fun saveRouter(c: RouterCfg) {
        store.upsertRouter(c)
        routers = store.routers()
        dashes.remove(c.id)
        select(c.id)
    }

    fun deleteRouter(id: Long) {
        val wasActive = active?.id == id
        store.deleteRouter(id)
        routers = store.routers()
        dashes.remove(id)
        if (wasActive) select(routers.firstOrNull()?.id ?: -1L)
    }

    fun openEditor(c: RouterCfg?) {
        editing = c
        editorOpen = true
    }

    fun closeEditor() {
        editorOpen = false
        editing = null
    }
}
