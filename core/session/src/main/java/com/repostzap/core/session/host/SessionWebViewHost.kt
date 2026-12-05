package com.repostzap.core.session.host

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.repostzap.core.session.SessionStateRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext

interface SessionWebViewUiListener {
    fun onPageStarted(url: String)
    fun onProgressChanged(progressPercent: Int)
    fun onPageFinished(url: String, rawCookieHeader: String?)
    fun onPageLoadFailed(errorCode: Int)
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SessionWebViewHostEntryPoint {
    fun sessionWebViewHost(): SessionWebViewHost
}

@Singleton
class SessionWebViewHost @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val sessionStateRepository: SessionStateRepository,
) {
    private var contextWrapper: MutableContextWrapper? = null
    private var retainedWebView: WebView? = null

    @Volatile
    private var uiListener: SessionWebViewUiListener? = null

    private val _pageFinished = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Emits the URL each time the retained WebView finishes loading a page. */
    val pageFinished: SharedFlow<String> = _pageFinished.asSharedFlow()

    val isReady: Boolean
        get() = retainedWebView != null

    fun attachToUi(
        activityContext: Context,
        initialUrl: String,
        listener: SessionWebViewUiListener,
    ): WebView {
        val webView = getOrCreateWebViewOnMain()
        contextWrapper?.baseContext = activityContext
        uiListener = listener

        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.onResume()
        webView.resumeTimers()

        if (webView.url.isNullOrBlank()) {
            webView.loadUrl(initialUrl)
        }
        return webView
    }

    fun detachFromUi(listener: SessionWebViewUiListener) {
        if (uiListener === listener) {
            uiListener = null
        }
        retainedWebView?.let { webView ->
            (webView.parent as? ViewGroup)?.removeView(webView)
            ensureOffscreenLayoutBounds(webView)
        }
        contextWrapper?.baseContext = appContext
    }

    fun reload(url: String) {
        val webView = retainedWebView ?: return
        if (TikTokSessionPolicy.isAllowedTikTokUrl(url)) {
            webView.loadUrl(url)
        } else {
            webView.reload()
        }
    }

    suspend fun ensureRetainedWebView(): WebView = withContext(Dispatchers.Main.immediate) {
        val webView = getOrCreateWebViewOnMain()
        ensureOffscreenLayoutBounds(webView)
        webView.onResume()
        webView.resumeTimers()
        webView
    }

    suspend fun restoreSessionIfCookiesPresent(): Boolean = withContext(Dispatchers.Main.immediate) {
        val cookies = CookieManager.getInstance().getCookie(TikTokSessionPolicy.ORIGIN_URL)
        val hasSession = TikTokSessionPolicy.hasAuthenticatedSession(cookies)
        if (hasSession) {
            val webView = getOrCreateWebViewOnMain()
            ensureOffscreenLayoutBounds(webView)
            val handle = TikTokSessionPolicy.extractHandleFromUrl(webView.url)
            sessionStateRepository.markConnected(accountHandle = handle, isDemoMode = false)
        }
        hasSession
    }

    suspend fun clearSessionAndDestroy() = withContext(Dispatchers.Main.immediate) {
        uiListener = null
        retainedWebView?.let { webView ->
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.clearHistory()
            webView.clearCache(true)
            webView.destroy()
        }
        retainedWebView = null
        contextWrapper?.baseContext = appContext
        contextWrapper = null

        val cookieManager = CookieManager.getInstance()
        cookieManager.removeAllCookies(null)
        cookieManager.flush()
        sessionStateRepository.markDisconnected()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateWebViewOnMain(): WebView {
        retainedWebView?.let { return it }

        val wrapper = MutableContextWrapper(appContext)
        contextWrapper = wrapper

        return WebView(wrapper).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.databaseEnabled = false

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    uiListener?.onProgressChanged(newProgress)
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val target = request?.url?.toString()
                    return !TikTokSessionPolicy.isAllowedTikTokUrl(target)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    if (!url.isNullOrBlank()) {
                        uiListener?.onPageStarted(url)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val resolvedUrl = url ?: TikTokSessionPolicy.LOGIN_URL
                    val cookies = CookieManager.getInstance().getCookie(TikTokSessionPolicy.ORIGIN_URL)
                    CookieManager.getInstance().flush()
                    _pageFinished.tryEmit(resolvedUrl)
                    uiListener?.onPageFinished(resolvedUrl, cookies)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true) {
                        uiListener?.onPageLoadFailed(error?.errorCode ?: -1)
                    }
                }
            }
        }.also { created ->
            retainedWebView = created
        }
    }

    private fun ensureOffscreenLayoutBounds(webView: WebView) {
        if (webView.width == 0 || webView.height == 0) {
            val widthSpec = View.MeasureSpec.makeMeasureSpec(OFFSCREEN_WIDTH_PX, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(OFFSCREEN_HEIGHT_PX, View.MeasureSpec.EXACTLY)
            webView.measure(widthSpec, heightSpec)
            webView.layout(0, 0, OFFSCREEN_WIDTH_PX, OFFSCREEN_HEIGHT_PX)
        }
    }

    private companion object {
        const val OFFSCREEN_WIDTH_PX = 1080
        const val OFFSCREEN_HEIGHT_PX = 1920
    }
}
