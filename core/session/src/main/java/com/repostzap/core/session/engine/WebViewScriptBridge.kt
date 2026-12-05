package com.repostzap.core.session.engine

import android.webkit.WebView
import com.repostzap.core.session.host.SessionWebViewHost
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

interface WebViewScriptBridge {
    val isAttached: Boolean
    fun attach(webView: WebView)
    fun detach()
    suspend fun navigateTo(url: String): Result<Unit>
    suspend fun currentUrl(): String?
    suspend fun evaluateJsonString(script: String): Result<String>
}

@Singleton
class AndroidWebViewScriptBridge @Inject constructor(
    private val sessionWebViewHost: SessionWebViewHost,
    private val json: Json,
) : WebViewScriptBridge {

    @Volatile
    private var explicitWebViewRef: WeakReference<WebView>? = null

    override val isAttached: Boolean
        get() = explicitWebViewRef?.get() != null || sessionWebViewHost.isReady

    override fun attach(webView: WebView) {
        explicitWebViewRef = WeakReference(webView)
    }

    override fun detach() {
        explicitWebViewRef?.clear()
        explicitWebViewRef = null
    }

    override suspend fun navigateTo(url: String): Result<Unit> =
        withContext(Dispatchers.Main.immediate) {
            val view = resolveWebView()
            runCatching {
                view.loadUrl(url)
            }.onFailure { if (it is CancellationException) throw it }
        }

    override suspend fun currentUrl(): String? = withContext(Dispatchers.Main.immediate) {
        resolveWebView().url
    }

    override suspend fun evaluateJsonString(script: String): Result<String> =
        withContext(Dispatchers.Main.immediate) {
            val view = resolveWebView()
            try {
                val raw = suspendCancellableCoroutine { cont ->
                    view.evaluateJavascript(script) { value ->
                        if (cont.isActive) {
                            cont.resume(value)
                        }
                    }
                }
                Result.success(decodeJsEvalResult(raw))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Result.failure(e)
            }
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
