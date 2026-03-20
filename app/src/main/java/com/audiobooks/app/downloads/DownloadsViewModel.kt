package com.audiobooks.app.downloads

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DownloadsViewModel(application: Application) : AndroidViewModel(application) {

    private val _books = MutableStateFlow<List<DownloadedBookEntry>>(emptyList())
    val books = _books.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _books.value = DownloadsRepository.getDownloadedBooks(getApplication())
        }
    }

    fun deleteBook(bookId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            DownloadsRepository.deleteBook(getApplication(), bookId)
            load()
            onDone()
        }
    }
}
