package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.HomeBlock
import com.example.model.HomeLayout
import com.example.model.HomeLayouts
import com.example.model.normalizeHomeOrder
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

private val Context.homeLayoutStore by preferencesDataStore(
    name = "pocketdeck_home_layouts",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

internal class HomeLayoutRepository(context: Context) {
    private val ds = context.applicationContext.homeLayoutStore
    private val key = stringPreferencesKey("layouts_v1")
    val layouts = ds.data.map { read(it[key]) }.catch {
        if (it is IOException) emit(HomeLayouts()) else throw it
    }

    suspend fun save(id: String?, name: String, blocks: List<HomeBlock>) {
        val label = name.trim()
        require(label.length in 1..36 && label.none(Char::isISOControl)) { "Escribe un nombre de 1 a 36 caracteres." }
        ds.edit { prefs ->
            val current = read(prefs[key])
            require(current.saved.none { it.id != id && it.name.equals(label, ignoreCase = true) }) {
                "Ya existe un diseño con ese nombre."
            }
            val target = id ?: UUID.randomUUID().toString()
            require(id == null || current.saved.any { it.id == target }) { "Ese diseño ya no existe." }
            require(id != null || current.saved.size < 12) { "Puedes guardar hasta 12 diseños. Elimina uno para continuar." }
            val item = HomeLayout(target, label, normalizeHomeOrder(blocks.map(HomeBlock::name)))
            val items = if (id == null) current.saved + item else current.saved.map { if (it.id == target) item else it }
            prefs[key] = write(HomeLayouts(target, items))
        }
    }

    suspend fun activate(id: String?) {
        ds.edit { prefs ->
            val current = read(prefs[key])
            if (id != null && current.saved.none { it.id == id }) return@edit
            prefs[key] = write(current.copy(activeId = id))
        }
    }

    suspend fun remove(id: String) {
        ds.edit { prefs ->
            val current = read(prefs[key])
            prefs[key] = write(current.copy(activeId = current.activeId?.takeUnless { it == id },
                saved = current.saved.filterNot { it.id == id }))
        }
    }

    private fun read(raw: String?): HomeLayouts = runCatching {
        if (raw.isNullOrBlank() || raw.length > 20_000) return HomeLayouts()
        val json = JSONObject(raw)
        val array = json.optJSONArray("saved") ?: JSONArray()
        val items = (0 until minOf(12, array.length())).mapNotNull { index ->
            val record = array.optJSONObject(index) ?: return@mapNotNull null
            val id = record.optString("id").takeIf { it.length in 1..36 } ?: return@mapNotNull null
            val name = record.optString("name").trim().takeIf { it.length in 1..36 } ?: return@mapNotNull null
            val order = record.optJSONArray("blocks") ?: JSONArray()
            HomeLayout(id, name, normalizeHomeOrder((0 until minOf(50, order.length())).map(order::optString)))
        }.distinctBy(HomeLayout::id)
        HomeLayouts(json.optString("active").takeIf { v -> items.any { it.id == v } }, items)
    }.getOrDefault(HomeLayouts())

    private fun write(layouts: HomeLayouts): String = JSONObject().apply {
        put("active", layouts.activeId ?: "")
        put("saved", JSONArray().apply {
            layouts.saved.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("blocks", JSONArray(item.blocks.map(HomeBlock::name)))
                })
            }
        })
    }.toString()
}
