package com.audiobooks.app.recent

/**
 * Запись «недавно слушанного» — с устройства или из каталога.
 */
data class RecentEntry(
    val type: Type,
    val id: Long,
    val title: String,
    val subtitle: String?,
    val coverUrl: String?,
) {
    enum class Type { LIBRARY, CATALOG }
}
