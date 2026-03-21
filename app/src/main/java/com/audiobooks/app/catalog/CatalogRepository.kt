package com.audiobooks.app.catalog

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object CatalogRepository {

    suspend fun fetchCycles(baseUrl: String): List<CatalogCycle> = withContext(Dispatchers.IO) {
        val normalized = baseUrl.trim().removeSuffix("/")
        val url = URL("$normalized/api/books/cycles")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/json")
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw Exception("HTTP ${conn.responseCode}")
            }
            val json = conn.inputStream.use { it.bufferedReader().readText() }
            val root = JSONObject(json)
            val arr = root.optJSONArray("cycles") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val group = arr.getJSONObject(i)
                    val name = group.optString("cycle_name", "").trim()
                    if (name.isEmpty()) continue
                    val booksArr = group.optJSONArray("books") ?: JSONArray()
                    val books = buildList {
                        for (j in 0 until booksArr.length()) {
                            add(parseCycleBookJson(booksArr.getJSONObject(j), normalized))
                        }
                    }
                    if (books.isNotEmpty()) add(CatalogCycle(name = name, books = books))
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun fetchCatalog(baseUrl: String): List<CatalogBook> = withContext(Dispatchers.IO) {
        val normalized = baseUrl.trim().removeSuffix("/")
        val url = URL("$normalized/api/books")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/json")
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw Exception("HTTP ${conn.responseCode}")
            }
            val json = conn.inputStream.use { it.bufferedReader().readText() }
            val arr = JSONArray(json)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                var book = parseCatalogBook(obj)
                if (obj.optString("cover_filename", "").trim().isNotEmpty()) {
                    book = book.copy(coverUrl = "$normalized/api/books/${book.id}/cover")
                }
                book
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun fetchBookDetails(baseUrl: String, id: Long): Pair<CatalogBook, List<CatalogChapter>> =
        withContext(Dispatchers.IO) {
            val normalized = baseUrl.trim().removeSuffix("/")
            val url = URL("$normalized/api/books/$id")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Accept", "application/json")
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                    throw Exception("HTTP ${conn.responseCode}")
                }
                val json = conn.inputStream.use { it.bufferedReader().readText() }
                val obj = JSONObject(json)
                var book = parseCatalogBook(obj)
                if (obj.optString("cover_filename", "").trim().isNotEmpty()) {
                    book = book.copy(coverUrl = "$normalized/api/books/$id/cover")
                }
                val files = obj.optJSONArray("audio_files") ?: JSONArray()
                val chapters = buildList {
                    for (i in 0 until files.length()) {
                        val f = files.getJSONObject(i)
                        val fileId = f.optLong("id", 0L)
                        if (fileId <= 0L) continue
                        val originalName = f.optString("original_name", "")
                        val rawTitle = when {
                            originalName.isNotBlank() && !originalName.equals(
                                "null",
                                ignoreCase = true
                            ) -> originalName
                            files.length() > 1 -> "Глава ${i + 1}"
                            else -> book.title
                        }
                        val prettyTitle = rawTitle
                            .substringBeforeLast('.', missingDelimiterValue = rawTitle)
                            .replace('_', ' ')
                            .replace('-', ' ')
                            .trim()
                            .ifEmpty { "Глава ${i + 1}" }
                        add(CatalogChapter(id = fileId, title = prettyTitle))
                    }
                }.sortedWith(Comparator { a, b -> naturalCompare(a.title, b.title) })
                book to chapters
            } finally {
                conn.disconnect()
            }
        }

    /** Natural order: "Глава 2" before "Глава 10", case-insensitive. */
    private fun naturalCompare(a: String, b: String): Int {
        val ra = a.lowercase(Locale.ROOT)
        val rb = b.lowercase(Locale.ROOT)
        var i = 0
        var j = 0
        while (i < ra.length && j < rb.length) {
            val na = ra.substring(i).takeWhile { it.isDigit() }
            val nb = rb.substring(j).takeWhile { it.isDigit() }
            if (na.isNotEmpty() && nb.isNotEmpty()) {
                val diff = na.toLongOrNull()?.compareTo(nb.toLongOrNull() ?: 0L) ?: na.compareTo(nb)
                if (diff != 0) return diff
                i += na.length
                j += nb.length
                continue
            }
            val ta = ra.substring(i).takeWhile { !it.isDigit() }
            val tb = rb.substring(j).takeWhile { !it.isDigit() }
            val cmp = ta.compareTo(tb)
            if (cmp != 0) return cmp
            i += ta.length
            j += tb.length
        }
        return (ra.length - i).compareTo(rb.length - j)
    }

    private fun parseCatalogBook(obj: JSONObject): CatalogBook {
        val rawDescription = obj.optString("description", "")
        val rawCover = obj.optString("cover_url", "")
        val rawNarrator = obj.optString("narrator", "")
        val rawCycle = obj.optString("cycle_name", "")
        val cycleOrder = if (!obj.has("cycle_order") || obj.isNull("cycle_order")) {
            null
        } else {
            try {
                obj.getInt("cycle_order")
            } catch (_: Exception) {
                null
            }
        }
        return CatalogBook(
            id = obj.optLong("id", 0L),
            title = obj.optString("title", ""),
            author = obj.optString("author", ""),
            narrator = rawNarrator.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) },
            description = rawDescription
                .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) },
            coverUrl = rawCover
                .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) },
            durationSeconds = obj.optLong("duration_seconds", 0L).takeIf { it > 0 },
            hasAudio = obj.optInt("audio_files_count", obj.optJSONArray("audio_files")?.length() ?: 0) > 0,
            // В org.json optString() превращает JSON null в строку "null", поэтому ориентируемся только на count.
            hasText = obj.optInt("text_files_count", 0) > 0,
            cycleName = rawCycle.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) },
            cycleOrder = cycleOrder,
        )
    }

    /** Книга из ответа GET /api/books/cycles (поля hasAudio / hasText). */
    private fun parseCycleBookJson(obj: JSONObject, normalizedBase: String): CatalogBook {
        val id = obj.optLong("id", 0L)
        val rawDescription = obj.optString("description", "")
        val rawCover = obj.optString("cover_url", "")
        val rawNarrator = obj.optString("narrator", "")
        val rawCycle = obj.optString("cycle_name", "")
        val cycleOrder = if (!obj.has("cycle_order") || obj.isNull("cycle_order")) {
            null
        } else {
            try {
                obj.getInt("cycle_order")
            } catch (_: Exception) {
                null
            }
        }
        var coverUrl = rawCover.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        if (obj.optString("cover_filename", "").trim().isNotEmpty() && id > 0) {
            coverUrl = "$normalizedBase/api/books/$id/cover"
        }
        return CatalogBook(
            id = id,
            title = obj.optString("title", ""),
            author = obj.optString("author", ""),
            narrator = rawNarrator.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) },
            description = rawDescription.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) },
            coverUrl = coverUrl,
            durationSeconds = obj.optLong("duration_seconds", 0L).takeIf { it > 0 },
            hasAudio = obj.optBoolean("hasAudio", false),
            hasText = obj.optBoolean("hasText", false),
            cycleName = rawCycle.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) },
            cycleOrder = cycleOrder,
        )
    }
}
