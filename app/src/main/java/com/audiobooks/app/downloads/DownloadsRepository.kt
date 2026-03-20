package com.audiobooks.app.downloads

import android.content.Context
import android.os.Build
import android.os.StatFs
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private const val DOWNLOADS_DIR_NAME = "audiobooks_downloads"
private const val MANIFEST_FILE = "manifest.json"
private const val AUDIO_EXT = ".m4a"

object DownloadsRepository {

    fun getDownloadsBaseDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, DOWNLOADS_DIR_NAME).also { it.mkdirs() }
    }

    fun getDownloadDir(context: Context, bookId: Long): File {
        return File(getDownloadsBaseDir(context), bookId.toString()).also { it.mkdirs() }
    }

    private fun getManifestFile(context: Context, bookId: Long): File =
        File(getDownloadDir(context, bookId), MANIFEST_FILE)

    fun getLocalChapterFile(context: Context, bookId: Long, chapterId: Long): File =
        File(getDownloadDir(context, bookId), "$chapterId$AUDIO_EXT")

    /** Returns content URI for the chapter file if it exists, else null. */
    fun getLocalChapterUri(context: Context, bookId: Long, chapterId: Long): Uri? {
        val file = getLocalChapterFile(context, bookId, chapterId)
        return if (file.exists()) Uri.fromFile(file) else null
    }

    private fun getAvailableBytes(context: Context): Long {
        val dir = getDownloadsBaseDir(context)
        val statFs = StatFs(dir.absolutePath)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
            statFs.availableBytes
        } else {
            // Fallback (rare for this minSdk, but keeps the code safe)
            statFs.blockSizeLong * statFs.availableBlocksLong
        }
    }

    /** True if manifest exists and all chapter files are present. */
    fun isBookDownloaded(context: Context, bookId: Long, chapterIds: List<Long>): Boolean {
        if (chapterIds.isEmpty()) return false
        val manifest = getManifestFile(context, bookId)
        if (!manifest.exists()) return false
        return chapterIds.all { getLocalChapterFile(context, bookId, it).exists() }
    }

    /** Save manifest after successful download. */
    private suspend fun saveManifest(
        context: Context,
        bookId: Long,
        title: String,
        author: String,
        chapterIds: List<Long>,
    ) = withContext(Dispatchers.IO) {
        val obj = JSONObject().apply {
            put("bookId", bookId)
            put("title", title)
            put("author", author)
            put("chapterIds", org.json.JSONArray(chapterIds.toList()))
            put("downloadedAt", System.currentTimeMillis())
        }
        getManifestFile(context, bookId).writeText(obj.toString())
    }

    /**
     * Download all chapters. Emits progress: (current index 0-based, total, bytes for current file).
     * Yields to cancellation.
     */
    fun downloadBook(
        context: Context,
        baseUrl: String,
        bookId: Long,
        title: String,
        author: String,
        chapters: List<DownloadChapter>,
        onCancel: () -> Boolean,
    ): Flow<DownloadProgress> = flow {
        val normalized = baseUrl.trim().removeSuffix("/")
        val total = chapters.size
        for ((index, ch) in chapters.withIndex()) {
            if (onCancel()) break
            val url = "$normalized/api/books/$bookId/file/${ch.id}"
            val outFile = getLocalChapterFile(context, bookId, ch.id)
            outFile.parentFile?.mkdirs()
            var downloaded = 0L
            var contentLength = 0L
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("Accept", "audio/*")
                conn.connect()
                if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                    conn.disconnect()
                    throw Exception("HTTP ${conn.responseCode}")
                }
                contentLength = conn.contentLengthLong.coerceAtLeast(0L)

                // Pre-check free space (best-effort, only when server provides Content-Length).
                val availableBytes = getAvailableBytes(context)
                if (contentLength > 0L && availableBytes < contentLength) {
                    conn.disconnect()
                    outFile.delete()
                    throw Exception("Недостаточно свободного места для загрузки аудио. Свободно: ${availableBytes / (1024 * 1024)} МБ, нужно: ${contentLength / (1024 * 1024)} МБ.")
                }

                conn.inputStream.use { input ->
                    outFile.outputStream().use { output ->
                        val buf = ByteArray(32 * 1024)
                        var read: Int
                        while (input.read(buf).also { read = it } != -1) {
                            if (onCancel()) break
                            output.write(buf, 0, read)
                            downloaded += read
                            emit(DownloadProgress(index, total, downloaded, contentLength))
                        }
                    }
                }
                conn.disconnect()
            } catch (e: Exception) {
                outFile.delete()
                throw e
            }
        }
        if (!onCancel()) {
            saveManifest(context, bookId, title, author, chapters.map { it.id })
        }
    }.flowOn(Dispatchers.IO)

    suspend fun deleteBook(context: Context, bookId: Long) = withContext(Dispatchers.IO) {
        getDownloadDir(context, bookId).deleteRecursively()
    }

    /** Удаляет все скачанные книги с устройства (папка audiobooks_downloads). */
    suspend fun deleteAllDownloads(context: Context) = withContext(Dispatchers.IO) {
        getDownloadsBaseDir(context).deleteRecursively()
    }

    /** List all downloaded books (from manifests). */
    suspend fun getDownloadedBooks(context: Context): List<DownloadedBookEntry> = withContext(Dispatchers.IO) {
        val base = getDownloadsBaseDir(context)
        if (!base.exists()) return@withContext emptyList()
        base.listFiles()?.filter { it.isDirectory }?.mapNotNull { dir ->
            val bookId = dir.name.toLongOrNull() ?: return@mapNotNull null
            val manifest = File(dir, MANIFEST_FILE)
            if (!manifest.exists()) return@mapNotNull null
            try {
                val obj = JSONObject(manifest.readText())
                val sizeBytes = dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
                DownloadedBookEntry(
                    bookId = bookId,
                    title = obj.optString("title", ""),
                    author = obj.optString("author", ""),
                    sizeBytes = sizeBytes,
                )
            } catch (_: Exception) {
                null
            }
        }?.sortedByDescending { it.bookId } ?: emptyList()
    }

    /** All chapter IDs we consider for this book (from manifest or from provided list). */
    fun getDownloadedChapterIds(context: Context, bookId: Long, fallbackChapterIds: List<Long>): List<Long> {
        val manifest = getManifestFile(context, bookId)
        if (!manifest.exists()) return emptyList()
        return try {
            val arr = JSONObject(manifest.readText()).optJSONArray("chapterIds") ?: return emptyList()
            List(arr.length()) { arr.getLong(it) }.filter { id ->
                getLocalChapterFile(context, bookId, id).exists()
            }
        } catch (_: Exception) {
            emptyList()
        }.ifEmpty { fallbackChapterIds.filter { getLocalChapterFile(context, bookId, it).exists() } }
    }
}

data class DownloadChapter(val id: Long, val title: String)

/** Скачанная книга для списка в «Скачано». */
data class DownloadedBookEntry(
    val bookId: Long,
    val title: String,
    val author: String,
    val sizeBytes: Long,
)

data class DownloadProgress(
    val currentIndex: Int,
    val totalChapters: Int,
    val bytesDownloaded: Long,
    val bytesTotal: Long,
)
