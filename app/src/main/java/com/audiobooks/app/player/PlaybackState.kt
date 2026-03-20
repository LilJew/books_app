package com.audiobooks.app.player

import com.audiobooks.app.library.AudiobookTrack

data class PlaybackState(
    val currentTrack: AudiobookTrack? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val errorMessage: String? = null,
    val playlistTracks: List<AudiobookTrack>? = null,
    val playlistIndex: Int = 0,
    /** null = выкл, 0 = до конца главы, >0 = минуты */
    val sleepTimerMinutes: Int? = null,
)
