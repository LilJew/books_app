package com.audiobooks.app.reader

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.audiobooks.app.BuildConfig
import com.audiobooks.app.catalog.CatalogUrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLDecoder
import java.net.HttpURLConnection
import java.net.URL

class TextReaderViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    private val catalogUrlKey = "catalog_url"

    private val _text = MutableStateFlow<String?>(null)
    val text = _text.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _showDownload = MutableStateFlow(false)
    val showDownload = _showDownload.asStateFlow()

    private val _externalOpenFile = MutableStateFlow<File?>(null)
    val externalOpenFile = _externalOpenFile.asStateFlow()

    fun load(bookId: Long) {
        if (bookId <= 0) return
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            _showDownload.value = false
            _externalOpenFile.value = null
            try {
                val t = fetchAndCacheText(bookId)
                _text.value = t
            } catch (e: Exception) {
                val cached = readCache(bookId)
                if (cached != null) {
                    _text.value = cached
                    _error.value = "Нет сети — открыт сохранённый текст"
                } else {
                    _text.value = null
                    val msg = e.message ?: "Ошибка загрузки текста"
                    if (msg.contains("415") || msg.contains("не поддерживается", ignoreCase = true)) {
                        _error.value =
                            "Этот формат нельзя читать внутри приложения.\n" +
                            "Нажмите «Скачать / открыть в приложении» и выберите стороннюю читалку в меню."
                        _showDownload.value = true
                        // Попробуем сразу открыть во внешней читалке: скачиваем оригинальный файл и отдаём Activity.
                        try {
                            _externalOpenFile.value = downloadOriginalToCache(bookId)
                        } catch (_: Exception) {
                            // если не удалось скачать — оставляем только кнопку
                        }
                    } else {
                        _error.value = msg
                    }
                }
            } finally {
                _loading.value = false
            }
        }
    }

    fun getDownloadUrl(bookId: Long): String {
        val baseUrl = validatedCatalogBaseUrl()
        return "$baseUrl/api/books/$bookId/text"
    }

    private fun validatedCatalogBaseUrl(): String {
        val raw = prefs.getString(catalogUrlKey, BuildConfig.DEFAULT_CATALOG_URL) ?: BuildConfig.DEFAULT_CATALOG_URL
        val t = raw.trim().removeSuffix("/")
        if (t.isEmpty()) return ""
        return if (CatalogUrlValidator.isValidCatalogBaseUrl(raw.trim())) t else ""
    }

    fun clearExternalOpenRequest() {
        _externalOpenFile.value = null
    }

    private suspend fun fetchAndCacheText(bookId: Long): String = withContext(Dispatchers.IO) {
        val baseUrl = validatedCatalogBaseUrl()
        if (baseUrl.isBlank()) throw IllegalStateException("Не задан адрес каталога")

        val url = URL("$baseUrl/api/books/$bookId/text/content")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("Accept", "text/plain")
        }
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                val msg = when (conn.responseCode) {
                    HttpURLConnection.HTTP_NOT_FOUND -> "Текстовая версия не загружена (404)"
                    HttpURLConnection.HTTP_UNSUPPORTED_TYPE -> "Формат не поддерживается для чтения в приложении (415)"
                    else -> "HTTP ${conn.responseCode}"
                }
                throw Exception(msg)
            }
            val text = conn.inputStream.use { it.bufferedReader(Charsets.UTF_8).readText() }
            writeCache(bookId, text)
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun cacheFile(bookId: Long): File {
        val dir = File(getApplication<Application>().filesDir, "books_text")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "book_$bookId.txt")
    }

    private suspend fun downloadOriginalToCache(bookId: Long): File = withContext(Dispatchers.IO) {
        val url = URL(getDownloadUrl(bookId))
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 30_000
        }
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw Exception("HTTP ${conn.responseCode}")
            }
            val filename = guessFilename(conn.getHeaderField("Content-Disposition"))
                ?: "book_$bookId"
            val ext = filename.substringAfterLast('.', missingDelimiterValue = "").takeIf { it.isNotBlank() }
            val safeName = "book_${bookId}_${System.currentTimeMillis()}" + (if (ext != null) ".$ext" else "")
            val outFile = File(getApplication<Application>().cacheDir, safeName)
            conn.inputStream.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
            outFile
        } finally {
            conn.disconnect()
        }
    }

    private fun guessFilename(contentDisposition: String?): String? {
        if (contentDisposition.isNullOrBlank()) return null
        val parts = contentDisposition.split(';').map { it.trim() }
        val raw = parts.firstOrNull { it.startsWith("filename=", ignoreCase = true) }
            ?.substringAfter("=", "")
            ?.trim()
            ?.trim('"')
            ?: return null
        return try {
            URLDecoder.decode(raw, "UTF-8")
        } catch (_: Exception) {
            raw
        }
    }

    private fun writeCache(bookId: Long, text: String) {
        try {
            cacheFile(bookId).writeText(text, Charsets.UTF_8)
        } catch (_: Exception) {
            // ignore cache write failures
        }
    }

    private fun readCache(bookId: Long): String? =
        try {
            val f = cacheFile(bookId)
            if (f.exists()) f.readText(Charsets.UTF_8) else null
        } catch (_: Exception) {
            null
        }
}

