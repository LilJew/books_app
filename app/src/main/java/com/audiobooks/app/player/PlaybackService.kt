package com.audiobooks.app.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.audiobooks.app.MainActivity
import com.audiobooks.app.history.ListeningHistoryRepository
import com.audiobooks.app.library.AudiobookTrack
import java.util.Timer
import java.util.TimerTask

class PlaybackService : android.app.Service() {

    private val binder = LocalBinder()
    private var mediaPlayer: MediaPlayer? = null
    private var currentTrack: AudiobookTrack? = null
    private var progressTimer: Timer? = null
    private var playlist: List<AudiobookTrack>? = null
    private var playlistIndex: Int = 0
    private var isLoadingTrack: Boolean = false
    @Volatile
    private var currentLoadId: Int = 0
    private val mainHandler = Handler(Looper.getMainLooper())
    private var sleepTimerMinutes: Int? = null
    private var stopAtEndOfChapter: Boolean = false
    private var sleepTimerEndAtRealtimeMs: Long? = null
    private var fadeOutRunnable: Runnable? = null
    private var pendingPlayIndex: Int? = null
    private var lastPlayIndexRequestAtMs: Long = 0L
    private val playIndexDebounceRunnable = Runnable {
        val index = pendingPlayIndex ?: return@Runnable
        pendingPlayIndex = null
        try {
            val list = playlist ?: return@Runnable
            if (index !in list.indices) return@Runnable
            playlistIndex = index
            loadTrackInternal(list[index], seekSavedPosition = false)
        } catch (e: Exception) {
            isLoadingTrack = false
            _playbackState.postValue(withPlaylist(
                PlaybackState(currentTrack = currentTrack, errorMessage = "Ошибка переключения: ${e.message}")
            ))
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
    private val sleepTimerRunnable = Runnable {
        sleepTimerEndAtRealtimeMs = null
        val fadeMs = 15_000L
        startFadeOutAndStop(fadeMs)
    }

    // For listening history (per app session).
    private var sessionStartedAtRealtimeMs: Long = 0L
    private var sessionAccumulatedMs: Long = 0L

    private val _playbackState = MutableLiveData(PlaybackState())
    val playbackState: LiveData<PlaybackState> = _playbackState

    private val progressPrefs by lazy {
        getSharedPreferences("playback_progress", MODE_PRIVATE)
    }

    inner class LocalBinder : Binder() {
        fun getService(): PlaybackService = this@PlaybackService
    }

    private fun withPlaylist(state: PlaybackState): PlaybackState {
        val list = playlist
        val safeIndex = if (list != null) playlistIndex.coerceIn(0, list.size - 1) else 0
        return state.copy(playlistTracks = list, playlistIndex = safeIndex, sleepTimerMinutes = sleepTimerMinutes)
    }

    private fun cancelSleepTimer() {
        mainHandler.removeCallbacks(sleepTimerRunnable)
        fadeOutRunnable?.let { mainHandler.removeCallbacks(it) }
        fadeOutRunnable = null
        sleepTimerMinutes = null
        sleepTimerEndAtRealtimeMs = null
        stopAtEndOfChapter = false
    }

    fun setSleepTimer(minutes: Int?) {
        mainHandler.removeCallbacks(sleepTimerRunnable)
        fadeOutRunnable?.let { mainHandler.removeCallbacks(it) }
        fadeOutRunnable = null
        sleepTimerMinutes = minutes
        stopAtEndOfChapter = (minutes != null && minutes == 0)
        if (minutes != null && minutes > 0) {
            val delayMs = minutes * 60L * 1000L
            sleepTimerEndAtRealtimeMs = android.os.SystemClock.elapsedRealtime() + delayMs
            mainHandler.postDelayed(sleepTimerRunnable, delayMs)
        } else {
            sleepTimerEndAtRealtimeMs = null
        }
        _playbackState.postValue(withPlaylist((_playbackState.value ?: PlaybackState()).copy(sleepTimerMinutes = minutes)))
    }

    fun extendSleepTimer(extraMinutes: Int = 15) {
        val endAt = sleepTimerEndAtRealtimeMs ?: return
        if (sleepTimerMinutes == null || sleepTimerMinutes == 0) return
        val now = android.os.SystemClock.elapsedRealtime()
        val remaining = (endAt - now).coerceAtLeast(0L)
        val newDelay = remaining + extraMinutes * 60L * 1000L
        sleepTimerEndAtRealtimeMs = now + newDelay
        mainHandler.removeCallbacks(sleepTimerRunnable)
        mainHandler.postDelayed(sleepTimerRunnable, newDelay)
        sleepTimerMinutes = (sleepTimerMinutes ?: 0) + extraMinutes
        _playbackState.postValue(withPlaylist((_playbackState.value ?: PlaybackState()).copy(sleepTimerMinutes = sleepTimerMinutes)))
    }

    private fun startFadeOutAndStop(fadeMs: Long) {
        val mp = mediaPlayer
        if (mp == null) {
            cancelSleepTimer()
            stopPlayback()
            return
        }

        // Clear timer state immediately so UI updates and we don't double-trigger.
        sleepTimerMinutes = null
        stopAtEndOfChapter = false
        _playbackState.postValue(withPlaylist((_playbackState.value ?: PlaybackState()).copy(sleepTimerMinutes = null)))

        fadeOutRunnable?.let { mainHandler.removeCallbacks(it) }

        val startAt = android.os.SystemClock.elapsedRealtime()
        val from = 1f
        val steps = 20
        val stepMs = (fadeMs / steps).coerceAtLeast(50L)

        val r = object : Runnable {
            override fun run() {
                val player = mediaPlayer
                if (player == null) return
                val t = ((android.os.SystemClock.elapsedRealtime() - startAt).toFloat() / fadeMs.toFloat())
                    .coerceIn(0f, 1f)
                val v = (from * (1f - t)).coerceIn(0f, 1f)
                try {
                    player.setVolume(v, v)
                } catch (_: Exception) {
                    // ignore
                }
                if (t >= 1f) {
                    fadeOutRunnable = null
                    // Ensure volume doesn't stay at 0 for the next session.
                    try { player.setVolume(1f, 1f) } catch (_: Exception) { }
                    stopPlayback()
                } else {
                    mainHandler.postDelayed(this, stepMs)
                }
            }
        }
        fadeOutRunnable = r
        mainHandler.post(r)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> {
                val playlistUris = intent.getStringArrayListExtra(EXTRA_PLAYLIST_URIS)
                if (playlistUris != null && playlistUris.isNotEmpty()) {
                    val titles = intent.getStringArrayListExtra(EXTRA_PLAYLIST_TITLES)
                        ?: List(playlistUris.size) { "" }
                    val ids = intent.getLongArrayExtra(EXTRA_PLAYLIST_IDS)
                        ?: LongArray(playlistUris.size) { -it.toLong() }
                    val durations = intent.getLongArrayExtra(EXTRA_PLAYLIST_DURATIONS)
                        ?: LongArray(playlistUris.size) { 0L }
                    val index = intent.getIntExtra(EXTRA_PLAYLIST_INDEX, 0)
                        .coerceIn(0, playlistUris.size - 1)
                    val list = List(playlistUris.size) { i ->
                        AudiobookTrack(
                            id = ids.getOrElse(i) { -i.toLong() },
                            uri = android.net.Uri.parse(playlistUris[i]),
                            title = titles.getOrElse(i) { "" },
                            artist = null,
                            durationMs = durations.getOrElse(i) { 0L },
                        )
                    }
                    loadAndPlayWithPlaylist(list, index)
                } else {
                    val id = intent.getLongExtra(EXTRA_TRACK_ID, Long.MIN_VALUE)
                    val uri = intent.getStringExtra(EXTRA_TRACK_URI)?.let { android.net.Uri.parse(it) }
                    val title = intent.getStringExtra(EXTRA_TRACK_TITLE) ?: ""
                    val durationMs = intent.getLongExtra(EXTRA_TRACK_DURATION, 0L)
                    if (uri != null && id != Long.MIN_VALUE) {
                        loadAndPlay(
                            AudiobookTrack(
                                id = id,
                                uri = uri,
                                title = title,
                                artist = null,
                                durationMs = durationMs,
                            )
                        )
                    }
                }
            }
            ACTION_PLAY_PAUSE -> togglePlayPause()
            ACTION_STOP -> stopPlayback()
            ACTION_SEEK -> intent.getLongExtra(EXTRA_POSITION_MS, 0L).let { seekTo(it) }
            ACTION_SPEED -> intent.getFloatExtra(EXTRA_SPEED, 1f).let { setSpeed(it) }
            ACTION_PREV -> seekRelative(-15_000)
            ACTION_NEXT -> seekRelative(15_000)
            ACTION_REWIND_10 -> seekRelative(-10_000)
            ACTION_FORWARD_10 -> seekRelative(10_000)
            ACTION_NEXT_CHAPTER -> {
                val list = playlist ?: return START_STICKY
                val nextIndex = playlistIndex + 1
                if (nextIndex in list.indices) playPlaylistAt(nextIndex)
            }
            ACTION_PLAY_INDEX -> intent.getIntExtra(EXTRA_PLAYLIST_INDEX, 0).let { playPlaylistAt(it) }
        }
        return START_STICKY
    }

    fun loadAndPlay(track: AudiobookTrack) {
        playlist = null
        isLoadingTrack = false
        loadTrackInternal(track, seekSavedPosition = true)
    }

    private fun loadAndPlayWithPlaylist(list: List<AudiobookTrack>, index: Int) {
        saveProgress()
        stopProgressUpdates()
        mediaPlayer?.release()
        mediaPlayer = null
        currentTrack = null
        isLoadingTrack = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        playlist = list
        playlistIndex = index.coerceIn(0, list.size - 1)
        loadTrackInternal(list[playlistIndex], seekSavedPosition = true)
    }

    private fun tryPlayNextInPlaylist() {
        try {
            if (isLoadingTrack) return
            val list = playlist ?: return
            val nextIndex = playlistIndex + 1
            if (nextIndex !in list.indices) {
                playlist = null
                currentTrack?.let { saveProgress(it.id, 0L) }
                stopForeground(STOP_FOREGROUND_REMOVE)
                _playbackState.postValue(withPlaylist(
                    PlaybackState(currentTrack = currentTrack, durationMs = _playbackState.value?.durationMs ?: 0L)
                ))
                return
            }
            playlistIndex = nextIndex
            loadTrackInternal(list[nextIndex], seekSavedPosition = false)
        } catch (e: Exception) {
            isLoadingTrack = false
            _playbackState.postValue(withPlaylist(
                PlaybackState(currentTrack = currentTrack, errorMessage = "Ошибка: ${e.message}")
            ))
        }
    }

    fun playPlaylistAt(index: Int) {
        val now = SystemClock.elapsedRealtime()
        lastPlayIndexRequestAtMs = now
        pendingPlayIndex = index
        // Coalesce rapid taps: only last requested chapter within window is executed.
        mainHandler.removeCallbacks(playIndexDebounceRunnable)
        mainHandler.postDelayed(playIndexDebounceRunnable, 180)
    }

    private fun loadTrackInternal(track: AudiobookTrack, seekSavedPosition: Boolean) {
        val loadId = ++currentLoadId
        isLoadingTrack = true
        saveProgress()
        // Prevent stale position updates during rapid track switching.
        stopProgressUpdates()
        currentTrack = track
        // Offline-only playback: block streaming URIs.
        val offlineOnly = getSharedPreferences("app_prefs", MODE_PRIVATE).getBoolean("offline_only_playback", false)
        val scheme = track.uri.scheme?.lowercase()
        if (offlineOnly && (scheme == "http" || scheme == "https")) {
            isLoadingTrack = false
            _playbackState.postValue(withPlaylist(PlaybackState(
                currentTrack = track,
                isPlaying = false,
                errorMessage = "Офлайн‑режим: глава не скачана",
            )))
            return
        }
        mediaPlayer?.release()
        mediaPlayer = null
        _playbackState.postValue(withPlaylist(PlaybackState(currentTrack = track, durationMs = track.durationMs, errorMessage = null)))
        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(applicationContext, track.uri)
                setOnErrorListener { _, what, extra ->
                    if (loadId != currentLoadId) return@setOnErrorListener true
                    isLoadingTrack = false
                    stopProgressUpdates()
                    mediaPlayer?.release()
                    mediaPlayer = null
                    val isHttpStream = track.uri.scheme?.lowercase() in listOf("http", "https")
                    val networkAvailable = isNetworkAvailable()
                    val isNetworkError = isNetworkRelatedError(what, extra) || (isHttpStream && !networkAvailable)
                    val msg = if (isNetworkError) {
                        "Нет сети или сервер недоступен"
                    } else {
                        when (what) {
                            MediaPlayer.MEDIA_ERROR_UNKNOWN -> "Ошибка воспроизведения"
                            MediaPlayer.MEDIA_ERROR_SERVER_DIED -> "Сервер недоступен"
                            else -> "Не удалось воспроизвести (код $what)"
                        }
                    }
                    if (isNetworkError) {
                        _playbackState.postValue(withPlaylist(PlaybackState(currentTrack = track, isPlaying = false, errorMessage = msg)))
                    } else {
                        _playbackState.postValue(withPlaylist(PlaybackState(currentTrack = null, errorMessage = msg)))
                        // Guard against a delayed "next" after user switched tracks.
                        mainHandler.post { if (loadId == currentLoadId) tryPlayNextInPlaylist() }
                    }
                    true
                }
                setOnPreparedListener {
                    if (loadId != currentLoadId) return@setOnPreparedListener
                    isLoadingTrack = false
                    val savedPosition = if (seekSavedPosition) {
                        val pos = progressPrefs.getLong("pos_${track.id}", 0L)
                        if (track.durationMs > 0) pos.coerceIn(0L, track.durationMs) else pos
                    } else 0L
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        setPlaybackParams(playbackParams.setSpeed(_playbackState.value?.playbackSpeed ?: 1f))
                    }
                    if (savedPosition > 0L) {
                        try {
                            seekTo(savedPosition)
                        } catch (_: Exception) { }
                    }
                    start()
                    if (savedPosition > 0L) {
                        val pos = savedPosition
                        mainHandler.postDelayed({
                            if (loadId == currentLoadId && mediaPlayer != null) {
                                try {
                                    seekTo(pos)
                                } catch (_: Exception) { }
                            }
                        }, 300)
                    }
                    startForeground(NOTIFICATION_ID, createNotification())
                    startProgressUpdates()
                    _playbackState.postValue(withPlaylist(PlaybackState(
                        currentTrack = track,
                        isPlaying = true,
                        positionMs = savedPosition,
                        durationMs = track.durationMs,
                        playbackSpeed = _playbackState.value?.playbackSpeed ?: 1f,
                        errorMessage = null,
                    )))
                }
                setOnCompletionListener {
                    if (loadId != currentLoadId) return@setOnCompletionListener
                    saveProgress(track.id, 0L)
                    if (stopAtEndOfChapter) {
                        cancelSleepTimer()
                        _playbackState.postValue(withPlaylist((_playbackState.value ?: PlaybackState()).copy(sleepTimerMinutes = null)))
                        stopPlayback()
                    } else {
                        val autoAdvance = getSharedPreferences("app_prefs", MODE_PRIVATE)
                            .getBoolean("auto_advance_chapters", true)

                        if (autoAdvance) {
                            // Guard against a delayed "next" after user switched tracks.
                            mainHandler.post { if (loadId == currentLoadId) tryPlayNextInPlaylist() }
                        } else {
                            // End chapter playback, but don't auto-switch to the next track.
                            mainHandler.post {
                                if (loadId != currentLoadId) return@post
                                stopProgressUpdates()
                                _playbackState.postValue(
                                    withPlaylist(
                                        (_playbackState.value ?: PlaybackState()).copy(
                                            isPlaying = false,
                                            positionMs = 0L,
                                            durationMs = _playbackState.value?.durationMs ?: track.durationMs,
                                            errorMessage = null,
                                            sleepTimerMinutes = null,
                                        )
                                    )
                                )
                            }
                        }
                    }
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            if (loadId == currentLoadId) {
                isLoadingTrack = false
                val isNetworkError = isNetworkRelatedException(e)
                val msg = if (isNetworkError) "Нет сети или сервер недоступен" else "Ошибка: ${e.message ?: "не удалось загрузить"}"
                if (isNetworkError) {
                    _playbackState.postValue(withPlaylist(PlaybackState(currentTrack = track, isPlaying = false, errorMessage = msg)))
                } else {
                    _playbackState.postValue(withPlaylist(PlaybackState(currentTrack = null, errorMessage = msg)))
                    // Guard against a delayed "next" after user switched tracks.
                    mainHandler.post { if (loadId == currentLoadId) tryPlayNextInPlaylist() }
                }
            }
        }
    }

    private fun isNetworkRelatedError(what: Int, extra: Int): Boolean {
        if (what == MediaPlayer.MEDIA_ERROR_SERVER_DIED) return true
        if (what == -1004) return true // MEDIA_ERROR_IO
        if (extra == -1004) return true
        return false
    }

    private fun isNetworkRelatedException(e: Exception): Boolean {
        if (e is java.io.IOException) return true
        val msg = (e.message ?: "").lowercase()
        return listOf("unable to connect", "connection", "econnrefused", "unknown host", "network", "timeout", "failed to connect", "нет сети").any { msg.contains(it) }
    }

    /** Повторная попытка загрузки текущего трека после сетевой ошибки. */
    fun retry() {
        val track = currentTrack ?: return
        if (_playbackState.value?.errorMessage == null) return
        _playbackState.postValue(withPlaylist((_playbackState.value ?: PlaybackState()).copy(errorMessage = null)))
        loadTrackInternal(track, seekSavedPosition = true)
    }

    fun togglePlayPause() {
        val player = mediaPlayer ?: return
        if (player.isPlaying) {
            player.pause()
            // Finish current listening segment.
            if (sessionStartedAtRealtimeMs != 0L) {
                val now = SystemClock.elapsedRealtime()
                val delta = now - sessionStartedAtRealtimeMs
                if (delta > 0) {
                    sessionAccumulatedMs += delta
                    ListeningHistoryRepository.addListening(this, delta)
                }
                sessionStartedAtRealtimeMs = 0L
            }
            saveProgress()
            stopProgressUpdates()
            stopForeground(STOP_FOREGROUND_DETACH)
        } else {
            player.start()
            startForeground(NOTIFICATION_ID, createNotification())
            startProgressUpdates()
            if (sessionStartedAtRealtimeMs == 0L) {
                sessionStartedAtRealtimeMs = SystemClock.elapsedRealtime()
            }
        }
        _playbackState.postValue(withPlaylist(
            (_playbackState.value ?: PlaybackState()).copy(isPlaying = player.isPlaying)
        ))
    }

    fun seekTo(positionMs: Long) {
        val duration = _playbackState.value?.durationMs ?: 0L
        val maxPos = if (duration > 0) duration else (mediaPlayer?.duration?.toLong()?.let { if (it > 0) it else 0L } ?: 0L)
        val target = if (maxPos > 0) positionMs.coerceIn(0L, maxPos) else positionMs.coerceAtLeast(0L)
        mediaPlayer?.seekTo(target.toInt())
        _playbackState.postValue(withPlaylist(
            (_playbackState.value ?: PlaybackState()).copy(positionMs = target)
        ))
    }

    fun seekRelative(deltaMs: Long) {
        val state = _playbackState.value ?: return
        // Don't clamp with state.durationMs here: for streams durationMs can be 0 until prepared.
        // seekTo() already has a fallback to MediaPlayer.duration when needed.
        val target = state.positionMs + deltaMs
        seekTo(target)
    }

    fun setSpeed(speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            mediaPlayer?.let { mp ->
                mp.setPlaybackParams(mp.playbackParams.setSpeed(speed))
            }
        }
        _playbackState.postValue(withPlaylist(
            (_playbackState.value ?: PlaybackState()).copy(playbackSpeed = speed)
        ))
    }

    private fun stopPlayback() {
        cancelSleepTimer()
        saveProgress()
        stopProgressUpdates()
        // Finish listening session on full stop.
        if (sessionStartedAtRealtimeMs != 0L) {
            val now = SystemClock.elapsedRealtime()
            val delta = now - sessionStartedAtRealtimeMs
            if (delta > 0) {
                sessionAccumulatedMs += delta
                ListeningHistoryRepository.addListening(this, delta)
            }
            sessionStartedAtRealtimeMs = 0L
        }
        mediaPlayer?.release()
        mediaPlayer = null
        currentTrack = null
        playlist = null
        isLoadingTrack = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        _playbackState.postValue(PlaybackState())
    }

    private fun saveProgress() {
        currentTrack?.let { track ->
            saveProgress(track.id, _playbackState.value?.positionMs ?: 0L)
        }
    }

    private fun saveProgress(trackId: Long, positionMs: Long) {
        progressPrefs.edit().putLong("pos_$trackId", positionMs).apply()
    }

    private fun startProgressUpdates() {
        progressTimer?.cancel()
        progressTimer = Timer().apply {
            schedule(object : TimerTask() {
                override fun run() {
                    val player = mediaPlayer ?: return
                    try {
                        val pos = player.currentPosition.toLong()
                        val dur = player.duration.toLong()
                        if (dur < 0) return
                        _playbackState.postValue(withPlaylist(
                            (_playbackState.value ?: PlaybackState()).copy(
                                positionMs = pos,
                                durationMs = dur,
                                isPlaying = player.isPlaying,
                            )
                        ))
                    } catch (_: Exception) {
                        stopProgressUpdates()
                    }
                }
            }, 0, 500)
        }
    }

    private fun stopProgressUpdates() {
        progressTimer?.cancel()
        progressTimer = null
    }

    private fun createNotification(): Notification {
        createChannel()
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingOpen = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val state = _playbackState.value ?: PlaybackState()

        val pendingToggle = PendingIntent.getService(
            this,
            1,
            Intent(this, PlaybackService::class.java).setAction(ACTION_PLAY_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pendingRewind10 = PendingIntent.getService(
            this,
            2,
            Intent(this, PlaybackService::class.java).setAction(ACTION_REWIND_10),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pendingForward10 = PendingIntent.getService(
            this,
            3,
            Intent(this, PlaybackService::class.java).setAction(ACTION_FORWARD_10),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val tracks = state.playlistTracks
        val hasNextChapter = tracks != null && tracks.isNotEmpty() &&
            state.playlistIndex in 0 until (tracks.size - 1)
        val pendingNextChapter = PendingIntent.getService(
            this,
            4,
            Intent(this, PlaybackService::class.java).setAction(ACTION_NEXT_CHAPTER),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val pauseOrPlayLabel = if (state.isPlaying) "Пауза" else "Воспроизвести"
        val pauseOrPlayIcon =
            if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(state.currentTrack?.title ?: "Аудиокниги")
            .setContentText(if (state.isPlaying) "Воспроизведение" else "Пауза")
            .setSmallIcon(pauseOrPlayIcon)
            .setContentIntent(pendingOpen)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(pauseOrPlayIcon, pauseOrPlayLabel, pendingToggle)
            .addAction(android.R.drawable.ic_media_rew, "-10 сек", pendingRewind10)
            .addAction(android.R.drawable.ic_media_ff, "+10 сек", pendingForward10)
            .apply {
                if (hasNextChapter) addAction(android.R.drawable.ic_media_next, "Следующая глава", pendingNextChapter)
            }
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Воспроизведение",
                NotificationManager.IMPORTANCE_LOW
            ).apply { setShowBadge(false) }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        saveProgress()
        stopProgressUpdates()
        mediaPlayer?.release()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "playback"
        const val NOTIFICATION_ID = 1
        const val ACTION_PLAY = "com.audiobooks.PLAY"
        const val ACTION_PLAY_PAUSE = "com.audiobooks.PLAY_PAUSE"
        const val ACTION_REWIND_10 = "com.audiobooks.REWIND_10"
        const val ACTION_FORWARD_10 = "com.audiobooks.FORWARD_10"
        const val ACTION_NEXT_CHAPTER = "com.audiobooks.NEXT_CHAPTER"
        const val EXTRA_TRACK_ID = "track_id"
        const val EXTRA_TRACK_URI = "track_uri"
        const val EXTRA_TRACK_TITLE = "track_title"
        const val EXTRA_TRACK_DURATION = "track_duration"
        const val ACTION_STOP = "com.audiobooks.STOP"
        const val ACTION_SEEK = "com.audiobooks.SEEK"
        const val ACTION_SPEED = "com.audiobooks.SPEED"
        const val ACTION_PREV = "com.audiobooks.PREV"
        const val ACTION_NEXT = "com.audiobooks.NEXT"
        const val ACTION_PLAY_INDEX = "com.audiobooks.PLAY_INDEX"
        const val EXTRA_POSITION_MS = "position_ms"
        const val EXTRA_SPEED = "speed"
        const val EXTRA_PLAYLIST_URIS = "playlist_uris"
        const val EXTRA_PLAYLIST_TITLES = "playlist_titles"
        const val EXTRA_PLAYLIST_IDS = "playlist_ids"
        const val EXTRA_PLAYLIST_DURATIONS = "playlist_durations"
        const val EXTRA_PLAYLIST_INDEX = "playlist_index"
    }
}
