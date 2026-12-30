package com.example.browser

import android.app.Application
import android.graphics.Bitmap
import android.view.View
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.BookmarkEntity
import com.example.data.BrowserPreferences
import com.example.data.BrowserRepository
import com.example.data.HistoryEntity
import com.example.data.SearchEngine
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BrowserViewModel(
    application: Application,
    private val repository: BrowserRepository,
    private val preferences: BrowserPreferences
) : AndroidViewModel(application), WebViewCallbacks {

    val webViewManager = WebViewManager(application.applicationContext, this)

    private val _uiState = MutableStateFlow(
        BrowserUiState(
            searchEngine = preferences.searchEngine,
            javaScriptEnabled = preferences.javaScriptEnabled
        )
    )
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntity>> = repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _customVideoView = MutableStateFlow<View?>(null)
    val customVideoView: StateFlow<View?> = _customVideoView.asStateFlow()

    init {
        val initialTab = BrowserTab(url = NEW_TAB_URL)
        _uiState.update {
            it.copy(
                tabs = listOf(initialTab),
                activeTabId = initialTab.id
            )
        }
        viewModelScope.launch {
            repository.ensureDefaultBookmarks()
        }
    }

    fun handleIncomingUrl(url: String?) {
        if (url.isNullOrBlank()) return
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return
        openNewTab(url = url, isIncognito = false)
    }

    fun onOmniboxFocusChanged(focused: Boolean) {
        _uiState.update { state ->
            val tab = state.activeTab
            val seedQuery = if (focused && tab != null && !tab.isNewTab) tab.url else ""
            state.copy(
                isOmniboxFocused = focused,
                omniboxQuery = if (focused) seedQuery else "",
                suggestions = if (focused) buildSuggestions(seedQuery, state.searchEngine) else emptyList()
            )
        }
    }

    fun onOmniboxQueryChanged(query: String) {
        _uiState.update { state ->
            state.copy(
                omniboxQuery = query,
                suggestions = buildSuggestions(query, state.searchEngine)
            )
        }
    }

    private fun buildSuggestions(query: String, engine: SearchEngine): List<OmniboxSuggestion> {
        val trimmed = query.trim()
        val result = mutableListOf<OmniboxSuggestion>()
        if (trimmed.isNotEmpty()) {
            if (UrlUtils.isLikelyUrl(trimmed)) {
                val resolved = UrlUtils.resolveInputToUrl(trimmed, engine)
                result.add(
                    OmniboxSuggestion(
                        title = trimmed,
                        subtitle = UrlUtils.displayHost(resolved),
                        url = resolved,
                        kind = SuggestionKind.DIRECT_URL
                    )
                )
            }
            result.add(
                OmniboxSuggestion(
                    title = trimmed,
                    subtitle = "Buscar en ${engine.displayName}",
                    url = UrlUtils.resolveInputToUrl(trimmed, engine),
                    kind = SuggestionKind.SEARCH
                )
            )
        }

        val matchingBookmarks = bookmarks.value
            .filter {
                trimmed.isEmpty() ||
                    it.title.contains(trimmed, ignoreCase = true) ||
                    it.url.contains(trimmed, ignoreCase = true)
            }
            .take(if (trimmed.isEmpty()) 4 else 3)
        matchingBookmarks.forEach { bm ->
            result.add(
                OmniboxSuggestion(
                    title = bm.title,
                    subtitle = UrlUtils.displayHost(bm.url),
                    url = bm.url,
                    kind = SuggestionKind.BOOKMARK
                )
            )
        }

        if (trimmed.isNotEmpty()) {
            val existingUrls = result.mapTo(mutableSetOf()) { it.url }
            history.value
                .filter {
                    it.url !in existingUrls && (
                        it.title.contains(trimmed, ignoreCase = true) ||
                            it.url.contains(trimmed, ignoreCase = true)
                        )
                }
                .take(4)
                .forEach { entry ->
                    result.add(
                        OmniboxSuggestion(
                            title = entry.title,
                            subtitle = UrlUtils.displayHost(entry.url),
                            url = entry.url,
                            kind = SuggestionKind.HISTORY
                        )
                    )
                }
        }
        return result
    }

    fun submitOmnibox(rawInput: String) {
        val resolvedUrl = UrlUtils.resolveInputToUrl(rawInput, _uiState.value.searchEngine)
        navigateActiveTab(resolvedUrl)
    }

    fun navigateActiveTab(url: String) {
        val state = _uiState.value
        val activeTab = state.activeTab ?: return
        if (url == NEW_TAB_URL || url.isBlank()) {
            goHome()
            return
        }
        val safeUrl = UrlUtils.resolveInputToUrl(url, state.searchEngine)
        updateTab(activeTab.id) {
            it.copy(
                url = safeUrl,
                isLoading = true,
                progress = 10,
                errorMessage = null,
                lastActiveAt = System.currentTimeMillis()
            )
        }
        _uiState.update {
            it.copy(
                isOmniboxFocused = false,
                omniboxQuery = "",
                suggestions = emptyList(),
                activeOverlay = ActiveOverlay.None,
                findInPage = FindInPageState()
            )
        }
        webViewManager.loadUrl(
            tabId = activeTab.id,
            url = safeUrl,
            isIncognito = activeTab.isIncognito,
            desktopMode = activeTab.isDesktopMode,
            javaScriptEnabled = state.javaScriptEnabled
        )
    }

    fun goHome() {
        val activeTab = _uiState.value.activeTab ?: return
        webViewManager.stopLoading(activeTab.id)
        webViewManager.clearFindMatches(activeTab.id)
        updateTab(activeTab.id) {
            it.copy(
                url = NEW_TAB_URL,
                title = "",
                isLoading = false,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                errorMessage = null,
                favicon = null,
                thumbnail = null
            )
        }
        _uiState.update {
            it.copy(
                isOmniboxFocused = false,
                activeOverlay = ActiveOverlay.None,
                findInPage = FindInPageState()
            )
        }
    }

    fun goBack(): Boolean {
        val state = _uiState.value
        if (state.isFullscreenVideo) {
            webViewManager.hideCustomVideoView()
            return true
        }
        if (state.isOmniboxFocused) {
            onOmniboxFocusChanged(false)
            return true
        }
        if (state.findInPage.isVisible) {
            closeFindInPage()
            return true
        }
        if (state.activeOverlay != ActiveOverlay.None) {
            setOverlay(ActiveOverlay.None)
            return true
        }
        val activeTab = state.activeTab ?: return false
        if (activeTab.isNewTab) return false
        return if (webViewManager.goBack(activeTab.id)) {
            true
        } else {
            goHome()
            true
        }
    }

    fun goForward() {
        val activeTab = _uiState.value.activeTab ?: return
        if (!activeTab.isNewTab) {
            webViewManager.goForward(activeTab.id)
        }
    }

    fun reloadOrStop() {
        val activeTab = _uiState.value.activeTab ?: return
        if (activeTab.isNewTab) return
        if (activeTab.isLoading) {
            webViewManager.stopLoading(activeTab.id)
            updateTab(activeTab.id) { it.copy(isLoading = false, progress = 0) }
        } else {
            updateTab(activeTab.id) { it.copy(isLoading = true, progress = 10, errorMessage = null) }
            webViewManager.reload(activeTab.id)
        }
    }

    fun openNewTab(url: String = NEW_TAB_URL, isIncognito: Boolean = false) {
        captureActiveThumbnail()
        val newTab = BrowserTab(
            url = url,
            isIncognito = isIncognito,
            isLoading = url != NEW_TAB_URL,
            progress = if (url != NEW_TAB_URL) 10 else 0
        )
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs + newTab,
                activeTabId = newTab.id,
                isOmniboxFocused = false,
                omniboxQuery = "",
                suggestions = emptyList(),
                activeOverlay = ActiveOverlay.None,
                showIncognitoTabsInSwitcher = isIncognito,
                findInPage = FindInPageState()
            )
        }
        if (url != NEW_TAB_URL) {
            val safeUrl = UrlUtils.resolveInputToUrl(url, _uiState.value.searchEngine)
            webViewManager.loadUrl(
                tabId = newTab.id,
                url = safeUrl,
                isIncognito = isIncognito,
                desktopMode = false,
                javaScriptEnabled = _uiState.value.javaScriptEnabled
            )
        }
    }

    fun selectTab(tabId: String) {
        val current = _uiState.value
        if (tabId != current.activeTabId) {
            captureActiveThumbnail()
        }
        _uiState.update { state ->
            state.copy(
                activeTabId = tabId,
                activeOverlay = ActiveOverlay.None,
                isOmniboxFocused = false,
                findInPage = FindInPageState()
            )
        }
    }

    fun closeTab(tabId: String) {
        val state = _uiState.value
        val target = state.tabs.firstOrNull { it.id == tabId } ?: return
        webViewManager.destroyTab(tabId, target.isIncognito)
        val remaining = state.tabs.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val freshTab = BrowserTab(url = NEW_TAB_URL, isIncognito = false)
            _uiState.update {
                it.copy(
                    tabs = listOf(freshTab),
                    activeTabId = freshTab.id,
                    showIncognitoTabsInSwitcher = false,
                    findInPage = FindInPageState()
                )
            }
        } else {
            val nextActiveId = if (state.activeTabId == tabId) {
                remaining.firstOrNull { it.isIncognito == target.isIncognito }?.id
                    ?: remaining.last().id
            } else {
                state.activeTabId
            }
            _uiState.update {
                it.copy(
                    tabs = remaining,
                    activeTabId = nextActiveId,
                    findInPage = if (state.activeTabId == tabId) FindInPageState() else it.findInPage
                )
            }
        }
        emitSnackbar(R.string.tab_closed)
    }

    fun closeAllTabs(incognitoOnly: Boolean) {
        val state = _uiState.value
        val toClose = state.tabs.filter { it.isIncognito == incognitoOnly }
        toClose.forEach { webViewManager.destroyTab(it.id, it.isIncognito) }
        val remaining = state.tabs.filterNot { it.isIncognito == incognitoOnly }
        if (remaining.isEmpty()) {
            val freshTab = BrowserTab(url = NEW_TAB_URL, isIncognito = false)
            _uiState.update {
                it.copy(
                    tabs = listOf(freshTab),
                    activeTabId = freshTab.id,
                    showIncognitoTabsInSwitcher = false,
                    activeOverlay = ActiveOverlay.None
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    tabs = remaining,
                    activeTabId = remaining.last().id,
                    showIncognitoTabsInSwitcher = remaining.last().isIncognito
                )
            }
        }
    }

    fun setOverlay(overlay: ActiveOverlay) {
        if (overlay == ActiveOverlay.Tabs) {
            captureActiveThumbnail()
        }
        _uiState.update { state ->
            state.copy(
                activeOverlay = overlay,
                showIncognitoTabsInSwitcher = if (overlay == ActiveOverlay.Tabs) {
                    state.activeTab?.isIncognito ?: false
                } else {
                    state.showIncognitoTabsInSwitcher
                }
            )
        }
    }

    fun setTabSwitcherIncognitoFilter(showIncognito: Boolean) {
        _uiState.update { it.copy(showIncognitoTabsInSwitcher = showIncognito) }
    }

    fun toggleDesktopMode() {
        val tab = _uiState.value.activeTab ?: return
        val newDesktop = !tab.isDesktopMode
        updateTab(tab.id) { it.copy(isDesktopMode = newDesktop) }
        if (!tab.isNewTab) {
            webViewManager.getWebView(tab.id)?.let { wv ->
                webViewManager.applyDynamicSettings(
                    tabId = tab.id,
                    webView = wv,
                    desktopMode = newDesktop,
                    javaScriptEnabled = _uiState.value.javaScriptEnabled,
                    isIncognito = tab.isIncognito
                )
                wv.reload()
            }
        }
    }

    fun toggleJavaScriptEnabled() {
        val next = !_uiState.value.javaScriptEnabled
        preferences.javaScriptEnabled = next
        _uiState.update { it.copy(javaScriptEnabled = next) }
        webViewManager.applyJavaScriptEnabledAll(next)
        val tab = _uiState.value.activeTab
        if (tab != null && !tab.isNewTab) {
            webViewManager.reload(tab.id)
        }
    }

    fun openFindInPage() {
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.None,
                findInPage = FindInPageState(isVisible = true)
            )
        }
    }

    fun updateFindQuery(query: String) {
        _uiState.update {
            it.copy(findInPage = it.findInPage.copy(query = query))
        }
        val tabId = _uiState.value.activeTabId
        webViewManager.findAllAsync(tabId, query)
    }

    fun findNext(forward: Boolean) {
        webViewManager.findNext(_uiState.value.activeTabId, forward)
    }

    fun closeFindInPage() {
        webViewManager.clearFindMatches(_uiState.value.activeTabId)
        _uiState.update { it.copy(findInPage = FindInPageState()) }
    }

    fun toggleBookmarkForCurrentTab() {
        val tab = _uiState.value.activeTab ?: return
        if (tab.isNewTab) return
        viewModelScope.launch {
            val saved = repository.toggleBookmark(tab.title, tab.url)
            emitSnackbar(if (saved) R.string.bookmark_saved else R.string.bookmark_removed)
        }
    }

    fun openBookmarkEditor(bookmark: BookmarkEntity? = null, initialTitle: String = "", initialUrl: String = "") {
        _uiState.update {
            it.copy(
                bookmarkEditor = BookmarkEditorState(
                    existing = bookmark,
                    initialTitle = bookmark?.title ?: initialTitle,
                    initialUrl = bookmark?.url ?: initialUrl
                )
            )
        }
    }

    fun dismissBookmarkEditor() {
        _uiState.update { it.copy(bookmarkEditor = null) }
    }

    fun saveBookmark(title: String, rawUrl: String) {
        val editor = _uiState.value.bookmarkEditor ?: return
        val normalized = UrlUtils.resolveInputToUrl(rawUrl, _uiState.value.searchEngine)
        if (normalized == NEW_TAB_URL) return
        viewModelScope.launch {
            repository.saveBookmark(
                title = title,
                url = normalized,
                existingId = editor.existing?.id ?: 0L
            )
            emitSnackbar(R.string.bookmark_saved)
        }
        _uiState.update { it.copy(bookmarkEditor = null) }
    }

    fun deleteBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch {
            repository.deleteBookmark(bookmark)
            emitSnackbar(R.string.bookmark_removed)
        }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch {
            repository.deleteHistoryItem(id)
        }
    }

    fun setShowClearHistoryDialog(show: Boolean) {
        _uiState.update { it.copy(showClearHistoryDialog = show) }
    }

    fun clearHistoryOnly() {
        viewModelScope.launch {
            repository.clearHistory()
            _uiState.update { it.copy(showClearHistoryDialog = false) }
            emitSnackbar(R.string.data_cleared)
        }
    }

    fun clearAllBrowsingData() {
        webViewManager.clearAllCacheAndCookies()
        viewModelScope.launch {
            repository.clearHistory()
            emitSnackbar(R.string.data_cleared)
        }
    }

    fun setShowSearchEngineDialog(show: Boolean) {
        _uiState.update { it.copy(showSearchEngineDialog = show) }
    }

    fun selectSearchEngine(engine: SearchEngine) {
        preferences.searchEngine = engine
        _uiState.update { it.copy(searchEngine = engine, showSearchEngineDialog = false) }
    }

    fun resolveSslWarning(proceed: Boolean) {
        val warning = _uiState.value.sslWarning ?: return
        webViewManager.resolveSslWarning(warning.tabId, proceed)
        _uiState.update { it.copy(sslWarning = null) }
    }

    fun notifyCopiedLink() {
        emitSnackbar(R.string.link_copied)
    }

    private fun captureActiveThumbnail() {
        val activeTab = _uiState.value.activeTab ?: return
        if (activeTab.isNewTab) return
        val bitmap = webViewManager.captureThumbnail(activeTab.id) ?: return
        updateTab(activeTab.id) { it.copy(thumbnail = bitmap) }
    }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _uiState.update { state ->
            state.copy(
                tabs = state.tabs.map { tab ->
                    if (tab.id == tabId) transform(tab) else tab
                }
            )
        }
    }

    private fun emitSnackbar(messageResId: Int) {
        _snackbarEvents.tryEmit(getApplication<Application>().getString(messageResId))
    }

    // region WebViewCallbacks
    override fun onPageStarted(tabId: String, url: String) {
        updateTab(tabId) {
            it.copy(url = url, isLoading = true, progress = 12, errorMessage = null)
        }
    }

    override fun onPageFinished(
        tabId: String,
        url: String,
        title: String,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        updateTab(tabId) {
            it.copy(
                url = url,
                title = title,
                isLoading = false,
                progress = 100,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
    }

    override fun onProgressChanged(tabId: String, progress: Int) {
        updateTab(tabId) {
            it.copy(progress = progress, isLoading = progress in 1..99)
        }
    }

    override fun onTitleChanged(tabId: String, title: String) {
        updateTab(tabId) { it.copy(title = title) }
    }

    override fun onFaviconReceived(tabId: String, icon: Bitmap?) {
        if (icon != null) {
            updateTab(tabId) { it.copy(favicon = icon) }
        }
    }

    override fun onPageError(tabId: String, errorDescription: String) {
        updateTab(tabId) {
            it.copy(isLoading = false, progress = 0, errorMessage = errorDescription)
        }
    }

    override fun onSslError(tabId: String, host: String, handler: SslErrorHandler) {
        _uiState.update {
            it.copy(sslWarning = SslWarningState(tabId = tabId, host = host))
        }
    }

    override fun onFindResult(tabId: String, activeMatchOrdinal: Int, numberOfMatches: Int) {
        if (tabId == _uiState.value.activeTabId) {
            _uiState.update {
                it.copy(
                    findInPage = it.findInPage.copy(
                        activeMatch = activeMatchOrdinal,
                        totalMatches = numberOfMatches
                    )
                )
            }
        }
    }

    override fun onOpenNewTabRequested(url: String, isIncognito: Boolean) {
        openNewTab(url = url, isIncognito = isIncognito)
    }

    override fun onDownloadRequested(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    override fun onExternalAppError(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
        _customVideoView.value = view
        _uiState.update { it.copy(isFullscreenVideo = true) }
    }

    override fun onHideCustomView() {
        _customVideoView.value = null
        _uiState.update { it.copy(isFullscreenVideo = false) }
    }

    override fun onHistoryVisit(url: String, title: String, isIncognito: Boolean) {
        if (!isIncognito) {
            viewModelScope.launch {
                repository.recordVisit(title, url)
            }
        }
    }
    // endregion

    override fun onCleared() {
        webViewManager.destroyAll()
        super.onCleared()
    }

    class Factory(
        private val application: Application,
        private val repository: BrowserRepository,
        private val preferences: BrowserPreferences
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BrowserViewModel(application, repository, preferences) as T
        }
    }
}
