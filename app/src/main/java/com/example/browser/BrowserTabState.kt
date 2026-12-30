package com.example.browser

import android.graphics.Bitmap
import com.example.data.BookmarkEntity
import com.example.data.SearchEngine
import java.util.UUID

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = NEW_TAB_URL,
    val title: String = "",
    val isIncognito: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isDesktopMode: Boolean = false,
    val errorMessage: String? = null,
    val thumbnail: Bitmap? = null,
    val favicon: Bitmap? = null,
    val lastActiveAt: Long = System.currentTimeMillis()
) {
    val isNewTab: Boolean get() = url.isBlank() || url == NEW_TAB_URL
}

data class OmniboxSuggestion(
    val title: String,
    val subtitle: String,
    val url: String,
    val kind: SuggestionKind
)

enum class SuggestionKind {
    SEARCH,
    DIRECT_URL,
    BOOKMARK,
    HISTORY
}

data class FindInPageState(
    val isVisible: Boolean = false,
    val query: String = "",
    val activeMatch: Int = 0,
    val totalMatches: Int = 0
)

data class SslWarningState(
    val tabId: String,
    val host: String
)

sealed interface ActiveOverlay {
    data object None : ActiveOverlay
    data object Tabs : ActiveOverlay
    data object Bookmarks : ActiveOverlay
    data object History : ActiveOverlay
    data object Menu : ActiveOverlay
}

data class BookmarkEditorState(
    val existing: BookmarkEntity? = null,
    val initialTitle: String = "",
    val initialUrl: String = ""
)

data class BrowserUiState(
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabId: String = "",
    val isOmniboxFocused: Boolean = false,
    val omniboxQuery: String = "",
    val suggestions: List<OmniboxSuggestion> = emptyList(),
    val activeOverlay: ActiveOverlay = ActiveOverlay.None,
    val showIncognitoTabsInSwitcher: Boolean = false,
    val findInPage: FindInPageState = FindInPageState(),
    val sslWarning: SslWarningState? = null,
    val bookmarkEditor: BookmarkEditorState? = null,
    val showClearHistoryDialog: Boolean = false,
    val showSearchEngineDialog: Boolean = false,
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val javaScriptEnabled: Boolean = true,
    val isFullscreenVideo: Boolean = false
) {
    val activeTab: BrowserTab?
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()

    val normalTabs: List<BrowserTab>
        get() = tabs.filter { !it.isIncognito }

    val incognitoTabs: List<BrowserTab>
        get() = tabs.filter { it.isIncognito }
}
