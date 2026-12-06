package com.repostzap.core.session.engine

import android.webkit.WebView
import com.repostzap.core.session.host.SessionWebViewHost
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

interface WebViewScriptBridge {
    val isAttached: Boolean
    fun attach(webView: WebView)
    fun detach()
    /**
     * Loads [url] and waits (bounded) for the page to finish. A failure result means the page is not
     * usable: the load could not start, the renderer died, or it did not finish in time
     * ([WebViewPageLoadTimeoutException]).
     */
    suspend fun navigateTo(url: String): Result<Unit>
    suspend fun currentUrl(): String?
    suspend fun evaluateJsonString(script: String): Result<String>

    /**
     * Number of times the WebView renderer has died. A caller that reads it before and after an
     * action knows whether the page was lost in between. Defaults to 0 for bridges without a real WebView.
     */
    val renderProcessGoneCount: Int
        get() = 0

    /**
     * Number of TikTok HTTP 403/429 rate-limit responses seen. Callers read this before and after
     * an action so throttling is detected even when the page body has no text banner.
     */
    val httpRateLimitCount: Int
        get() = 0
}

/** Thrown inside the bridge (and turned into a failed [Result]) when the renderer dies mid-call. */
class WebViewRenderGoneException : Exception("WebView render process is gone")

/** [WebViewScriptBridge.navigateTo] failed because the page did not finish loading in time. */
class WebViewPageLoadTimeoutException : Exception("WebView page did not finish loading in time")

/** [WebViewScriptBridge.evaluateJsonString] gave up because the page never called back in time. */
class WebViewScriptTimeoutException : Exception("WebView script did not return in time")

@Singleton
class AndroidWebViewScriptBridge @Inject constructor(
    private val sessionWebViewHost: SessionWebViewHost,
    private val json: Json,
) : WebViewScriptBridge {

    @Volatile
    private var explicitWebViewRef: WeakReference<WebView>? = null

    override val isAttached: Boolean
        get() = explicitWebViewRef?.get() != null || sessionWebViewHost.isReady

    override val renderProcessGoneCount: Int
        get() = sessionWebViewHost.renderProcessGoneCount

    override val httpRateLimitCount: Int
        get() = sessionWebViewHost.httpRateLimitCount

    override fun attach(webView: WebView) {
        explicitWebViewRef = WeakReference(webView)
    }

    override fun detach() {
        explicitWebViewRef?.clear()
        explicitWebViewRef = null
    }

    override suspend fun navigateTo(url: String): Result<Unit> =
        withContext(Dispatchers.Main.immediate) {
            try {
                failIfRenderGone {
                    val view = resolveWebView()
                    // Wait for the page to finish loading (bounded) instead of relying only on fixed sleeps.
                    val finished = async(start = CoroutineStart.UNDISPATCHED) {
                        withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MS) { sessionWebViewHost.pageFinished.first() }
                    }
                    val result = runCatching {
                        view.loadUrl(url)
                    }.onFailure { if (it is CancellationException) throw it }
                    if (result.isFailure) {
                        finished.cancel()
                        result
                    } else if (finished.await() == null) {
                        // No page-finished event within the limit. Reporting success here would let the
                        // engine read a half-loaded (or still previous) page and act on it, so it is a failure.
                        // Stop the load so the stalled page cannot keep changing under the next step.
                        runCatching { view.stopLoading() }
                        Result.failure<Unit>(WebViewPageLoadTimeoutException())
                    } else {
                        result
                    }
                }
            } catch (e: WebViewRenderGoneException) {
                Result.failure(e)
            }
        }

    override suspend fun currentUrl(): String? = withContext(Dispatchers.Main.immediate) {
        resolveWebView().url
    }

    override suspend fun evaluateJsonString(script: String): Result<String> =
        withContext(Dispatchers.Main.immediate) {
            try {
                // Two failure modes must both give up instead of hanging: the renderer dying
                // (guarded by failIfRenderGone) and a frozen page whose evaluateJavascript never
                // calls back (bounded by withTimeoutOrNull). A timeout is a retryable failure, so
                // the automation gate and the foreground service cannot stay reserved forever.
                val raw = failIfRenderGone {
                    val view = resolveWebView()
                    withTimeoutOrNull(EVALUATE_TIMEOUT_MS) {
                        suspendCancellableCoroutine<String?> { cont ->
                            view.evaluateJavascript(script) { value ->
                                if (cont.isActive) {
                                    cont.resume(value)
                                }
                            }
                        }
                    } ?: throw WebViewScriptTimeoutException()
                }
                Result.success(decodeJsEvalResult(raw))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Result.failure(e)
            }
        }

    /**
     * Runs [block] and throws [WebViewRenderGoneException] as soon as the host reports the renderer
     * died, which also cancels [block] and everything it launched (it runs with this guard's scope as
     * receiver). The watcher is subscribed before [block] starts so no event is missed.
     */
    private suspend fun <T> failIfRenderGone(block: suspend CoroutineScope.() -> T): T = coroutineScope {
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            sessionWebViewHost.renderProcessGone.first()
            throw WebViewRenderGoneException()
        }
        try {
            block()
        } finally {
            watcher.cancel()
        }
    }

    private companion object {
        const val PAGE_LOAD_TIMEOUT_MS = 15_000L

        /** A frozen page (no callback, no crash) releases the caller after this limit. */
        const val EVALUATE_TIMEOUT_MS = 12_000L
    }

    private suspend fun resolveWebView(): WebView =
        explicitWebViewRef?.get() ?: sessionWebViewHost.ensureRetainedWebView()

    internal fun decodeJsEvalResult(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null" || raw == "undefined") return ""
        return if (raw.startsWith("\"") && raw.endsWith("\"")) {
            runCatching { json.decodeFromString<String>(raw) }.getOrDefault(raw)
        } else {
            raw
        }
    }
}
