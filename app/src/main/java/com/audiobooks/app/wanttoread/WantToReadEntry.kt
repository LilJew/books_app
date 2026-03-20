package com.audiobooks.app.wanttoread

data class WantToReadEntry(
    val bookId: Long,
    val title: String,
    val coverUrl: String? = null,
)
