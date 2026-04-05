package com.audiobooks.app.player

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.lifecycle.AndroidViewModel
import com.audiobooks.app.BuildConfig
import com.audiobooks.app.catalog.CatalogBook
import com.audiobooks.app.catalog.CatalogChapter
import com.audiobooks.app.catalog.CatalogCycle
import com.audiobooks.app.catalog.CatalogRepository
import com.audiobooks.app.catalog.CatalogUrlValidator
import com.audiobooks.app.continueplaying.ContinueEntry
import com.audiobooks.app.continueplaying.ContinueRepository
import com.audiobooks.app.recent.RecentEntry
import com.audiobooks.app.recent.RecentRepository
import androidx.lifecycle.Observer
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.audiobooks.app.library.AudiobookTrack
import com.audiobooks.app.library.AudioLibrary
import com.audiobooks.app.downloads.DownloadsRepository
import com.audiobooks.app.history.ListeningHistoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    private val catalogUrlKey = "catalog_url"
    private val themeModeKey = "theme_mode"
    private val wifiOnlyDownloadsKey = "wifi_only_downloads"
    private val offlineOnlyPlaybackKey = "offline_only_playback"
    private val autoResumeKey = "auto_resume_last_book"
    private val autoAdvanceChaptersKey = "auto_advance_chapters"

    private val _themeMode = MutableStateFlow(prefs.getString(themeModeKey, "system") ?: "system")
    val themeMode = _themeMode.asStateFlow()

    private val _wifiOnlyDownloads = MutableStateFlow(prefs.getBoolean(wifiOnlyDownloadsKey, false))
    val wifiOnlyDownloads = _wifiOnlyDownloads.asStateFlow()

    private val _offlineOnlyPlayback = MutableStateFlow(prefs.getBoolean(offlineOnlyPlaybackKey, false))
    val offlineOnlyPlayback = _offlineOnlyPlayback.asStateFlow()

    private val _autoResumeLastBook = MutableStateFlow(prefs.getBoolean(autoResumeKey, true))
    val autoResumeLastBook = _autoResumeLastBook.asStateFlow()

    private val _autoAdvanceChapters = MutableStateFlow(prefs.getBoolean(autoAdvanceChaptersKey, true))
    val autoAdvanceChapters = _autoAdvanceChapters.asStateFlow()

    private val _tracks = MutableStateFlow<List<AudiobookTrack>>(emptyList())
    val tracks = _tracks.asStateFlow()

    private val _catalogUrl = MutableStateFlow(loadInitialCatalogUrl())
    val catalogUrl = _catalogUrl.asStateFlow()

    private val _catalogBooks = MutableStateFlow<List<CatalogBook>>(emptyList())
    val catalogBooks = _catalogBooks.asStateFlow()

    private val _catalogCycles = MutableStateFlow<List<CatalogCycle>>(emptyList())
    val catalogCycles = _catalogCycles.asStateFlow()

    private val _catalogLoading = MutableStateFlow(false)
    val catalogLoading = _catalogLoading.asStateFlow()

    private val _catalogError = MutableStateFlow<String?>(null)
    val catalogError = _catalogError.asStateFlow()

    private val _currentCatalogChapters = MutableStateFlow<List<CatalogChapter>>(emptyList())
    val currentCatalogChapters = _currentCatalogChapters.asStateFlow()

    private val _recentList = MutableStateFlow<List<RecentEntry>>(emptyList())
    val recentList = _recentList.asStateFlow()

    private val _continueEntryWithPosition = MutableStateFlow<Pair<ContinueEntry, Long>?>(null)
    val continueEntryWithPosition = _continueEntryWithPosition.asStateFlow()

    private var playbackService: PlaybackService? = null
    private var bound = false

    private val _playbackState = MutableLiveData(PlaybackState())
    val playbackState: LiveData<PlaybackState> = _playbackState

    private var playbackStateObserver: Observer<PlaybackState>? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            playbackService = (service as PlaybackService.LocalBinder).getService()
            bound = true
            playbackStateObserver = Observer { state -> _playbackState.postValue(state) }
            playbackService?.playbackState?.observeForever(playbackStateObserver!!)
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            playbackStateObserver?.let { obs ->
                playbackService?.playbackState?.removeObserver(obs)
            }
            playbackStateObserver = null
            playbackService = null
            bound = false
        }
    }

    fun bindService(context: Context) {
        context.bindService(
            Intent(context, PlaybackService::class.java),
            serviceConnection,
            Context.BIND_AUTO_CREATE
        )
    }

    fun unbindService(context: Context) {
        if (bound) {
            context.unbindService(serviceConnection)
            bound = false
        }
    }

    fun loadLibrary() {
        viewModelScope.launch {
            _tracks.value = AudioLibrary.loadTracks(getApplication())
            loadRecent()
            loadContinue()
            maybeAutoResumeFromContinue()
        }
    }

    fun loadRecent() {
        _recentList.value = RecentRepository.getRecent()
    }

    fun loadContinue() {
        ContinueRepository.init(getApplication())
        _continueEntryWithPosition.value = ContinueRepository.getContinueEntryWithPosition(getApplication())
    }

    private fun maybeAutoResumeFromContinue() {
        if (!_autoResumeLastBook.value) return
        val pair = _continueEntryWithPosition.value ?: return
        val (entry, _) = pair
        val app = getApplication<Application>()

        when (entry.type) {
            ContinueEntry.Type.LIBRARY -> {
                val track = _tracks.value.find { it.id == entry.trackId } ?: return
                // Use existing playback flow so UI/history is consistent.
                play(track)
            }
            ContinueEntry.Type.CATALOG -> {
                val catalogBookId = entry.catalogBookId ?: return
                val chapterId = -entry.trackId
                val baseUrl = validatedCatalogBaseFromPrefs()
                if (baseUrl.isBlank()) return

                val offlineOnly = _offlineOnlyPlayback.value
                val localUri = if (offlineOnly) {
                    DownloadsRepository.getLocalChapterUri(app, catalogBookId, chapterId)
                } else null

                // If offline-only is enabled, we only play downloaded chapters.
                if (offlineOnly && localUri == null) return

                val uriToPlay = if (localUri != null) {
                    localUri.toString()
                } else {
                    "$baseUrl/api/books/${catalogBookId}/file/${chapterId}"
                }

                val intent = Intent(app, PlaybackService::class.java).apply {
                    action = PlaybackService.ACTION_PLAY
                    putExtra(PlaybackService.EXTRA_TRACK_ID, entry.trackId)
                    putExtra(PlaybackService.EXTRA_TRACK_URI, uriToPlay)
                    putExtra(PlaybackService.EXTRA_TRACK_TITLE, entry.title)
                    putExtra(PlaybackService.EXTRA_TRACK_DURATION, 0L)
                }
                app.startForegroundService(intent)
            }
        }
    }

    fun play(track: AudiobookTrack) {
        RecentRepository.addRecent(
            RecentEntry(RecentEntry.Type.LIBRARY, track.id, track.title, track.artist, null)
        )
        ContinueRepository.setLastPlayed(
            ContinueEntry(track.id, track.title, track.artist, ContinueEntry.Type.LIBRARY, null)
        )
        loadRecent()
        loadContinue()
        val app = getApplication<Application>()
        val intent = Intent(app, PlaybackService::class.java).apply {
            action = PlaybackService.ACTION_PLAY
            putExtra(PlaybackService.EXTRA_TRACK_ID, track.id)
            putExtra(PlaybackService.EXTRA_TRACK_URI, track.uri.toString())
            putExtra(PlaybackService.EXTRA_TRACK_TITLE, track.title)
            putExtra(PlaybackService.EXTRA_TRACK_DURATION, track.durationMs)
        }
        app.startForegroundService(intent)
    }

    fun clearRecent() {
        RecentRepository.clearRecent()
        loadRecent()
    }

    fun removeRecentEntry(entry: RecentEntry) {
        RecentRepository.init(getApplication())
        RecentRepository.removeRecent(entry)
        loadRecent()
    }

    fun togglePlayPause() {
        playbackService?.togglePlayPause()
    }

    fun seekTo(positionMs: Long) {
        playbackService?.seekTo(positionMs)
    }

    fun setSpeed(speed: Float) {
        playbackService?.setSpeed(speed)
    }

    fun setSleepTimer(minutes: Int?) {
        playbackService?.setSleepTimer(minutes)
    }

    fun extendSleepTimer(minutes: Int = 15) {
        playbackService?.extendSleepTimer(minutes)
    }

    fun rewind() {
        playbackService?.seekRelative(-15_000)
    }

    fun forward() {
        playbackService?.seekRelative(15_000)
    }

    fun playPlaylistAt(index: Int) {
        playbackService?.playPlaylistAt(index)
    }

    /** Повторная попытка воспроизведения после сетевой ошибки. */
    fun retryPlayback() {
        playbackService?.retry()
    }

    /** Останавливает воспроизведение и закрывает плеер (прогресс сохраняется). */
    fun stopPlayback() {
        getApplication<Application>().startService(
            Intent(getApplication(), PlaybackService::class.java).apply {
                action = PlaybackService.ACTION_STOP
            },
        )
    }

    fun loadCatalogBookDetails(book: CatalogBook) {
        val url = _catalogUrl.value
        if (url.isBlank() || !CatalogUrlValidator.isValidCatalogBaseUrl(url.trim())) {
            _currentCatalogChapters.value = emptyList()
            return
        }
        viewModelScope.launch {
            try {
                val (_, chapters) = CatalogRepository.fetchBookDetails(url, book.id)
                _currentCatalogChapters.value = chapters
            } catch (_: Exception) {
                _currentCatalogChapters.value = emptyList()
            }
        }
    }

    fun playCatalogBook(book: CatalogBook) {
        if (!book.hasAudio) return
        RecentRepository.addRecent(
            RecentEntry(RecentEntry.Type.CATALOG, book.id, book.title, book.author, book.coverUrl)
        )
        ContinueRepository.init(getApplication())
        ContinueRepository.setLastPlayed(
            ContinueEntry(
                trackId = -book.id,
                title = book.title,
                subtitle = book.author,
                type = ContinueEntry.Type.CATALOG,
                catalogBookId = book.id,
            )
        )
        loadRecent()
        val base = _catalogUrl.value.trim().removeSuffix("/")
        if (base.isBlank() || !CatalogUrlValidator.isValidCatalogBaseUrl(_catalogUrl.value.trim())) return
        val audioUrl = "$base/api/books/${book.id}/file"
        val app = getApplication<Application>()
        val intent = Intent(app, PlaybackService::class.java).apply {
            action = PlaybackService.ACTION_PLAY
            putExtra(PlaybackService.EXTRA_TRACK_ID, -book.id)
            putExtra(PlaybackService.EXTRA_TRACK_URI, audioUrl)
            putExtra(PlaybackService.EXTRA_TRACK_TITLE, book.title)
            putExtra(
                PlaybackService.EXTRA_TRACK_DURATION,
                (book.durationSeconds ?: 0L) * 1000L,
            )
        }
        app.startForegroundService(intent)
        loadContinue()
    }

    fun playCatalogChapter(book: CatalogBook, chapter: CatalogChapter) {
        if (!book.hasAudio) return
        val base = _catalogUrl.value.trim().removeSuffix("/")
        if (base.isBlank() || !CatalogUrlValidator.isValidCatalogBaseUrl(_catalogUrl.value.trim())) return
        val audioUrl = "$base/api/books/${book.id}/file/${chapter.id}"
        ContinueRepository.init(getApplication())
        ContinueRepository.setLastPlayed(
            ContinueEntry(
                trackId = -chapter.id,
                title = "${book.title} — ${chapter.title}",
                subtitle = book.author,
                type = ContinueEntry.Type.CATALOG,
                catalogBookId = book.id,
            )
        )
        val app = getApplication<Application>()
        val intent = Intent(app, PlaybackService::class.java).apply {
            action = PlaybackService.ACTION_PLAY
            putExtra(PlaybackService.EXTRA_TRACK_ID, -chapter.id)
            putExtra(PlaybackService.EXTRA_TRACK_URI, audioUrl)
            putExtra(PlaybackService.EXTRA_TRACK_TITLE, "${book.title} — ${chapter.title}")
            putExtra(PlaybackService.EXTRA_TRACK_DURATION, 0L)
        }
        app.startForegroundService(intent)
        loadContinue()
    }

    /**
     * @return false если строка не пустая, но не является допустимым http(s) URL с хостом.
     */
    fun setCatalogUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            _catalogUrl.value = ""
            prefs.edit().putString(catalogUrlKey, "").apply()
            _catalogError.value = null
            return true
        }
        if (!CatalogUrlValidator.isValidCatalogBaseUrl(trimmed)) {
            return false
        }
        _catalogUrl.value = trimmed
        prefs.edit().putString(catalogUrlKey, trimmed).apply()
        _catalogError.value = null
        return true
    }

    private fun loadInitialCatalogUrl(): String {
        val stored = prefs.getString(catalogUrlKey, BuildConfig.DEFAULT_CATALOG_URL) ?: BuildConfig.DEFAULT_CATALOG_URL
        if (stored.isBlank()) return ""
        if (!CatalogUrlValidator.isValidCatalogBaseUrl(stored)) {
            prefs.edit().putString(catalogUrlKey, BuildConfig.DEFAULT_CATALOG_URL).apply()
            return BuildConfig.DEFAULT_CATALOG_URL
        }
        return stored
    }

    private fun validatedCatalogBaseFromPrefs(): String {
        val raw = prefs.getString(catalogUrlKey, BuildConfig.DEFAULT_CATALOG_URL) ?: BuildConfig.DEFAULT_CATALOG_URL
        val t = raw.trim().removeSuffix("/")
        if (t.isEmpty()) return ""
        return if (CatalogUrlValidator.isValidCatalogBaseUrl(raw.trim())) t else ""
    }

    fun setThemeMode(mode: String) {
        if (mode in listOf("system", "light", "dark")) {
            _themeMode.value = mode
            prefs.edit().putString(themeModeKey, mode).apply()
        }
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        _wifiOnlyDownloads.value = enabled
        prefs.edit().putBoolean(wifiOnlyDownloadsKey, enabled).apply()
    }

    fun setOfflineOnlyPlayback(enabled: Boolean) {
        _offlineOnlyPlayback.value = enabled
        prefs.edit().putBoolean(offlineOnlyPlaybackKey, enabled).apply()
    }

    fun setAutoResumeLastBook(enabled: Boolean) {
        _autoResumeLastBook.value = enabled
        prefs.edit().putBoolean(autoResumeKey, enabled).apply()
    }

    fun setAutoAdvanceChapters(enabled: Boolean) {
        _autoAdvanceChapters.value = enabled
        prefs.edit().putBoolean(autoAdvanceChaptersKey, enabled).apply()
    }

    fun clearListeningHistory() {
        ListeningHistoryRepository.clearHistory(getApplication())
    }

    fun loadCatalog() {
        val url = _catalogUrl.value
        if (url.isBlank()) {
            _catalogBooks.value = emptyList()
            _catalogCycles.value = emptyList()
            _catalogError.value = null
            _currentCatalogChapters.value = emptyList()
            return
        }
        viewModelScope.launch {
            _catalogLoading.value = true
            _catalogError.value = null
            try {
                _catalogBooks.value = CatalogRepository.fetchCatalog(url)
                _catalogCycles.value = try {
                    CatalogRepository.fetchCycles(url)
                } catch (_: Exception) {
                    emptyList()
                }
            } catch (e: Exception) {
                _catalogBooks.value = emptyList()
                _catalogCycles.value = emptyList()
                _currentCatalogChapters.value = emptyList()
                val baseMsg = e.message ?: "Ошибка загрузки"
                _catalogError.value = if (url.contains("127.0.0.1") || url.contains("localhost")) {
                    "С телефона localhost недоступен. Укажите IP компьютера в сети, например http://192.168.1.5:3000"
                } else {
                    baseMsg
                }
            } finally {
                _catalogLoading.value = false
            }
        }
    }
}
