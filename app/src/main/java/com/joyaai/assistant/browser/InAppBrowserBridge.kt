package com.joyaai.assistant.browser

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

data class BrowserPageState(
    val url: String = "https://www.google.com",
    val title: String = "Google",
    val isLoading: Boolean = false,
    val progress: Int = 100,
    val canGoBack: Boolean = false,
    val lastError: String? = null
)

/**
 * Shared state holder & controller connecting both the user's Browser tab UI
 * and Joya AI's `in_app_browser` backend tool to the same live Android WebView.
 */
class InAppBrowserBridge(
    context: Context,
    private val onRequestShowBrowserTab: () -> Unit = {}
) {
    private val appContext = context.applicationContext

    private val _pageState = MutableStateFlow(BrowserPageState())
    val pageState: StateFlow<BrowserPageState> = _pageState.asStateFlow()

    @Volatile
    private var webView: WebView? = null

    @Volatile
    private var pendingLoadSignal: CompletableDeferred<Unit>? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun obtainWebView(context: Context = appContext): WebView {
        webView?.let { return it }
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
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    _pageState.value = _pageState.value.copy(
                        url = url?.takeIf { it.isNotBlank() } ?: _pageState.value.url,
                        isLoading = true,
                        lastError = null,
                        canGoBack = view?.canGoBack() == true
                    )
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val resolvedUrl = url?.takeIf { it.isNotBlank() } ?: _pageState.value.url
                    val resolvedTitle = view?.title?.takeIf { it.isNotBlank() } ?: resolvedUrl
                    _pageState.value = _pageState.value.copy(
                        url = resolvedUrl,
                        title = resolvedTitle,
                        isLoading = false,
                        progress = 100,
                        canGoBack = view?.canGoBack() == true
                    )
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
                    _pageState.value = _pageState.value.copy(progress = newProgress)
                }
            }
            loadUrl(_pageState.value.url)
            webView = this
        }
    }

    fun navigateByUser(rawInput: String) {
        val target = InAppBrowserPolicy.resolveTargetUrl(rawInput) ?: return
        _pageState.value = _pageState.value.copy(url = target, isLoading = true)
        obtainWebView().loadUrl(target)
    }

    fun goBackByUser() {
        val wv = webView ?: return
        if (wv.canGoBack()) wv.goBack()
    }

    fun reloadOrStopByUser() {
        val wv = webView ?: return
        if (_pageState.value.isLoading) wv.stopLoading() else wv.reload()
    }

    suspend fun extractCurrentPageExcerpt(): Triple<String, String, String> = withContext(Dispatchers.Main) {
        val wv = obtainWebView()
        val raw = suspendCancellableCoroutine<String?> { cont ->
            wv.evaluateJavascript(
                "(function(){return (document.body && document.body.innerText ? document.body.innerText : '').slice(0, 4000);})();"
            ) { result ->
                if (cont.isActive) cont.resume(result)
            }
        }
        val state = _pageState.value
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
                    val wv = obtainWebView()
                    _pageState.value = _pageState.value.copy(url = targetUrl, isLoading = true)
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
                    val wv = obtainWebView()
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
                    obtainWebView().reload()
                }
                withTimeoutOrNull(InAppBrowserPolicy.PAGE_LOAD_WAIT_MS) { waitSignal.await() }
                val (title, url, excerpt) = extractCurrentPageExcerpt()
                successJson("reload", title, url, excerpt)
            }
            "scroll_down", "scroll_up" -> {
                withContext(Dispatchers.Main) {
                    val wv = obtainWebView()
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
        webView?.let { wv ->
            wv.stopLoading()
            wv.destroy()
        }
        webView = null
        pendingLoadSignal?.cancel()
        pendingLoadSignal = null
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
