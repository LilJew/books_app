package com.audiobooks.app.history

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject

private const val PREFS_NAME = "listening_history"
private const val KEY_DAYS = "days"
private const val MAX_DAYS = 90
private const val KEY_GOAL_MINUTES = "goal_minutes"
private const val DEFAULT_GOAL_MINUTES = 30

data class ListeningDayStat(
    val date: LocalDate,
    val millis: Long,
)

object ListeningHistoryRepository {

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    private fun requirePrefs(): SharedPreferences {
        return prefs ?: throw IllegalStateException("ListeningHistoryRepository not initialized. Call init() in Application.")
    }

    fun addListening(context: Context, durationMs: Long, nowMs: Long = System.currentTimeMillis()) {
        if (durationMs <= 0L) return
        init(context)
        val p = requirePrefs()
        val zone = ZoneId.systemDefault()
        val date = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
        val epochDay = date.toEpochDay()

        val existing = loadDays(p).toMutableList()
        val existingIndex = existing.indexOfFirst { it.first == epochDay }
        if (existingIndex >= 0) {
            val (d, ms) = existing[existingIndex]
            existing[existingIndex] = d to (ms + durationMs)
        } else {
            existing.add(epochDay to durationMs)
        }

        val trimmed = existing
            .sortedByDescending { it.first }
            .take(MAX_DAYS)

        saveDays(p, trimmed)
    }

    /** Последние [count] дней, включая сегодня, по убыванию даты. */
    fun getLastDays(context: Context, count: Int): List<ListeningDayStat> {
        init(context)
        val p = requirePrefs()
        return loadDays(p)
            .sortedByDescending { it.first }
            .take(count)
            .map { (epochDay, ms) ->
                ListeningDayStat(
                    date = LocalDate.ofEpochDay(epochDay),
                    millis = ms,
                )
            }
    }

    fun getGoalMinutes(context: Context): Int {
        init(context)
        return requirePrefs().getInt(KEY_GOAL_MINUTES, DEFAULT_GOAL_MINUTES)
    }

    fun setGoalMinutes(context: Context, minutes: Int) {
        if (minutes <= 0) return
        init(context)
        requirePrefs().edit().putInt(KEY_GOAL_MINUTES, minutes).apply()
    }

    /** Полностью очищает накопленное прослушивание по дням (цель остаётся). */
    fun clearHistory(context: Context) {
        init(context)
        requirePrefs().edit().remove(KEY_DAYS).apply()
    }

    private fun loadDays(p: SharedPreferences): List<Pair<Long, Long>> {
        val json = p.getString(KEY_DAYS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                obj.optLong("d") to obj.optLong("ms")
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveDays(p: SharedPreferences, days: List<Pair<Long, Long>>) {
        val arr = JSONArray()
        for ((d, ms) in days) {
            val obj = JSONObject().apply {
                put("d", d)
                put("ms", ms)
            }
            arr.put(obj)
        }
        p.edit().putString(KEY_DAYS, arr.toString()).apply()
    }
}

