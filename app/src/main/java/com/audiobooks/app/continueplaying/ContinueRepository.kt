package com.audiobooks.app.continueplaying

import android.content.Context
import android.content.SharedPreferences

private const val PREFS_NAME = "continue_playing"
private const val KEY_TRACK_ID = "trackId"
private const val KEY_TITLE = "title"
private const val KEY_SUBTITLE = "subtitle"
private const val KEY_TYPE = "type"
private const val KEY_CATALOG_BOOK_ID = "catalogBookId"

private const val PROGRESS_PREFS = "playback_progress"
private const val POS_PREFIX = "pos_"

object ContinueRepository {

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    private fun requirePrefs(): SharedPreferences {
        return prefs ?: throw IllegalStateException("ContinueRepository not initialized. Call init() in Application.")
    }

    fun setLastPlayed(entry: ContinueEntry) {
        requirePrefs().edit()
            .putLong(KEY_TRACK_ID, entry.trackId)
            .putString(KEY_TITLE, entry.title)
            .putString(KEY_SUBTITLE, entry.subtitle)
            .putString(KEY_TYPE, entry.type.name)
            .putLong(KEY_CATALOG_BOOK_ID, entry.catalogBookId ?: -1L)
            .apply()
    }

    fun getLastPlayed(): ContinueEntry? {
        val p = requirePrefs()
        val trackId = p.getLong(KEY_TRACK_ID, Long.MIN_VALUE)
        if (trackId == Long.MIN_VALUE) return null
        val title = p.getString(KEY_TITLE, null) ?: return null
        return ContinueEntry(
            trackId = trackId,
            title = title,
            subtitle = p.getString(KEY_SUBTITLE, null).takeIf { !it.isNullOrEmpty() },
            type = ContinueEntry.Type.valueOf(p.getString(KEY_TYPE, ContinueEntry.Type.LIBRARY.name) ?: ContinueEntry.Type.LIBRARY.name),
            catalogBookId = p.getLong(KEY_CATALOG_BOOK_ID, -1L).takeIf { it >= 0 },
        )
    }

    /** Позиция в мс для последнего трека (из playback_progress). */
    fun getSavedPosition(context: Context): Long {
        val entry = getLastPlayed() ?: return 0L
        val progressPrefs = context.applicationContext.getSharedPreferences(PROGRESS_PREFS, Context.MODE_PRIVATE)
        return progressPrefs.getLong("$POS_PREFIX${entry.trackId}", 0L)
    }

    /** Есть ли что продолжать: есть запись и сохранённая позиция > 10 сек. */
    fun getContinueEntryWithPosition(context: Context): Pair<ContinueEntry, Long>? {
        val entry = getLastPlayed() ?: return null
        val positionMs = getSavedPosition(context)
        if (positionMs < 10_000L) return null
        return entry to positionMs
    }

    /** «Продолжить с X» для конкретной книги каталога: только если последнее воспроизведение — эта книга и позиция > 10 сек. */
    fun getContinueForBook(context: Context, catalogBookId: Long): Pair<ContinueEntry, Long>? {
        val pair = getContinueEntryWithPosition(context) ?: return null
        if (pair.first.type != ContinueEntry.Type.CATALOG || pair.first.catalogBookId != catalogBookId) return null
        return pair
    }
}
