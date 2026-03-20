package com.audiobooks.app.library

import android.net.Uri

data class AudiobookTrack(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String?,
    val durationMs: Long,
)
