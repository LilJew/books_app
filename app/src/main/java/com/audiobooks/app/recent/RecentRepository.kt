package com.audiobooks.app.recent

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

private const val PREFS_NAME = "recent_played"
private const val KEY_LIST = "list"
private const val MAX_RECENT = 20

object RecentRepository {

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    private fun requirePrefs(): SharedPreferences {
        return prefs ?: throw IllegalStateException("RecentRepository not initialized. Call init() in Application.")
    }

    fun addRecent(entry: RecentEntry) {
        val p = requirePrefs()
        val list = loadList(p).toMutableList()
        list.removeAll { it.type == entry.type && it.id == entry.id }
        list.add(0, entry)
        val trimmed = list.take(MAX_RECENT)
        saveList(p, trimmed)
    }

    fun getRecent(): List<RecentEntry> {
        return loadList(requirePrefs())
    }

    fun clearRecent() {
        saveList(requirePrefs(), emptyList())
    }

    fun removeRecent(entry: RecentEntry) {
        val p = requirePrefs()
        val list = loadList(p).filterNot { it.type == entry.type && it.id == entry.id }
        saveList(p, list)
    }

    private fun loadList(p: SharedPreferences): List<RecentEntry> {
        val json = p.getString(KEY_LIST, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                RecentEntry(
                    type = RecentEntry.Type.valueOf(obj.optString("t", "LIBRARY")),
                    id = obj.optLong("id", 0L),
                    title = obj.optString("title", ""),
                    subtitle = if (obj.isNull("subtitle")) null else obj.getString("subtitle"),
                    coverUrl = if (obj.isNull("cover")) null else obj.getString("cover"),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveList(p: SharedPreferences, list: List<RecentEntry>) {
        val arr = JSONArray()
        for (e in list) {
            val obj = JSONObject().apply {
                put("t", e.type.name)
                put("id", e.id)
                put("title", e.title)
                put("subtitle", e.subtitle ?: JSONObject.NULL)
                put("cover", e.coverUrl ?: JSONObject.NULL)
            }
            arr.put(obj)
        }
        p.edit().putString(KEY_LIST, arr.toString()).apply()
    }
}
