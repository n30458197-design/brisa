package com.example

import android.app.Application
import com.example.data.BrisaDatabase
import com.example.data.BrowserPreferences
import com.example.data.BrowserRepository

class AppContainer(application: Application) {
    private val database: BrisaDatabase by lazy { BrisaDatabase.getInstance(application) }
    val repository: BrowserRepository by lazy {
        BrowserRepository(
            bookmarkDao = database.bookmarkDao(),
            historyDao = database.historyDao()
        )
    }
    val preferences: BrowserPreferences by lazy { BrowserPreferences(application) }
}

class BrisaApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
