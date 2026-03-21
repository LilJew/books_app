package com.audiobooks.app.catalog

/**
 * Группа книг с общим [name] (поле cycle_name на сервере), книги в [books] уже отсортированы по cycle_order.
 */
data class CatalogCycle(
    val name: String,
    val books: List<CatalogBook>,
)
