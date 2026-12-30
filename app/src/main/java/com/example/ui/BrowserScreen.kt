package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.browser.ActiveOverlay
import com.example.browser.BrowserViewModel
import com.example.ui.components.BookmarkEditorDialog
import com.example.ui.components.BookmarksOverlay
import com.example.ui.components.BrowserBottomToolbar
import com.example.ui.components.BrowserMenuSheet
import com.example.ui.components.ClearHistoryConfirmDialog
import com.example.ui.components.FindInPageBar
import com.example.ui.components.HistoryOverlay
import com.example.ui.components.NewTabPage
import com.example.ui.components.OmniboxTopBar
import com.example.ui.components.SearchEngineDialog
import com.example.ui.components.SslWarningDialog
import com.example.ui.components.TabSwitcherOverlay
import com.example.ui.theme.BrisaTheme

@Composable
fun BrowserScreen(viewModel: BrowserViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val customVideoView by viewModel.customVideoView.collectAsStateWithLifecycle()

    val activeTab = uiState.activeTab ?: return
    val isIncognito = activeTab.isIncognito
    val isDark = isSystemInDarkTheme() || isIncognito
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    val isBookmarked = remember(bookmarks, activeTab.url) {
        !activeTab.isNewTab && bookmarks.any { it.url == activeTab.url }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    BackHandler(
        enabled = uiState.isFullscreenVideo ||
            uiState.isOmniboxFocused ||
            uiState.findInPage.isVisible ||
            uiState.activeOverlay != ActiveOverlay.None ||
            !activeTab.isNewTab
    ) {
        viewModel.goBack()
    }

    BrisaTheme(darkTheme = isSystemInDarkTheme(), isIncognito = isIncognito) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = {
                    SnackbarHost(hostState = snackbarHostState)
                },
                topBar = {
                    Column(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surface)
                            .windowInsetsPadding(WindowInsets.statusBars)
                    ) {
                        if (uiState.findInPage.isVisible) {
                            FindInPageBar(
                                state = uiState.findInPage,
                                onQueryChange = viewModel::updateFindQuery,
                                onPrev = { viewModel.findNext(false) },
                                onNext = { viewModel.findNext(true) },
                                onClose = viewModel::closeFindInPage
                            )
                        } else {
                            OmniboxTopBar(
                                tab = activeTab,
                                isFocused = uiState.isOmniboxFocused,
                                query = uiState.omniboxQuery,
                                isBookmarked = isBookmarked,
                                suggestions = uiState.suggestions,
                                darkTheme = isDark,
                                onFocusClick = { viewModel.onOmniboxFocusChanged(true) },
                                onDismissFocus = {
                                    focusManager.clearFocus()
                                    viewModel.onOmniboxFocusChanged(false)
                                },
                                onQueryChange = viewModel::onOmniboxQueryChanged,
                                onSubmit = { raw ->
                                    focusManager.clearFocus()
                                    viewModel.submitOmnibox(raw)
                                },
                                onReloadOrStop = viewModel::reloadOrStop,
                                onToggleBookmark = viewModel::toggleBookmarkForCurrentTab,
                                onSuggestionClick = { suggestion ->
                                    focusManager.clearFocus()
                                    viewModel.navigateActiveTab(suggestion.url)
                                }
                            )
                        }
                    }
                },
                bottomBar = {
                    if (!uiState.isOmniboxFocused) {
                        BrowserBottomToolbar(
                            canGoBack = !activeTab.isNewTab,
                            canGoForward = activeTab.canGoForward,
                            tabCount = uiState.tabs.size,
                            onBack = { viewModel.goBack() },
                            onForward = viewModel::goForward,
                            onHome = viewModel::goHome,
                            onOpenTabs = { viewModel.setOverlay(ActiveOverlay.Tabs) },
                            onOpenMenu = { viewModel.setOverlay(ActiveOverlay.Menu) }
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (activeTab.isNewTab) {
                        NewTabPage(
                            isIncognito = activeTab.isIncognito,
                            searchEngine = uiState.searchEngine,
                            bookmarks = bookmarks,
                            recentHistory = history,
                            onSearchClick = { viewModel.onOmniboxFocusChanged(true) },
                            onOpenUrl = viewModel::navigateActiveTab,
                            onAddShortcutClick = { viewModel.openBookmarkEditor() },
                            onOpenHistoryClick = { viewModel.setOverlay(ActiveOverlay.History) },
                            onOpenBookmarksClick = { viewModel.setOverlay(ActiveOverlay.Bookmarks) }
                        )
                    } else {
                        // Real persistent per-tab WebView hosted in a FrameLayout container
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx -> FrameLayout(ctx) },
                            update = { container ->
                                val webView = viewModel.webViewManager.getOrCreateWebView(
                                    tabId = activeTab.id,
                                    isIncognito = activeTab.isIncognito,
                                    desktopMode = activeTab.isDesktopMode,
                                    javaScriptEnabled = uiState.javaScriptEnabled
                                )
                                val currentChild = if (container.childCount > 0) container.getChildAt(0) else null
                                if (currentChild !== webView) {
                                    container.removeAllViews()
                                    (webView.parent as? ViewGroup)?.removeView(webView)
                                    container.addView(
                                        webView,
                                        FrameLayout.LayoutParams(
                                            FrameLayout.LayoutParams.MATCH_PARENT,
                                            FrameLayout.LayoutParams.MATCH_PARENT
                                        )
                                    )
                                }
                            }
                        )

                        // Load error state overlay
                        if (activeTab.errorMessage != null) {
                            PageErrorOverlay(
                                description = activeTab.errorMessage,
                                onRetry = viewModel::reloadOrStop
                            )
                        }
                    }

                    // Dim scrim when omnibox is focused so tapping outside cancels cleanly
                    if (uiState.isOmniboxFocused) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.28f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    focusManager.clearFocus()
                                    viewModel.onOmniboxFocusChanged(false)
                                }
                        )
                    }
                }
            }

            // Tab Switcher Overlay
            AnimatedVisibility(
                visible = uiState.activeOverlay == ActiveOverlay.Tabs,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 12 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 12 })
            ) {
                TabSwitcherOverlay(
                    tabs = uiState.tabs,
                    activeTabId = uiState.activeTabId,
                    showIncognito = uiState.showIncognitoTabsInSwitcher,
                    onFilterChange = viewModel::setTabSwitcherIncognitoFilter,
                    onSelectTab = viewModel::selectTab,
                    onCloseTab = viewModel::closeTab,
                    onNewTab = { incognito -> viewModel.openNewTab(isIncognito = incognito) },
                    onCloseAll = viewModel::closeAllTabs,
                    onDismiss = { viewModel.setOverlay(ActiveOverlay.None) }
                )
            }

            // Bookmarks Overlay
            AnimatedVisibility(
                visible = uiState.activeOverlay == ActiveOverlay.Bookmarks,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 10 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 10 })
            ) {
                BookmarksOverlay(
                    bookmarks = bookmarks,
                    onOpenUrl = viewModel::navigateActiveTab,
                    onOpenInNewTab = { url -> viewModel.openNewTab(url = url, isIncognito = isIncognito) },
                    onAddBookmark = {
                        viewModel.openBookmarkEditor(
                            initialTitle = if (!activeTab.isNewTab) activeTab.title else "",
                            initialUrl = if (!activeTab.isNewTab) activeTab.url else ""
                        )
                    },
                    onEditBookmark = { bm -> viewModel.openBookmarkEditor(bookmark = bm) },
                    onDeleteBookmark = viewModel::deleteBookmark,
                    onDismiss = { viewModel.setOverlay(ActiveOverlay.None) }
                )
            }

            // History Overlay
            AnimatedVisibility(
                visible = uiState.activeOverlay == ActiveOverlay.History,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 10 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 10 })
            ) {
                HistoryOverlay(
                    history = history,
                    onOpenUrl = viewModel::navigateActiveTab,
                    onDeleteItem = viewModel::deleteHistoryItem,
                    onClearAllRequest = { viewModel.setShowClearHistoryDialog(true) },
                    onDismiss = { viewModel.setOverlay(ActiveOverlay.None) }
                )
            }

            // Fullscreen HTML5 Video Container
            customVideoView?.let { videoView ->
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            (videoView.parent as? ViewGroup)?.removeView(videoView)
                            addView(
                                videoView,
                                FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                    FrameLayout.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                    }
                )
            }

            // Bottom Sheet Menu
            if (uiState.activeOverlay == ActiveOverlay.Menu) {
                BrowserMenuSheet(
                    activeTab = activeTab,
                    isBookmarked = isBookmarked,
                    searchEngine = uiState.searchEngine,
                    javaScriptEnabled = uiState.javaScriptEnabled,
                    onNewTab = { viewModel.openNewTab(isIncognito = false) },
                    onNewIncognitoTab = { viewModel.openNewTab(isIncognito = true) },
                    onOpenBookmarks = { viewModel.setOverlay(ActiveOverlay.Bookmarks) },
                    onOpenHistory = { viewModel.setOverlay(ActiveOverlay.History) },
                    onToggleBookmark = {
                        viewModel.setOverlay(ActiveOverlay.None)
                        viewModel.toggleBookmarkForCurrentTab()
                    },
                    onFindInPage = viewModel::openFindInPage,
                    onToggleDesktopMode = {
                        viewModel.setOverlay(ActiveOverlay.None)
                        viewModel.toggleDesktopMode()
                    },
                    onToggleJavaScript = viewModel::toggleJavaScriptEnabled,
                    onShare = {
                        viewModel.setOverlay(ActiveOverlay.None)
                        shareUrl(context, activeTab.url, activeTab.title)
                    },
                    onCopyLink = {
                        viewModel.setOverlay(ActiveOverlay.None)
                        copyToClipboard(context, activeTab.url)
                        viewModel.notifyCopiedLink()
                    },
                    onOpenSearchEnginePicker = {
                        viewModel.setOverlay(ActiveOverlay.None)
                        viewModel.setShowSearchEngineDialog(true)
                    },
                    onClearBrowsingData = {
                        viewModel.setOverlay(ActiveOverlay.None)
                        viewModel.clearAllBrowsingData()
                    },
                    onDismiss = { viewModel.setOverlay(ActiveOverlay.None) }
                )
            }

            // Dialogs
            uiState.bookmarkEditor?.let { editorState ->
                BookmarkEditorDialog(
                    state = editorState,
                    onSave = viewModel::saveBookmark,
                    onDismiss = viewModel::dismissBookmarkEditor
                )
            }

            if (uiState.showSearchEngineDialog) {
                SearchEngineDialog(
                    selected = uiState.searchEngine,
                    onSelect = viewModel::selectSearchEngine,
                    onDismiss = { viewModel.setShowSearchEngineDialog(false) }
                )
            }

            if (uiState.showClearHistoryDialog) {
                ClearHistoryConfirmDialog(
                    onConfirm = viewModel::clearHistoryOnly,
                    onDismiss = { viewModel.setShowClearHistoryDialog(false) }
                )
            }

            uiState.sslWarning?.let { warning ->
                SslWarningDialog(
                    warning = warning,
                    onGoBack = { viewModel.resolveSslWarning(proceed = false) },
                    onProceed = { viewModel.resolveSslWarning(proceed = true) }
                )
            }
        }
    }
}

@Composable
private fun PageErrorOverlay(
    description: String,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.WifiOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.load_error_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = description.ifBlank { stringResource(R.string.load_error_body) },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier.testTag("error_retry_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.retry))
        }
    }
}

private fun shareUrl(context: Context, url: String, title: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, url)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_link)))
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("URL", text))
}
