package com.audiobooks.app

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.viewModelScope
import com.audiobooks.app.BuildConfig
import com.audiobooks.app.catalog.CatalogBook
import com.audiobooks.app.catalog.CatalogChapter
import com.audiobooks.app.catalog.CatalogRepository
import com.audiobooks.app.catalog.CatalogUrlValidator
import com.audiobooks.app.downloads.DownloadProgress
import com.audiobooks.app.downloads.DownloadChapter
import com.audiobooks.app.downloads.DownloadsRepository
import com.audiobooks.app.continueplaying.ContinueEntry
import com.audiobooks.app.continueplaying.ContinueRepository
import com.audiobooks.app.player.PlaybackService
import com.audiobooks.app.recent.RecentEntry
import com.audiobooks.app.wanttoread.WantToReadEntry
import com.audiobooks.app.wanttoread.WantToReadRepository
import com.audiobooks.app.recent.RecentRepository
import com.audiobooks.app.player.PlaybackState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BookDetailViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    private val catalogUrlKey = "catalog_url"
    private val wifiOnlyDownloadsKey = "wifi_only_downloads"

    private val _book = MutableStateFlow<CatalogBook?>(null)
    val book = _book.asStateFlow()

    private val _chapters = MutableStateFlow<List<CatalogChapter>>(emptyList())
    val chapters = _chapters.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private var playbackService: PlaybackService? = null
    private var bound = false
    private val _playbackState = MutableLiveData(PlaybackState())
    val playbackState: LiveData<PlaybackState> = _playbackState
    private var playbackStateObserver: Observer<PlaybackState>? = null

    private val _downloadProgress = MutableStateFlow<DownloadProgress?>(null)
    val downloadProgress = _downloadProgress.asStateFlow()
    private var downloadJob: Job? = null
    private var downloadCancelRequested = false

    private val _inWantToRead = MutableStateFlow(false)
    val inWantToRead = _inWantToRead.asStateFlow()

    /** Другие книги того же цикла (по данным GET /api/books/cycles), отсортированы по cycle_order. */
    private val _booksInSameCycle = MutableStateFlow<List<CatalogBook>>(emptyList())
    val booksInSameCycle = _booksInSameCycle.asStateFlow()

    /** «Продолжить с X» для этой книги, если её уже слушали (каталог). */
    private val _continueOnBook = MutableStateFlow<Pair<ContinueEntry, Long>?>(null)
    val continueOnBook = _continueOnBook.asStateFlow()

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

    fun togglePlayPause() = playbackService?.togglePlayPause()
    fun seekTo(positionMs: Long) = playbackService?.seekTo(positionMs)
    fun rewind() = playbackService?.seekRelative(-15_000)
    fun forward() = playbackService?.seekRelative(15_000)
    fun setSpeed(speed: Float) = playbackService?.setSpeed(speed)
    fun setSleepTimer(minutes: Int?) = playbackService?.setSleepTimer(minutes)

    fun extendSleepTimer(minutes: Int = 15) = playbackService?.extendSleepTimer(minutes)
    fun playPlaylistAt(index: Int) = playbackService?.playPlaylistAt(index)

    /** Повторная попытка воспроизведения после сетевой ошибки. */
    fun retryPlayback() = playbackService?.retry()

    /** Останавливает воспроизведение (закрыть плеер, прогресс сохраняется). */
    fun stopPlayback() {
        getApplication<Application>().startService(
            Intent(getApplication(), PlaybackService::class.java).apply {
                action = PlaybackService.ACTION_STOP
            },
        )
    }

    fun refreshInWantToRead(bookId: Long) {
        WantToReadRepository.init(getApplication())
        _inWantToRead.value = WantToReadRepository.contains(bookId)
    }

    fun toggleWantToRead(book: CatalogBook) {
        WantToReadRepository.init(getApplication())
        if (WantToReadRepository.contains(book.id)) {
            WantToReadRepository.remove(book.id)
            _inWantToRead.value = false
        } else {
            WantToReadRepository.add(WantToReadEntry(book.id, book.title, book.coverUrl))
            _inWantToRead.value = true
        }
    }

    fun loadBook(bookId: Long) {
        val baseUrl = getCatalogBaseUrl()
        if (baseUrl.isBlank()) {
            _loading.value = false
            _error.value = "Не задан адрес каталога"
            return
        }
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            _booksInSameCycle.value = emptyList()
            try {
                val (b, ch) = CatalogRepository.fetchBookDetails(baseUrl.trim().removeSuffix("/"), bookId)
                _book.value = b
                _chapters.value = ch
                refreshInWantToRead(bookId)
                loadContinueForBook(bookId)
                loadBooksInSameCycle(baseUrl.trim().removeSuffix("/"), b)
            } catch (e: Exception) {
                _book.value = null
                _chapters.value = emptyList()
                _booksInSameCycle.value = emptyList()
                _error.value = e.message ?: "Ошибка загрузки"
            } finally {
                _loading.value = false
            }
        }
    }

    private fun loadBooksInSameCycle(baseUrl: String, book: CatalogBook) {
        val cycle = book.cycleName?.trim().orEmpty()
        if (cycle.isEmpty() || baseUrl.isBlank()) {
            _booksInSameCycle.value = emptyList()
            return
        }
        viewModelScope.launch {
            try {
                val cycles = CatalogRepository.fetchCycles(baseUrl)
                val group = cycles.firstOrNull { it.name == cycle }
                    ?: cycles.firstOrNull { it.name.equals(cycle, ignoreCase = true) }
                _booksInSameCycle.value =
                    group?.books?.sortedBy { it.cycleOrder ?: Int.MAX_VALUE } ?: emptyList()
            } catch (_: Exception) {
                _booksInSameCycle.value = emptyList()
            }
        }
    }

    fun getCatalogBaseUrl(): String {
        val raw = prefs.getString(catalogUrlKey, BuildConfig.DEFAULT_CATALOG_URL) ?: BuildConfig.DEFAULT_CATALOG_URL
        val trimmed = raw.trim().removeSuffix("/")
        if (trimmed.isEmpty()) return ""
        return if (CatalogUrlValidator.isValidCatalogBaseUrl(raw.trim())) trimmed else ""
    }

    fun loadContinueForBook(catalogBookId: Long) {
        ContinueRepository.init(getApplication())
        _continueOnBook.value = ContinueRepository.getContinueForBook(getApplication(), catalogBookId)
    }

    fun isBookDownloaded(bookId: Long, chapterIds: List<Long>): Boolean =
        DownloadsRepository.isBookDownloaded(getApplication(), bookId, chapterIds)

    fun startDownload(book: CatalogBook, chapters: List<CatalogChapter>) {
        val base = getCatalogBaseUrl()
        if (base.isBlank()) return
        if (chapters.isEmpty()) return
        val wifiOnly = prefs.getBoolean(wifiOnlyDownloadsKey, false)
        if (wifiOnly && !com.audiobooks.app.util.NetworkUtils.isWifiConnected(getApplication())) {
            _error.value = "Загрузка разрешена только по Wi‑Fi"
            return
        }
        downloadJob?.cancel()
        downloadCancelRequested = false
        _downloadProgress.value = DownloadProgress(0, chapters.size, 0L, 0L)
        downloadJob = viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val list = chapters.map { DownloadChapter(it.id, it.title) }
                DownloadsRepository.downloadBook(
                    context = app,
                    baseUrl = base,
                    bookId = book.id,
                    title = book.title,
                    author = book.author,
                    chapters = list,
                    onCancel = { downloadCancelRequested },
                ).collect { _downloadProgress.value = it }
            } catch (_: kotlinx.coroutines.CancellationException) {
                // cancelled
            } catch (e: Exception) {
                _error.value = e.message ?: "Ошибка загрузки"
            } finally {
                _downloadProgress.value = null
            }
        }
    }

    fun cancelDownload() {
        downloadCancelRequested = true
        downloadJob?.cancel()
        downloadJob = null
    }

    fun deleteDownload(bookId: Long) {
        viewModelScope.launch {
            DownloadsRepository.deleteBook(getApplication(), bookId)
            if (_book.value?.id == bookId) {
                _downloadProgress.value = null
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
        loadContinueForBook(book.id)
        val base = getCatalogBaseUrl()
        if (base.isBlank()) return
        val ch = _chapters.value
        if (ch.isEmpty()) {
            val app = getApplication<Application>()
            val intent = Intent(app, PlaybackService::class.java).apply {
                action = PlaybackService.ACTION_PLAY
                putExtra(PlaybackService.EXTRA_TRACK_ID, -book.id)
                putExtra(PlaybackService.EXTRA_TRACK_URI, "$base/api/books/${book.id}/file")
                putExtra(PlaybackService.EXTRA_TRACK_TITLE, book.title)
                putExtra(
                    PlaybackService.EXTRA_TRACK_DURATION,
                    (book.durationSeconds ?: 0L) * 1000L,
                )
            }
            app.startForegroundService(intent)
            return
        }
        startPlaylist(book, ch, 0, base)
    }

    fun playCatalogChapter(book: CatalogBook, chapter: CatalogChapter) {
        if (!book.hasAudio) return
        RecentRepository.addRecent(
            RecentEntry(RecentEntry.Type.CATALOG, book.id, book.title, book.author, book.coverUrl)
        )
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
        loadContinueForBook(book.id)
        val base = getCatalogBaseUrl()
        if (base.isBlank()) return
        val ch = _chapters.value
        val index = ch.indexOfFirst { it.id == chapter.id }
        if (ch.isEmpty() || index < 0) {
            val app = getApplication<Application>()
            val uri = DownloadsRepository.getLocalChapterUri(app, book.id, chapter.id)?.toString()
                ?: "$base/api/books/${book.id}/file/${chapter.id}"
            val intent = Intent(app, PlaybackService::class.java).apply {
                action = PlaybackService.ACTION_PLAY
                putExtra(PlaybackService.EXTRA_TRACK_ID, -chapter.id)
                putExtra(PlaybackService.EXTRA_TRACK_URI, uri)
                putExtra(PlaybackService.EXTRA_TRACK_TITLE, "${book.title} — ${chapter.title}")
                putExtra(PlaybackService.EXTRA_TRACK_DURATION, 0L)
            }
            app.startForegroundService(intent)
            return
        }
        startPlaylist(book, ch, index, base)
    }

    private fun startPlaylist(book: CatalogBook, chapters: List<CatalogChapter>, startIndex: Int, base: String) {
        val app = getApplication<Application>()
        val currentChapter = chapters.getOrNull(startIndex)
        if (currentChapter != null) {
            ContinueRepository.init(getApplication())
            ContinueRepository.setLastPlayed(
                ContinueEntry(
                    trackId = -currentChapter.id,
                    title = "${book.title} — ${currentChapter.title}",
                    subtitle = book.author,
                    type = ContinueEntry.Type.CATALOG,
                    catalogBookId = book.id,
                )
            )
            loadContinueForBook(book.id)
        }
        val uris = ArrayList(chapters.map { ch ->
            DownloadsRepository.getLocalChapterUri(app, book.id, ch.id)?.toString()
                ?: "$base/api/books/${book.id}/file/${ch.id}"
        })
        val titles = ArrayList(chapters.map { "${book.title} — ${it.title}" })
        val ids = LongArray(chapters.size) { i -> -chapters[i].id }
        val durations = LongArray(chapters.size) { 0L }
        val intent = Intent(app, PlaybackService::class.java).apply {
            action = PlaybackService.ACTION_PLAY
            putStringArrayListExtra(PlaybackService.EXTRA_PLAYLIST_URIS, uris)
            putStringArrayListExtra(PlaybackService.EXTRA_PLAYLIST_TITLES, titles)
            putExtra(PlaybackService.EXTRA_PLAYLIST_IDS, ids)
            putExtra(PlaybackService.EXTRA_PLAYLIST_DURATIONS, durations)
            putExtra(PlaybackService.EXTRA_PLAYLIST_INDEX, startIndex.coerceIn(0, uris.size - 1))
        }
        app.startForegroundService(intent)
    }
}
