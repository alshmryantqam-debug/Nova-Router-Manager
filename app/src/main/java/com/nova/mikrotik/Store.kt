package com.nova.mikrotik

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Sale(
    val time: Long,
    val routerId: Long,
    val profile: String,
    val user: String,
    val price: Double
)

class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("nova", Context.MODE_PRIVATE)

    // ---------- الراوترات ----------
    fun routers(): List<RouterCfg> {
        val a = JSONArray(sp.getString("routers", "[]"))
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            RouterCfg(
                o.getLong("id"), o.getString("name"), o.getString("url"),
                o.getString("user"), o.optString("pass")
            )
        }
    }

    private fun saveRouters(list: List<RouterCfg>) {
        val a = JSONArray()
        list.forEach {
            a.put(
                JSONObject()
                    .put("id", it.id).put("name", it.name).put("url", it.url)
                    .put("user", it.user).put("pass", it.pass)
            )
        }
        sp.edit().putString("routers", a.toString()).apply()
    }

    fun upsertRouter(c: RouterCfg) {
        val l = routers().toMutableList()
        val i = l.indexOfFirst { it.id == c.id }
        if (i >= 0) l[i] = c else l.add(c)
        saveRouters(l)
    }

    fun deleteRouter(id: Long) {
        saveRouters(routers().filter { it.id != id })
        if (activeId == id) activeId = -1
    }

    var activeId: Long
        get() = sp.getLong("active", -1)
        set(v) { sp.edit().putLong("active", v).apply() }

    // ---------- المبيعات ----------
    fun sales(): List<Sale> {
        val a = JSONArray(sp.getString("sales", "[]"))
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Sale(
                o.getLong("t"), o.getLong("r"), o.getString("p"),
                o.getString("u"), o.getDouble("c")
            )
        }
    }

    fun addSales(items: List<Sale>) {
        val a = JSONArray(sp.getString("sales", "[]"))
        items.forEach {
            a.put(
                JSONObject()
                    .put("t", it.time).put("r", it.routerId).put("p", it.profile)
                    .put("u", it.user).put("c", it.price)
            )
        }
        sp.edit().putString("sales", a.toString()).apply()
    }

    fun clearSales() {
        sp.edit().remove("sales").apply()
    }

    // ---------- أسعار الباقات (اسم الباقة ← السعر) ----------
    fun prices(): Map<String, Double> {
        val o = JSONObject(sp.getString("prices", "{}"))
        return o.keys().asSequence().associateWith { o.getDouble(it) }
    }

    fun setPrice(profile: String, price: Double) {
        val o = JSONObject(sp.getString("prices", "{}"))
        o.put(profile, price)
        sp.edit().putString("prices", o.toString()).apply()
    }
}
