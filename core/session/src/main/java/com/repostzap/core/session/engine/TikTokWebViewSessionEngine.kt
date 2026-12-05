package com.repostzap.core.session.engine

import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.RepostItem
import com.repostzap.core.session.SessionStateRepository
import com.repostzap.core.session.captcha.CaptchaDetector
import com.repostzap.core.session.captcha.SafetySignal
import com.repostzap.core.session.pacing.HumanPacingPolicy
import com.repostzap.core.session.pacing.PacingSleeper
import com.repostzap.core.session.selectors.DomSelectorConfig
import com.repostzap.core.session.selectors.DomSelectorProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Singleton
class TikTokWebViewSessionEngine @Inject constructor(
    private val webViewBridge: WebViewScriptBridge,
    private val selectorProvider: DomSelectorProvider,
    private val captchaDetector: CaptchaDetector,
    private val pacingPolicy: HumanPacingPolicy,
    private val sleeper: PacingSleeper,
    private val sessionStateRepository: SessionStateRepository,
    private val json: Json,
) : RepostSessionEngine {

    override val isDemoEngine: Boolean = false

    override fun scanReposts(): Flow<ScanEvent> = flow {
        if (!webViewBridge.isAttached) {
            emit(ScanEvent.Error(ScanErrorReason.WEBVIEW_NOT_ATTACHED))
            return@flow
        }

        val config = selectorProvider.getSelectors()
        val navResult = webViewBridge.navigateTo(config.profileUrl)
        if (navResult.isFailure) {
            emit(ScanEvent.Error(ScanErrorReason.NAVIGATION_FAILED))
            return@flow
        }

        sleeper.sleep(INITIAL_PAGE_SETTLE_MS)

        checkPageSafety(config)?.let { blocked ->
            handleSafetySignal(blocked)
            emit(ScanEvent.SafetyBlocked(blocked.stopReason))
            return@flow
        }

        webViewBridge.evaluateJsonString(buildClickRepostsTabScript(config))
        sleeper.sleep(TAB_SETTLE_MS)

        val collected = LinkedHashMap<String, RepostItem>()
        var stagnantPasses = 0

        for (pass in 0 until config.maxScrollPasses.coerceAtLeast(1)) {
            checkPageSafety(config)?.let { blocked ->
                handleSafetySignal(blocked)
                emit(ScanEvent.SafetyBlocked(blocked.stopReason))
                return@flow
            }

            val evalResult = webViewBridge.evaluateJsonString(buildExtractRepostsScript(config))
            val rawJson = evalResult.getOrNull()
            if (rawJson.isNullOrBlank()) {
                emit(ScanEvent.Error(ScanErrorReason.SELECTOR_MISMATCH))
                return@flow
            }

            val batchDtos = parseExtractedBatch(rawJson)
            val beforeCount = collected.size
            val now = System.currentTimeMillis()

            for (dto in batchDtos) {
                val id = dto.id?.takeIf { it.isNotBlank() } ?: continue
                val url = dto.videoUrl?.takeIf { it.isNotBlank() } ?: continue
                if (!collected.containsKey(id)) {
                    collected[id] = RepostItem(
                        id = id,
                        videoUrl = url,
                        authorHandle = dto.authorHandle?.takeIf { it.isNotBlank() } ?: UNKNOWN_HANDLE,
                        caption = dto.caption.orEmpty(),
                        thumbnailUrl = dto.thumbnailUrl?.takeIf { it.isNotBlank() },
                        scannedAtEpochMillis = now,
                        keepSelected = false,
                        isDemo = false,
                    )
                }
            }

            emit(
                ScanEvent.Progress(
                    foundCount = collected.size,
                    items = collected.values.toList(),
                ),
            )

            if (collected.size == beforeCount) {
                stagnantPasses += 1
                if (stagnantPasses >= MAX_STAGNANT_PASSES) break
            } else {
                stagnantPasses = 0
            }

            webViewBridge.evaluateJsonString(SCROLL_DOWN_SCRIPT)
            sleeper.sleep(SCROLL_SETTLE_MS)
        }

        emit(ScanEvent.Completed(items = collected.values.toList()))
    }

    override suspend fun removeRepost(
        item: RepostItem,
        completedInRun: Int,
        onDelayScheduled: (delaySeconds: Int, isBatchPause: Boolean) -> Unit,
    ): RemovalOutcome {
        if (!webViewBridge.isAttached) {
            return RemovalOutcome.Failed(itemId = item.id, retryable = true)
        }

        val config = selectorProvider.getSelectors()

        checkPageSafety(config)?.let { blocked ->
            handleSafetySignal(blocked)
            return RemovalOutcome.SafetyBlocked(blocked.stopReason)
        }

        val plan = pacingPolicy.nextDelayForAction(completedInRun)
        onDelayScheduled(plan.delaySeconds, plan.isBatchPause)
        sleeper.sleep(plan.delayMillis)

        val navResult = webViewBridge.navigateTo(item.videoUrl)
        if (navResult.isFailure) {
            return RemovalOutcome.Failed(itemId = item.id, retryable = true)
        }
        sleeper.sleep(VIDEO_SETTLE_MS)

        checkPageSafety(config)?.let { blocked ->
            handleSafetySignal(blocked)
            return RemovalOutcome.SafetyBlocked(blocked.stopReason)
        }

        val clickResult = webViewBridge.evaluateJsonString(buildUnrepostClickScript(config))
        val status = clickResult.getOrNull().orEmpty().trim()
        sleeper.sleep(POST_CLICK_SETTLE_MS)

        checkPageSafety(config)?.let { blocked ->
            handleSafetySignal(blocked)
            return RemovalOutcome.SafetyBlocked(blocked.stopReason)
        }

        return when (status) {
            STATUS_CLICKED -> RemovalOutcome.Removed(
                itemId = item.id,
                waitedMillis = plan.delayMillis,
            )
            else -> RemovalOutcome.Failed(
                itemId = item.id,
                retryable = status != STATUS_NOT_FOUND,
            )
        }
    }

    private suspend fun checkPageSafety(config: DomSelectorConfig): SafetySignal.Blocked? {
        val url = webViewBridge.currentUrl()
        val snippet = webViewBridge.evaluateJsonString(PAGE_SNAPSHOT_SCRIPT).getOrNull()
        return captchaDetector.inspect(
            url = url,
            pageContentSnippet = snippet,
            config = config,
        ) as? SafetySignal.Blocked
    }

    private suspend fun handleSafetySignal(blocked: SafetySignal.Blocked) {
        if (blocked.stopReason == CleanupStopReason.SESSION_EXPIRED) {
            sessionStateRepository.markExpired()
        }
    }

    private fun parseExtractedBatch(rawJson: String): List<ExtractedRepostDto> = try {
        json.decodeFromString<List<ExtractedRepostDto>>(rawJson)
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        emptyList()
    }

    private fun buildClickRepostsTabScript(config: DomSelectorConfig): String {
        val selectorsJson = json.encodeToString(
            ListSerializer(String.serializer()),
            config.repostsTabSelectors,
        )
        return """
            (function() {
              const selectors = $selectorsJson;
              for (const s of selectors) {
                const el = document.querySelector(s);
                if (el) { el.click(); return "CLICKED"; }
              }
              return "NOT_FOUND";
            })();
        """.trimIndent()
    }

    private fun buildExtractRepostsScript(config: DomSelectorConfig): String {
        val itemSelectorsJson = json.encodeToString(
            ListSerializer(String.serializer()),
            config.repostItemSelectors,
        )
        val linkSel = json.encodeToString(String.serializer(), config.videoLinkSelector)
        val thumbSel = json.encodeToString(String.serializer(), config.thumbnailSelector)
        val captionSel = json.encodeToString(String.serializer(), config.captionSelector)
        return """
            (function() {
              const itemSelectors = $itemSelectorsJson;
              let nodes = [];
              for (const s of itemSelectors) {
                const found = Array.from(document.querySelectorAll(s));
                if (found.length > 0) { nodes = found; break; }
              }
              const items = [];
              for (const node of nodes) {
                const link = node.querySelector($linkSel);
                if (!link || !link.href) continue;
                const match = link.href.match(/\/@([^/]+)\/video\/(\d+)/);
                const id = match ? match[2] : link.href;
                const author = match ? ("@" + match[1]) : "@tiktok";
                const img = node.querySelector($thumbSel);
                const capNode = node.querySelector($captionSel);
                const caption = (capNode && (capNode.innerText || capNode.getAttribute("alt"))) || "";
                items.push({
                  id: id,
                  videoUrl: link.href,
                  authorHandle: author,
                  caption: caption.trim().slice(0, 140),
                  thumbnailUrl: img ? img.src : null
                });
              }
              return JSON.stringify(items);
            })();
        """.trimIndent()
    }

    private fun buildUnrepostClickScript(config: DomSelectorConfig): String {
        val selectorsJson = json.encodeToString(
            ListSerializer(String.serializer()),
            config.unrepostButtonSelectors,
        )
        return """
            (function() {
              const selectors = $selectorsJson;
              for (const s of selectors) {
                const btn = document.querySelector(s);
                if (btn) { btn.click(); return "$STATUS_CLICKED"; }
              }
              return "$STATUS_NOT_FOUND";
            })();
        """.trimIndent()
    }

    @Serializable
    private data class ExtractedRepostDto(
        val id: String? = null,
        val videoUrl: String? = null,
        val authorHandle: String? = null,
        val caption: String? = null,
        val thumbnailUrl: String? = null,
    )

    private companion object {
        const val UNKNOWN_HANDLE = "@tiktok"
        const val STATUS_CLICKED = "CLICKED"
        const val STATUS_NOT_FOUND = "NOT_FOUND"
        const val MAX_STAGNANT_PASSES = 2
        const val INITIAL_PAGE_SETTLE_MS = 1_500L
        const val TAB_SETTLE_MS = 1_200L
        const val SCROLL_SETTLE_MS = 1_000L
        const val VIDEO_SETTLE_MS = 1_200L
        const val POST_CLICK_SETTLE_MS = 800L

        const val PAGE_SNAPSHOT_SCRIPT = """
            (function() {
              const title = document.title || "";
              const text = (document.body && document.body.innerText) ? document.body.innerText.slice(0, 2000) : "";
              const htmlIds = Array.from(document.querySelectorAll("[id],[data-e2e]"))
                .slice(0, 80)
                .map(el => (el.id || "") + " " + (el.getAttribute("data-e2e") || ""))
                .join(" ");
              return title + " " + htmlIds + " " + text;
            })();
        """

        const val SCROLL_DOWN_SCRIPT = """
            (function() {
              window.scrollBy(0, Math.round(window.innerHeight * 0.85));
              return "SCROLLED";
            })();
        """
    }
}
