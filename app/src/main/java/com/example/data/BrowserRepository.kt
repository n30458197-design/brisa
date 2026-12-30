package com.example.data

import kotlinx.coroutines.flow.Flow

class BrowserRepository(
    private val bookmarkDao: BookmarkDao,
    private val historyDao: HistoryDao
) {
    val bookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.getAllBookmarks()
    val history: Flow<List<HistoryEntity>> = historyDao.getRecentHistory()

    suspend fun ensureDefaultBookmarks() {
        if (bookmarkDao.getCount() == 0) {
            val now = System.currentTimeMillis()
            val defaults = listOf(
                BookmarkEntity(title = "Wikipedia", url = "https://es.wikipedia.org", createdAt = now),
                BookmarkEntity(title = "DuckDuckGo", url = "https://duckduckgo.com", createdAt = now + 1),
                BookmarkEntity(title = "BBC Mundo", url = "https://www.bbc.com/mundo", createdAt = now + 2),
                BookmarkEntity(title = "YouTube", url = "https://m.youtube.com", createdAt = now + 3),
                BookmarkEntity(title = "GitHub", url = "https://github.com", createdAt = now + 4),
                BookmarkEntity(title = "MDN Web Docs", url = "https://developer.mozilla.org/es/", createdAt = now + 5),
                BookmarkEntity(title = "Xataka", url = "https://www.xataka.com", createdAt = now + 6),
                BookmarkEntity(title = "Tiempo", url = "https://www.windy.com", createdAt = now + 7),
            )
            bookmarkDao.insertAll(defaults)
        }
    }

    suspend fun toggleBookmark(title: String, url: String): Boolean {
        val existing = bookmarkDao.getByUrl(url)
        return if (existing != null) {
            bookmarkDao.delete(existing)
            false
        } else {
            val cleanTitle = title.trim().ifBlank { url }
            bookmarkDao.insert(BookmarkEntity(title = cleanTitle, url = url))
            true
        }
    }

    suspend fun saveBookmark(title: String, url: String, existingId: Long = 0L) {
        val normalizedUrl = url.trim()
        val normalizedTitle = title.trim().ifBlank { normalizedUrl }
        if (existingId > 0L) {
            bookmarkDao.update(
                BookmarkEntity(
                    id = existingId,
                    title = normalizedTitle,
                    url = normalizedUrl
                )
            )
        } else {
            bookmarkDao.insert(
                BookmarkEntity(
                    title = normalizedTitle,
                    url = normalizedUrl
                )
            )
        }
    }

    suspend fun deleteBookmark(bookmark: BookmarkEntity) {
        bookmarkDao.delete(bookmark)
    }

    suspend fun recordVisit(title: String, url: String) {
        if (url.isBlank() || url.startsWith("about:") || url.startsWith("brisa:")) return
        historyDao.deleteByUrl(url)
        historyDao.insert(
            HistoryEntity(
                title = title.trim().ifBlank { url },
                url = url,
                visitedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteHistoryItem(id: Long) {
        historyDao.deleteById(id)
    }

    suspend fun clearHistory() {
        historyDao.clearAll()
    }
}
