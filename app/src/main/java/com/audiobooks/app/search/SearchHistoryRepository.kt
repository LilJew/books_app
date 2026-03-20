package com.audiobooks.app.search

import android.content.Context
import org.json.JSONArray

object SearchHistoryRepository {
    private const val KEY_ON_DEVICE = "search_history_on_device"
    private const val KEY_CATALOG = "search_history_catalog"
    private const val MAX_ITEMS = 20

    fun getOnDeviceHistory(context: Context): List<String> =
        getHistory(context, KEY_ON_DEVICE)

    fun getCatalogHistory(context: Context): List<String> =
        getHistory(context, KEY_CATALOG)

    fun addOnDeviceQuery(context: Context, query: String) {
        addQuery(context, KEY_ON_DEVICE, query)
    }

    fun addCatalogQuery(context: Context, query: String) {
        addQuery(context, KEY_CATALOG, query)
    }

    private fun getHistory(context: Context, key: String): List<String> {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString(key, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> arr.optString(i, "") }
                .map { it.trim() }
                .filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun addQuery(context: Context, key: String, query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val current = getHistory(context, key)

        // Remove duplicates ignoring case, then put to the top.
        val next = ArrayList<String>(MAX_ITEMS)
        val lower = q.lowercase()
        for (item in current) {
            if (item.lowercase() != lower && next.size < MAX_ITEMS) {
                next.add(item)
            }
        }
        next.add(0, q)
        if (next.size > MAX_ITEMS) next.subList(MAX_ITEMS, next.size).clear()

        val arr = JSONArray()
        next.forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
    }
}

