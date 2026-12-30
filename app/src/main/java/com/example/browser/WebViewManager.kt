package com.example.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Environment
import android.view.View
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.http.SslError
import android.widget.FrameLayout
import com.example.R

interface WebViewCallbacks {
    fun onPageStarted(tabId: String, url: String)
    fun onPageFinished(tabId: String, url: String, title: String, canGoBack: Boolean, canGoForward: Boolean)
    fun onProgressChanged(tabId: String, progress: Int)
    fun onTitleChanged(tabId: String, title: String)
    fun onFaviconReceived(tabId: String, icon: Bitmap?)
    fun onPageError(tabId: String, errorDescription: String)
    fun onSslError(tabId: String, host: String, handler: SslErrorHandler)
    fun onFindResult(tabId: String, activeMatchOrdinal: Int, numberOfMatches: Int)
    fun onOpenNewTabRequested(url: String, isIncognito: Boolean)
    fun onDownloadRequested(message: String)
    fun onExternalAppError(message: String)
    fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback)
    fun onHideCustomView()
    fun onHistoryVisit(url: String, title: String, isIncognito: Boolean)
}

class WebViewManager(
    private val appContext: Context,
    private val callbacks: WebViewCallbacks
) {
    private val webViews = mutableMapOf<String, WebView>()
    private val mobileUserAgents = mutableMapOf<String, String>()
    private val pendingSslHandlers = mutableMapOf<String, SslErrorHandler>()
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    fun getOrCreateWebView(
        tabId: String,
        isIncognito: Boolean,
        desktopMode: Boolean,
        javaScriptEnabled: Boolean
    ): WebView {
        webViews[tabId]?.let { existing ->
            applyDynamicSettings(tabId, existing, desktopMode, javaScriptEnabled, isIncognito)
            return existing
        }
        val webView = createConfiguredWebView(tabId, isIncognito, desktopMode, javaScriptEnabled)
        webViews[tabId] = webView
        return webView
    }

    fun getWebView(tabId: String): WebView? = webViews[tabId]

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(
        tabId: String,
        isIncognito: Boolean,
        desktopMode: Boolean,
        javaScriptEnabled: Boolean
    ): WebView {
        val webView = WebView(appContext)
        webView.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )

        val settings = webView.settings
        mobileUserAgents[tabId] = settings.userAgentString
        settings.javaScriptEnabled = javaScriptEnabled
        settings.domStorageEnabled = !isIncognito
        settings.databaseEnabled = !isIncognito
        settings.loadsImagesAutomatically = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.setSupportZoom(true)
        settings.mediaPlaybackRequiresUserGesture = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.setSupportMultipleWindows(false)

        if (isIncognito) {
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
        } else {
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        }

        if (desktopMode) {
            settings.userAgentString = DESKTOP_USER_AGENT
        }

        webView.setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
            if (isDoneCounting) {
                callbacks.onFindResult(
                    tabId = tabId,
                    activeMatchOrdinal = if (numberOfMatches > 0) activeMatchOrdinal + 1 else 0,
                    numberOfMatches = numberOfMatches
                )
            }
        }

        webView.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            try {
                val request = DownloadManager.Request(Uri.parse(url))
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                request.setMimeType(mimetype)
                request.addRequestHeader("User-Agent", userAgent)
                request.setTitle(fileName)
                request.setDescription(appContext.getString(R.string.download_started))
                request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.enqueue(request)
                callbacks.onDownloadRequested(appContext.getString(R.string.download_started))
            } catch (_: Exception) {
                callbacks.onDownloadRequested(appContext.getString(R.string.download_failed))
            }
        })

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                callbacks.onProgressChanged(tabId, newProgress)
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val safeTitle = title?.trim().orEmpty()
                if (safeTitle.isNotEmpty() && !safeTitle.startsWith("about:")) {
                    callbacks.onTitleChanged(tabId, safeTitle)
                }
            }

            override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                callbacks.onFaviconReceived(tabId, icon)
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view != null && callback != null) {
                    customViewCallback = callback
                    callbacks.onShowCustomView(view, callback)
                }
            }

            override fun onHideCustomView() {
                customViewCallback = null
                callbacks.onHideCustomView()
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()
                return if (scheme == "http" || scheme == "https" || scheme == "about" || scheme == "file") {
                    false
                } else {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        appContext.startActivity(intent)
                    } catch (_: Exception) {
                        callbacks.onExternalAppError(
                            appContext.getString(R.string.open_external_app_failed)
                        )
                    }
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                val safeUrl = url.orEmpty()
                if (safeUrl.isNotBlank() && !safeUrl.startsWith("about:")) {
                    callbacks.onPageStarted(tabId, safeUrl)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                val safeUrl = url.orEmpty()
                if (safeUrl.isBlank() || safeUrl == "about:blank") return
                val safeTitle = view?.title?.trim().orEmpty().ifBlank { UrlUtils.displayHost(safeUrl) }
                callbacks.onPageFinished(
                    tabId = tabId,
                    url = safeUrl,
                    title = safeTitle,
                    canGoBack = view?.canGoBack() ?: false,
                    canGoForward = view?.canGoForward() ?: false
                )
                callbacks.onHistoryVisit(safeUrl, safeTitle, isIncognito)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    val desc = error?.description?.toString()?.takeIf { it.isNotBlank() }
                        ?: appContext.getString(R.string.load_error_body)
                    callbacks.onPageError(tabId, desc)
                }
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                if (handler == null) return
                val host = error?.url?.let { UrlUtils.displayHost(it) }.orEmpty()
                pendingSslHandlers[tabId]?.cancel()
                pendingSslHandlers[tabId] = handler
                callbacks.onSslError(tabId, host, handler)
            }
        }

        return webView
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun applyDynamicSettings(
        tabId: String,
        webView: WebView,
        desktopMode: Boolean,
        javaScriptEnabled: Boolean,
        isIncognito: Boolean
    ) {
        val settings = webView.settings
        settings.javaScriptEnabled = javaScriptEnabled
        val targetUa = if (desktopMode) {
            DESKTOP_USER_AGENT
        } else {
            mobileUserAgents[tabId] ?: settings.userAgentString
        }
        if (settings.userAgentString != targetUa) {
            settings.userAgentString = targetUa
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
        }
        if (isIncognito) {
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
        }
    }

    fun applyJavaScriptEnabledAll(enabled: Boolean) {
        webViews.values.forEach { webView ->
            webView.settings.javaScriptEnabled = enabled
        }
    }

    fun loadUrl(
        tabId: String,
        url: String,
        isIncognito: Boolean,
        desktopMode: Boolean,
        javaScriptEnabled: Boolean
    ) {
        val webView = getOrCreateWebView(tabId, isIncognito, desktopMode, javaScriptEnabled)
        webView.loadUrl(url)
    }

    fun goBack(tabId: String): Boolean {
        val webView = webViews[tabId] ?: return false
        return if (webView.canGoBack()) {
            webView.goBack()
            true
        } else {
            false
        }
    }

    fun goForward(tabId: String): Boolean {
        val webView = webViews[tabId] ?: return false
        return if (webView.canGoForward()) {
            webView.goForward()
            true
        } else {
            false
        }
    }

    fun reload(tabId: String) {
        webViews[tabId]?.reload()
    }

    fun stopLoading(tabId: String) {
        webViews[tabId]?.stopLoading()
    }

    fun findAllAsync(tabId: String, query: String) {
        val webView = webViews[tabId] ?: return
        if (query.isBlank()) {
            webView.clearMatches()
            callbacks.onFindResult(tabId, 0, 0)
        } else {
            webView.findAllAsync(query)
        }
    }

    fun findNext(tabId: String, forward: Boolean) {
        webViews[tabId]?.findNext(forward)
    }

    fun clearFindMatches(tabId: String) {
        webViews[tabId]?.clearMatches()
    }

    fun resolveSslWarning(tabId: String, proceed: Boolean) {
        val handler = pendingSslHandlers.remove(tabId) ?: return
        if (proceed) handler.proceed() else handler.cancel()
    }

    fun hideCustomVideoView() {
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
    }

    fun captureThumbnail(tabId: String): Bitmap? {
        val webView = webViews[tabId] ?: return null
        if (webView.width <= 0 || webView.height <= 0) return null
        return try {
            val targetWidth = 360
            val scale = targetWidth.toFloat() / webView.width.toFloat()
            val targetHeight = (webView.height * scale).toInt().coerceIn(220, 640)
            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.RGB_565)
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            canvas.translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat())
            webView.draw(canvas)
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    fun destroyTab(tabId: String, isIncognito: Boolean) {
        pendingSslHandlers.remove(tabId)?.cancel()
        val webView = webViews.remove(tabId) ?: return
        mobileUserAgents.remove(tabId)
        try {
            (webView.parent as? android.view.ViewGroup)?.removeView(webView)
            webView.stopLoading()
            if (isIncognito) {
                webView.clearHistory()
                webView.clearCache(true)
                webView.clearFormData()
            }
            webView.destroy()
        } catch (_: Exception) {
            // Safe cleanup
        }
    }

    fun clearAllCacheAndCookies() {
        webViews.values.forEach { webView ->
            webView.clearCache(true)
            webView.clearFormData()
        }
        try {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        } catch (_: Exception) {
            // Ignore on older environments
        }
    }

    fun destroyAll() {
        val ids = webViews.keys.toList()
        ids.forEach { destroyTab(it, isIncognito = false) }
        pendingSslHandlers.values.forEach { it.cancel() }
        pendingSslHandlers.clear()
        customViewCallback = null
    }

    companion object {
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
