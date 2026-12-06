package com.repostzap.core.session.host

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import com.repostzap.core.session.SessionStateRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.atomic.AtomicInteger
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

    /**
     * The WebView's renderer process died (killed for memory, or crashed). The host has already
     * destroyed that WebView; the UI must call [SessionWebViewHost.attachToUi] again to get a new one.
     */
    fun onRenderProcessGone() = Unit

    /**
     * An external social OAuth provider (Google, Facebook, Apple, etc.) was blocked because
     * embedded WebViews cannot complete third-party OAuth sign-in.
     */
    fun onUnsupportedSocialLoginBlocked(provider: UnsupportedSocialLoginProvider) = Unit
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
) : RestorableSessionHost {
    private var contextWrapper: MutableContextWrapper? = null
    private var retainedWebView: WebView? = null

    @Volatile
    private var uiListener: SessionWebViewUiListener? = null

    private val _pageFinished = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Emits the URL each time the retained WebView finishes loading a page. */
    val pageFinished: SharedFlow<String> = _pageFinished.asSharedFlow()

    private val _renderProcessGone = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /** Emits each time the renderer process of the retained WebView dies. */
    val renderProcessGone: SharedFlow<Unit> = _renderProcessGone.asSharedFlow()

    private val renderGoneCounter = AtomicInteger(0)

    /** How many times the renderer has died since the process started. Lets callers detect a crash mid-action. */
    val renderProcessGoneCount: Int
        get() = renderGoneCounter.get()

    private val _httpRateLimited = MutableSharedFlow<Int>(extraBufferCapacity = 8)

    /** Emits the HTTP status code (403/429) whenever TikTok responds with a rate-limit or block error. */
    val httpRateLimited: SharedFlow<Int> = _httpRateLimited.asSharedFlow()

    private val httpRateLimitCounter = AtomicInteger(0)

    /** How many TikTok HTTP 403/429 rate-limit signals have been seen since the process started. */
    val httpRateLimitCount: Int
        get() = httpRateLimitCounter.get()

    val isReady: Boolean
        get() = retainedWebView != null

    override val isAttachedToUi: Boolean
        get() = uiListener != null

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

    /**
     * Cookie-only restore: shows the session as connected if a sign-in cookie is saved. A cookie does
     * not prove TikTok still accepts it, so [SessionRestorer.restoreAndVerify] follows this with a check.
     */
    override suspend fun restoreSessionIfCookiesPresent(): Boolean = withContext(Dispatchers.Main.immediate) {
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
        // Cookies and cache alone leave localStorage and IndexedDB behind (domStorageEnabled is
        // true), so the previous account's data could survive a "disconnect". Wipe those too.
        WebStorage.getInstance().deleteAllData()
        sessionStateRepository.markDisconnected()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateWebViewOnMain(): WebView {
        retainedWebView?.let { return it }

        val wrapper = MutableContextWrapper(appContext)
        contextWrapper = wrapper

        // Debug builds only: allows chrome://inspect to read the real TikTok DOM
        // (needed to find the attribute that marks a video as reposted).
        if (appContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        return WebView(wrapper).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.databaseEnabled = false
            // Keep single-window mode so window.open() OAuth popups route into shouldOverrideUrlLoading
            // where we can detect them and guide the user instead of silently dropping the tap.
            settings.setSupportMultipleWindows(false)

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
                    if (TikTokSessionPolicy.isAllowedTikTokUrl(target)) return false
                    if (target != null) {
                        val blockedProvider = TikTokSessionPolicy.detectUnsupportedSocialLogin(target)
                        if (blockedProvider != null) {
                            uiListener?.onUnsupportedSocialLoginBlocked(blockedProvider)
                            return true
                        }
                        // Not a normal TikTok page: it may be the "Use TikTok app" hand-off
                        // (intent:// or snssdk…:// deep link). Open the native app if allowed;
                        // anything else stays blocked.
                        openTikTokAppIfRequested(view, target)
                    }
                    return true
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

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?,
                ) {
                    val statusCode = errorResponse?.statusCode ?: return
                    val url = request?.url?.toString()
                    val isMainFrame = request?.isForMainFrame == true
                    if (TikTokSessionPolicy.isRateLimitHttpError(url, statusCode, isMainFrame)) {
                        httpRateLimitCounter.incrementAndGet()
                        _httpRateLimited.tryEmit(statusCode)
                    }
                }

                // Without this override Android kills the whole app when the renderer process
                // dies (memory pressure or a crash). Returning true keeps the app alive.
                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?,
                ): Boolean {
                    handleRenderProcessGone(view)
                    return true
                }
            }
        }.also { created ->
            retainedWebView = created
        }
    }

    /**
     * Runs on the main thread. A WebView whose renderer is gone is unusable and must be destroyed;
     * the next [getOrCreateWebViewOnMain] builds a fresh one. Cookies live in the process-wide
     * [CookieManager], so the signed-in session survives and is not touched here.
     */
    private fun handleRenderProcessGone(dead: WebView?) {
        if (dead != null) {
            (dead.parent as? ViewGroup)?.removeView(dead)
            runCatching { dead.destroy() }
            if (dead === retainedWebView) {
                retainedWebView = null
            }
        }
        renderGoneCounter.incrementAndGet()
        // Wake anything waiting on a JS result or page load from the dead WebView.
        _renderProcessGone.tryEmit(Unit)

        val listener = uiListener
        if (listener != null) {
            // A screen is showing the WebView: it re-attaches and so creates the new one.
            listener.onRenderProcessGone()
        } else {
            // Nobody is looking (background cleanup). Rebuild right away so the next run still has a
            // WebView; otherwise isReady stays false and every removal would fail.
            ensureOffscreenLayoutBounds(getOrCreateWebViewOnMain())
        }
    }

    /**
     * Handles the web login's "Use TikTok app" button. The page navigates to an `intent://`
     * URL or a TikTok deep link (`snssdk1233://`, `tiktok://` …). A WebView never opens those
     * by itself, so without this the page reports "didn't open, make sure it is installed".
     * Only the official TikTok packages are ever launched.
     */
    private fun openTikTokAppIfRequested(view: WebView?, url: String) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val scheme = uri.scheme?.lowercase()

        if (scheme == "intent") {
            val parsed = runCatching { Intent.parseUri(url, Intent.URI_INTENT_SCHEME) }.getOrNull()
            if (parsed != null) {
                val dataUri = parsed.data
                val launched = when {
                    TikTokSessionPolicy.isTikTokAppPackage(parsed.`package`) ->
                        launchTikTokPackage(dataUri, listOf(parsed.`package`!!))
                    parsed.`package` == null && TikTokSessionPolicy.isTikTokAppScheme(dataUri?.scheme) ->
                        launchTikTokPackage(dataUri, TikTokSessionPolicy.tikTokAppPackages)
                    else -> false
                }
                if (!launched) {
                    val fallback = parsed.getStringExtra("browser_fallback_url")
                    if (TikTokSessionPolicy.isAllowedTikTokUrl(fallback)) view?.loadUrl(fallback!!)
                }
            }
        } else if (TikTokSessionPolicy.isTikTokAppScheme(scheme)) {
            launchTikTokPackage(uri, TikTokSessionPolicy.tikTokAppPackages)
        }
    }

    private fun launchTikTokPackage(data: Uri?, packages: List<String>): Boolean {
        if (data == null) return false
        for (pkg in packages) {
            val intent = Intent(Intent.ACTION_VIEW, data).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                appContext.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
                // This TikTok variant isn't installed or doesn't handle the link; try the next.
            } catch (_: SecurityException) {
                // Same: skip to the next variant.
            }
        }
        return false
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
