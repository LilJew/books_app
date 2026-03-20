package com.audiobooks.app.wanttoread

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

private const val PREFS_NAME = "want_to_read"
private const val KEY_LIST = "list"

object WantToReadRepository {

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    private fun requirePrefs(): SharedPreferences {
        return prefs ?: throw IllegalStateException("WantToReadRepository not initialized.")
    }

    fun getList(): List<WantToReadEntry> {
        val json = requirePrefs().getString(KEY_LIST, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                WantToReadEntry(
                    bookId = obj.getLong("id"),
                    title = obj.optString("title", ""),
                    coverUrl = obj.optString("coverUrl", null).takeIf { !it.isNullOrBlank() },
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(entry: WantToReadEntry) {
        val list = getList().filter { it.bookId != entry.bookId } + entry
        saveList(list)
    }

    fun remove(bookId: Long) {
        saveList(getList().filter { it.bookId != bookId })
    }

    fun contains(bookId: Long): Boolean = getList().any { it.bookId == bookId }

    private fun saveList(list: List<WantToReadEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.bookId)
                put("title", e.title)
                put("coverUrl", e.coverUrl ?: "")
            })
        }
        requirePrefs().edit().putString(KEY_LIST, arr.toString()).apply()
    }
}
