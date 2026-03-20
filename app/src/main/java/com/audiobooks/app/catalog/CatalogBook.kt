package com.audiobooks.app.catalog

/**
 * Книга из веб-каталога (API /api/books).
 */
data class CatalogBook(
    val id: Long,
    val title: String,
    val author: String,
    val narrator: String?,
    val description: String?,
    val coverUrl: String?,
    val durationSeconds: Long?,
    val hasAudio: Boolean,
    val hasText: Boolean,
)
