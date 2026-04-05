package com.audiobooks.app.catalog

import android.net.Uri

/**
 * Проверка базового URL каталога: только http/https, с хостом (защита от javascript:, file: и т.п.).
 */
object CatalogUrlValidator {

    fun isValidCatalogBaseUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return true
        val uri = Uri.parse(trimmed)
        if (!uri.isHierarchical) return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host
        if (host.isNullOrBlank()) return false
        return true
    }
}
