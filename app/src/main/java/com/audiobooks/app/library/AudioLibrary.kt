package com.audiobooks.app.library

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AudioLibrary {

    suspend fun loadTracks(context: Context): List<AudiobookTrack> = withContext(Dispatchers.IO) {
        val tracks = mutableListOf<AudiobookTrack>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
        )
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        context.contentResolver.query(
            collection,
            projection,
            null,
            null,
            sortOrder
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val name = cursor.getString(nameColumn) ?: "Без названия"
                val artist = cursor.getString(artistColumn)
                val duration = cursor.getLong(durationColumn).coerceAtLeast(0L)
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                val title = name.removeSuffix(".mp3").removeSuffix(".m4a").removeSuffix(".m4b")
                tracks.add(
                    AudiobookTrack(
                        id = id,
                        uri = uri,
                        title = title,
                        artist = artist?.takeIf { it.isNotBlank() },
                        durationMs = duration,
                    )
                )
            }
        }
        tracks
    }
}
