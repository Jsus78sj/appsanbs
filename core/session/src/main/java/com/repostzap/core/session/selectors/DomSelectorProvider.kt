package com.repostzap.core.session.selectors

import android.content.Context
import com.repostzap.core.session.di.SessionIoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class DomSelectorConfig(
    val version: String = "1.0.0",
    val profileUrl: String = "https://www.tiktok.com/profile",
    val repostsTabSelectors: List<String> = emptyList(),
    val repostItemSelectors: List<String> = emptyList(),
    val videoLinkSelector: String = "a[href*='/video/']",
    val thumbnailSelector: String = "img",
    val captionSelector: String = "img[alt]",
    val unrepostButtonSelectors: List<String> = emptyList(),
    /**
     * CSS selectors that match the repost button (or one of its ancestors) ONLY while the video is
     * currently reposted. Used as a fallback when the page exposes neither aria-pressed nor a
     * "Remove repost" label. Without a readable state the engine refuses to click.
     */
    val repostedStateSelectors: List<String> = emptyList(),
    val captchaUrlPatterns: List<String> = emptyList(),
    val captchaDomSignatures: List<String> = emptyList(),
    val rateLimitSignatures: List<String> = emptyList(),
    val sessionExpiredUrlPatterns: List<String> = emptyList(),
    val sessionExpiredDomSignatures: List<String> = emptyList(),
    val maxScrollPasses: Int = 12,
)

interface DomSelectorProvider {
    suspend fun getSelectors(forceRefresh: Boolean = false): DomSelectorConfig
}

@Singleton
class AssetWithRemoteDomSelectorProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
    @SessionIoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : DomSelectorProvider {

    private val mutex = Mutex()
    private var cached: DomSelectorConfig? = null

    override suspend fun getSelectors(forceRefresh: Boolean): DomSelectorConfig = mutex.withLock {
        if (!forceRefresh && cached != null) {
            return@withLock cached!!
        }
        val resolved = withContext(ioDispatcher) {
            val remote = fetchRemoteConfigOrNull(REMOTE_SELECTORS_URL)
            remote ?: loadBundledAssetConfig()
        }
        cached = resolved
        resolved
    }

    internal fun parseConfig(rawJson: String): DomSelectorConfig =
        json.decodeFromString(DomSelectorConfig.serializer(), rawJson)

    private fun loadBundledAssetConfig(): DomSelectorConfig = try {
        val raw = context.assets.open(BUNDLED_ASSET_NAME).bufferedReader().use { it.readText() }
        parseConfig(raw)
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        DomSelectorConfig()
    }

    private fun fetchRemoteConfigOrNull(remoteUrl: String?): DomSelectorConfig? {
        if (remoteUrl.isNullOrBlank() || !remoteUrl.startsWith("https://")) return null
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(remoteUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = REMOTE_TIMEOUT_MS
                readTimeout = REMOTE_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            if (connection.responseCode in 200..299) {
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                parseConfig(body)
            } else {
                null
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        const val BUNDLED_ASSET_NAME = "tiktok_selectors.json"
        private const val REMOTE_TIMEOUT_MS = 4_000
        private val REMOTE_SELECTORS_URL: String? = null
    }
}
