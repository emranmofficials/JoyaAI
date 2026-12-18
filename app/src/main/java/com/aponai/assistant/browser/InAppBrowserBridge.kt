package com.aponai.assistant.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.google.gson.JsonObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class BrowserTabSummary(
    val id: String,
    val title: String,
    val url: String,
    val isStartPage: Boolean = true
)

data class BrowserPageState(
    val url: String = "",
    val title: String = "Joya Start",
    val isLoading: Boolean = false,
    val progress: Int = 100,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isStartPage: Boolean = true,
    val desktopMode: Boolean = false,
    val activeTabId: String = "tab-1",
    val tabs: List<BrowserTabSummary> = listOf(
        BrowserTabSummary(id = "tab-1", title = "Joya Start", url = "", isStartPage = true)
    ),
    val lastError: String? = null
)

/**
 * Shared state holder & multi-tab controller connecting both the user's Browser tab UI
 * and Joya AI's `in_app_browser` backend tool to live Android WebViews.
 */
class InAppBrowserBridge(
    context: Context,
    private val onRequestShowBrowserTab: () -> Unit = {}
) {
    private val appContext = context.applicationContext

    private val _pageState = MutableStateFlow(BrowserPageState())
    val pageState: StateFlow<BrowserPageState> = _pageState.asStateFlow()

    private val tabWebViews = linkedMapOf<String, WebView>()
    private var nextTabSeq = 2

    @Volatile
    private var pendingLoadSignal: CompletableDeferred<Unit>? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun obtainWebView(
        context: Context = appContext,
        tabId: String = _pageState.value.activeTabId
    ): WebView {
        tabWebViews[tabId]?.let { existing ->
            applyDesktopUserAgent(existing, _pageState.value.desktopMode)
            return existing
        }
        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(android.graphics.Color.parseColor("#04060B"))
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            applyDesktopUserAgent(this, _pageState.value.desktopMode)

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    val safeUrl = url?.takeIf { it.isNotBlank() && it != "about:blank" }
                    updateTabMetadata(
                        tabId = tabId,
                        url = safeUrl,
                        isStartPage = safeUrl == null
                    )
                    if (_pageState.value.activeTabId == tabId) {
                        _pageState.value = _pageState.value.copy(
                            url = safeUrl ?: _pageState.value.url,
                            isLoading = true,
                            isStartPage = safeUrl == null && _pageState.value.isStartPage,
                            lastError = null,
                            canGoBack = view?.canGoBack() == true,
                            canGoForward = view?.canGoForward() == true
                        )
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val resolvedUrl = url?.takeIf { it.isNotBlank() && it != "about:blank" }
                        ?: _pageState.value.url
                    val resolvedTitle = view?.title?.takeIf { it.isNotBlank() }
                        ?: resolvedUrl.ifBlank { "Joya Start" }
                    val onStart = resolvedUrl.isBlank()
                    updateTabMetadata(
                        tabId = tabId,
                        title = resolvedTitle,
                        url = resolvedUrl,
                        isStartPage = onStart
                    )
                    if (_pageState.value.activeTabId == tabId) {
                        _pageState.value = _pageState.value.copy(
                            url = resolvedUrl,
                            title = resolvedTitle,
                            isLoading = false,
                            progress = 100,
                            isStartPage = onStart,
                            canGoBack = view?.canGoBack() == true,
                            canGoForward = view?.canGoForward() == true
                        )
                    }
                    pendingLoadSignal?.complete(Unit)
                    pendingLoadSignal = null
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val scheme = request?.url?.scheme?.lowercase()
                    return scheme != "http" && scheme != "https"
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (_pageState.value.activeTabId == tabId) {
                        _pageState.value = _pageState.value.copy(progress = newProgress)
                    }
                }
            }
            tabWebViews[tabId] = this
        }
    }

    fun navigateByUser(rawInput: String) {
        val target = InAppBrowserPolicy.resolveTargetUrl(rawInput) ?: return
        val tabId = _pageState.value.activeTabId
        updateTabMetadata(tabId = tabId, url = target, isStartPage = false)
        _pageState.value = _pageState.value.copy(
            url = target,
            isLoading = true,
            isStartPage = false
        )
        obtainWebView(tabId = tabId).loadUrl(target)
    }

    fun goHomeStart() {
        val tabId = _pageState.value.activeTabId
        val hasRestorablePage = tabWebViews[tabId]?.url?.startsWith("http") == true
        updateTabMetadata(tabId = tabId, title = "Joya Start", url = "", isStartPage = true)
        _pageState.value = _pageState.value.copy(
            title = "Joya Start",
            url = "",
            isLoading = false,
            isStartPage = true,
            canGoForward = hasRestorablePage
        )
    }

    fun goBackByUser() {
        val tabId = _pageState.value.activeTabId
        if (_pageState.value.isStartPage) return
        val wv = tabWebViews[tabId]
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            goHomeStart()
        }
    }

    fun goForwardByUser() {
        val tabId = _pageState.value.activeTabId
        val wv = tabWebViews[tabId] ?: return
        if (_pageState.value.isStartPage) {
            val existingUrl = wv.url?.takeIf { it.startsWith("http") }
            if (existingUrl != null) {
                updateTabMetadata(
                    tabId = tabId,
                    title = wv.title ?: existingUrl,
                    url = existingUrl,
                    isStartPage = false
                )
                _pageState.value = _pageState.value.copy(
                    isStartPage = false,
                    url = existingUrl,
                    title = wv.title ?: existingUrl,
                    canGoBack = wv.canGoBack(),
                    canGoForward = wv.canGoForward()
                )
            }
            return
        }
        if (wv.canGoForward()) {
            wv.goForward()
        }
    }

    fun reloadOrStopByUser() {
        if (_pageState.value.isStartPage) return
        val wv = tabWebViews[_pageState.value.activeTabId] ?: return
        if (_pageState.value.isLoading) wv.stopLoading() else wv.reload()
    }

    fun setDesktopMode(enabled: Boolean) {
        val current = _pageState.value
        _pageState.value = current.copy(desktopMode = enabled)
        val wv = tabWebViews[current.activeTabId] ?: return
        applyDesktopUserAgent(wv, enabled)
        if (!current.isStartPage) {
            wv.reload()
        }
    }

    fun openNewTab(): String {
        val newId = "tab-${nextTabSeq++}"
        val summary = BrowserTabSummary(id = newId, title = "Joya Start", url = "", isStartPage = true)
        val updated = _pageState.value.tabs + summary
        _pageState.value = _pageState.value.copy(
            tabs = updated,
            activeTabId = newId,
            title = "Joya Start",
            url = "",
            isStartPage = true,
            isLoading = false,
            canGoBack = false,
            canGoForward = false
        )
        return newId
    }

    fun switchTab(tabId: String) {
        val target = _pageState.value.tabs.firstOrNull { it.id == tabId } ?: return
        val wv = tabWebViews[tabId]
        _pageState.value = _pageState.value.copy(
            activeTabId = target.id,
            title = target.title,
            url = target.url,
            isStartPage = target.isStartPage,
            isLoading = false,
            canGoBack = wv?.canGoBack() == true,
            canGoForward = wv?.canGoForward() == true
        )
    }

    fun closeTab(tabId: String) {
        val currentTabs = _pageState.value.tabs
        if (currentTabs.size <= 1) {
            goHomeStart()
            return
        }
        val idx = currentTabs.indexOfFirst { it.id == tabId }
        if (idx < 0) return

        tabWebViews.remove(tabId)?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        }

        val remaining = currentTabs.filterNot { it.id == tabId }
        val nextActive = if (_pageState.value.activeTabId == tabId) {
            remaining.getOrElse(idx.coerceAtMost(remaining.lastIndex)) { remaining.first() }
        } else {
            remaining.firstOrNull { it.id == _pageState.value.activeTabId } ?: remaining.first()
        }
        val nextWv = tabWebViews[nextActive.id]
        _pageState.value = _pageState.value.copy(
            tabs = remaining,
            activeTabId = nextActive.id,
            title = nextActive.title,
            url = nextActive.url,
            isStartPage = nextActive.isStartPage,
            isLoading = false,
            canGoBack = nextWv?.canGoBack() == true,
            canGoForward = nextWv?.canGoForward() == true
        )
    }

    suspend fun extractCurrentPageExcerpt(): Triple<String, String, String> = withContext(Dispatchers.Main) {
        val state = _pageState.value
        if (state.isStartPage || state.url.isBlank()) {
            return@withContext Triple("Joya Start", "", "")
        }
        val wv = obtainWebView(tabId = state.activeTabId)
        val raw = suspendCancellableCoroutine<String?> { cont ->
            wv.evaluateJavascript(
                "(function(){return (document.body && document.body.innerText ? document.body.innerText : '').slice(0, 4000);})();"
            ) { result ->
                if (cont.isActive) cont.resume(result)
            }
        }
        val excerpt = InAppBrowserPolicy.cleanWebExcerpt(raw)
        Triple(state.title, state.url, excerpt)
    }

    /**
     * Executes an `in_app_browser` backend command requested by Joya AI (`ToolDispatcher`),
     * optionally bringing the Browser tab into view, and returns page title, URL, and text excerpt.
     */
    suspend fun executeAiCommand(
        action: String,
        urlOrQuery: String?,
        showUi: Boolean = true
    ): JsonObject {
        val normalizedAction = InAppBrowserPolicy.normalizeAction(action)
            ?: return errorJson("invalid_arguments", "Unsupported browser action '$action'.")

        if (showUi) {
            onRequestShowBrowserTab()
        }

        val tabId = _pageState.value.activeTabId
        return when (normalizedAction) {
            "open", "search" -> {
                val forceSearch = normalizedAction == "search"
                val targetUrl = InAppBrowserPolicy.resolveTargetUrl(urlOrQuery, forceSearch = forceSearch)
                    ?: return errorJson(
                        "invalid_url",
                        "Provide a valid http/https URL or search query for '$normalizedAction'."
                    )
                val waitSignal = CompletableDeferred<Unit>()
                withContext(Dispatchers.Main) {
                    pendingLoadSignal?.cancel()
                    pendingLoadSignal = waitSignal
                    val wv = obtainWebView(tabId = tabId)
                    updateTabMetadata(tabId = tabId, url = targetUrl, isStartPage = false)
                    _pageState.value = _pageState.value.copy(
                        url = targetUrl,
                        isLoading = true,
                        isStartPage = false
                    )
                    wv.loadUrl(targetUrl)
                }
                withTimeoutOrNull(InAppBrowserPolicy.PAGE_LOAD_WAIT_MS) {
                    waitSignal.await()
                }
                val (title, url, excerpt) = extractCurrentPageExcerpt()
                successJson(
                    action = normalizedAction,
                    title = title,
                    url = url,
                    excerpt = excerpt
                )
            }
            "read_page" -> {
                val (title, url, excerpt) = extractCurrentPageExcerpt()
                successJson(
                    action = "read_page",
                    title = title,
                    url = url,
                    excerpt = excerpt
                )
            }
            "back" -> {
                var movedBack = false
                val waitSignal = CompletableDeferred<Unit>()
                withContext(Dispatchers.Main) {
                    val wv = obtainWebView(tabId = tabId)
                    if (wv.canGoBack()) {
                        movedBack = true
                        pendingLoadSignal?.cancel()
                        pendingLoadSignal = waitSignal
                        wv.goBack()
                    }
                }
                if (!movedBack) {
                    return errorJson("cannot_go_back", "No previous page in Joya's browser history.")
                }
                withTimeoutOrNull(4_000L) { waitSignal.await() }
                val (title, url, excerpt) = extractCurrentPageExcerpt()
                successJson("back", title, url, excerpt)
            }
            "reload" -> {
                val waitSignal = CompletableDeferred<Unit>()
                withContext(Dispatchers.Main) {
                    pendingLoadSignal?.cancel()
                    pendingLoadSignal = waitSignal
                    obtainWebView(tabId = tabId).reload()
                }
                withTimeoutOrNull(InAppBrowserPolicy.PAGE_LOAD_WAIT_MS) { waitSignal.await() }
                val (title, url, excerpt) = extractCurrentPageExcerpt()
                successJson("reload", title, url, excerpt)
            }
            "scroll_down", "scroll_up" -> {
                withContext(Dispatchers.Main) {
                    val wv = obtainWebView(tabId = tabId)
                    val deltaY = if (normalizedAction == "scroll_down") 700 else -700
                    wv.scrollBy(0, deltaY)
                }
                val (title, url, excerpt) = extractCurrentPageExcerpt()
                successJson(normalizedAction, title, url, excerpt)
            }
            else -> errorJson("unsupported_action", "Action '$normalizedAction' is not supported.")
        }
    }

    fun release() {
        tabWebViews.values.forEach { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        }
        tabWebViews.clear()
        pendingLoadSignal?.cancel()
        pendingLoadSignal = null
    }

    private fun applyDesktopUserAgent(wv: WebView, desktop: Boolean) {
        val currentUa = wv.settings.userAgentString
        val desiredUa = if (desktop) InAppBrowserPolicy.DESKTOP_USER_AGENT else null
        if (currentUa != desiredUa) {
            wv.settings.userAgentString = desiredUa
            wv.settings.useWideViewPort = true
            wv.settings.loadWithOverviewMode = true
        }
    }

    private fun updateTabMetadata(
        tabId: String,
        title: String? = null,
        url: String? = null,
        isStartPage: Boolean? = null
    ) {
        val updatedTabs = _pageState.value.tabs.map { tab ->
            if (tab.id == tabId) {
                tab.copy(
                    title = title ?: tab.title,
                    url = url ?: tab.url,
                    isStartPage = isStartPage ?: tab.isStartPage
                )
            } else {
                tab
            }
        }
        _pageState.value = _pageState.value.copy(tabs = updatedTabs)
    }

    private fun successJson(
        action: String,
        title: String,
        url: String,
        excerpt: String
    ): JsonObject = JsonObject().apply {
        addProperty("ok", true)
        addProperty("action", action)
        addProperty("title", title)
        addProperty("url", url)
        addProperty("excerpt", excerpt.ifBlank { "(Page loaded with no readable body text.)" })
    }

    private fun errorJson(code: String, hint: String): JsonObject = JsonObject().apply {
        addProperty("ok", false)
        addProperty("error", code)
        addProperty("hint", hint)
    }
}
