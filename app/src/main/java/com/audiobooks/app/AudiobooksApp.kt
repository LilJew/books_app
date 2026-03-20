package com.audiobooks.app

import android.app.Application
import com.audiobooks.app.recent.RecentRepository
import com.audiobooks.app.history.ListeningHistoryRepository
import com.audiobooks.app.wanttoread.WantToReadRepository

class AudiobooksApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RecentRepository.init(this)
        WantToReadRepository.init(this)
        ListeningHistoryRepository.init(this)
    }
}
