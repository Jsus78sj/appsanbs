package com.repostzap.core.session.engine

import android.webkit.WebView
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.RepostItem
import com.repostzap.core.model.SessionConnectionState
import com.repostzap.core.session.InMemorySessionStateRepository
import com.repostzap.core.session.captcha.CaptchaDetector
import com.repostzap.core.session.captcha.DomSafetyProbe
import com.repostzap.core.session.pacing.HumanPacingPolicy
import com.repostzap.core.session.pacing.PacingSleeper
import com.repostzap.core.session.selectors.DomSelectorConfig
import com.repostzap.core.session.selectors.DomSelectorProvider
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test

// Shared so the fake bridge can resolve DOM safety probes from snapshot text the same way
// the real probe script would (contains-check against the configured signatures).
private val engineTestSelectorConfig = DomSelectorConfig(
    repostsTabSelectors = listOf("[data-e2e='repost-tab']"),
    repostItemSelectors = listOf("[data-e2e='user-repost-item']"),
    unrepostButtonSelectors = listOf("[data-e2e='repost-icon']"),
    captchaUrlPatterns = listOf("captcha"),
    captchaDomSignatures = listOf("secsdk-captcha"),
    rateLimitSignatures = listOf("tapping too fast"),
    sessionExpiredUrlPatterns = listOf("/login"),
    sessionExpiredDomSignatures = listOf("top-login-button"),
    maxScrollPasses = 2,
)

class TikTokWebViewSessionEngineTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val selectorConfig = engineTestSelectorConfig
    private val selectorProvider = object : DomSelectorProvider {
        override suspend fun getSelectors(forceRefresh: Boolean): DomSelectorConfig = selectorConfig
    }

    @Test
    fun scanReposts_extractsItemsFromWebViewPayload() = runTest {
        val bridge = FakeWebViewScriptBridge(
            isAttached = true,
            url = "https://www.tiktok.com/@abdullah",
            snapshotText = "Profile Reposts",
            extractedJson = """[{"id":"7311","videoUrl":"https://www.tiktok.com/@ui/video/7311","authorHandle":"@ui","caption":"Color tokens","thumbnailUrl":null}]""",
        )
        val engine = buildEngine(bridge)
        engine.scanReposts().test {
            assertThat((awaitItem() as ScanEvent.Progress).foundCount).isEqualTo(1)
            assertThat((awaitItem() as ScanEvent.Progress).foundCount).isEqualTo(1)
            val completed = awaitItem() as ScanEvent.Completed
            awaitComplete()
            assertThat(completed.items).hasSize(1)
            assertThat(completed.items.first().id).isEqualTo("7311")
            assertThat(completed.items.first().keepSelected).isTrue()
            assertThat(completed.items.first().markedForRemoval).isFalse()
        }
    }

    @Test
    fun removeRepost_pausesImmediatelyWhenCaptchaDetected() = runTest {
        val bridge = FakeWebViewScriptBridge(true, "https://www.tiktok.com/@ui/video/7311", "Please complete secsdk-captcha puzzle")
        val sleeper = RecordingSleeper()
        val outcome = buildEngine(bridge, sleeper = sleeper).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(RemovalOutcome.SafetyBlocked(CleanupStopReason.CAPTCHA_DETECTED))
        assertThat(sleeper.recordedMillis).isEmpty()
    }

    @Test
    fun removeRepost_marksSessionExpiredOnLoginRedirect() = runTest {
        val sessionRepo = InMemorySessionStateRepository().apply { markConnected("@abdullah", false) }
        val bridge = FakeWebViewScriptBridge(true, "https://www.tiktok.com/login", "Log in")
        val outcome = buildEngine(bridge, sessionRepo = sessionRepo).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(RemovalOutcome.SafetyBlocked(CleanupStopReason.SESSION_EXPIRED))
        assertThat(sessionRepo.observeSession().first().state).isEqualTo(SessionConnectionState.EXPIRED)
    }

    @Test
    fun removeRepost_appliesHumanPacingWithinFourToNineSecondsAndRemoves() = runTest {
        val bridge = FakeWebViewScriptBridge(
            true, "https://www.tiktok.com/@ui/video/7311", "Video detail page",
            clickResult = "CLICKED:aria", verifyResult = "REMOVED",
        )
        var reportedSeconds = -1
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 2) { s, _ -> reportedSeconds = s }
        val removed = outcome as RemovalOutcome.Removed
        assertThat(removed.waitedMillis).isAtLeast(4_000L)
        assertThat(removed.waitedMillis).isAtMost(9_000L)
        assertThat(reportedSeconds).isAtLeast(4)
        assertThat(reportedSeconds).isAtMost(9)
    }

    @Test
    fun removeRepost_reportsAlreadyRemovedWhenTikTokSaysNotReposted() = runTest {
        val bridge = removalBridge(clickResult = "NOT_REPOSTED", verifyResult = "REMOVED")
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(RemovalOutcome.AlreadyRemoved("7311"))
        assertThat(bridge.verifyCalls).isEqualTo(0)
    }

    @Test
    fun removeRepost_doesNotClickWhenStateCannotBeRead() = runTest {
        val bridge = removalBridge(clickResult = "UNKNOWN_STATE", verifyResult = "REMOVED")
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(
            RemovalOutcome.Failed("7311", retryable = false, failureKind = RemovalFailureKind.STATE_UNREADABLE),
        )
        assertThat(bridge.verifyCalls).isEqualTo(0)
    }

    @Test
    fun removeRepost_failsWithoutRetryWhenButtonMissing() = runTest {
        val bridge = removalBridge(clickResult = "NOT_FOUND", verifyResult = "REMOVED")
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(
            RemovalOutcome.Failed("7311", retryable = false, failureKind = RemovalFailureKind.BUTTON_NOT_FOUND),
        )
    }

    @Test
    fun removeRepost_isRetryableWhenScriptReturnsNothing() = runTest {
        val bridge = removalBridge(clickResult = "", verifyResult = "REMOVED")
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(
            RemovalOutcome.Failed("7311", retryable = true, failureKind = RemovalFailureKind.SCRIPT_FAILED),
        )
    }

    @Test
    fun removeRepost_reportsFailureWhenStillRepostedAfterClick_andVerifiesTwice() = runTest {
        val bridge = removalBridge(clickResult = "CLICKED:label", verifyResult = "STILL_REPOSTED")
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(
            RemovalOutcome.Failed("7311", retryable = true, failureKind = RemovalFailureKind.STILL_REPOSTED),
        )
        assertThat(bridge.verifyCalls).isEqualTo(2)
    }

    @Test
    fun removeRepost_doesNotClaimSuccessWhenResultCannotBeVerified() = runTest {
        val bridge = removalBridge(clickResult = "CLICKED:selector", verifyResult = "UNVERIFIED")
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(
            RemovalOutcome.Failed("7311", retryable = false, failureKind = RemovalFailureKind.UNVERIFIED),
        )
    }

    @Test
    fun removeRepost_rejectsUnexpectedDetectionMethod() = runTest {
        val bridge = removalBridge(clickResult = "CLICKED:evil\"", verifyResult = "REMOVED")
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(
            RemovalOutcome.Failed("7311", retryable = false, failureKind = RemovalFailureKind.UNVERIFIED),
        )
        assertThat(bridge.verifyCalls).isEqualTo(0)
    }

    @Test
    fun removeRepost_stopsWithWebViewCrashedWhenRendererDiesDuringClick() = runTest {
        val bridge = FakeWebViewScriptBridge(
            true, "https://www.tiktok.com/@ui/video/7311", "Video detail page",
            clickResult = "CLICKED:aria", verifyResult = "REMOVED", renderDiesOnClick = true,
        )
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(RemovalOutcome.SafetyBlocked(CleanupStopReason.WEBVIEW_CRASHED))
        assertThat(bridge.verifyCalls).isEqualTo(0)
    }

    @Test
    fun scanReposts_reportsErrorWhenRendererDiesWhileExtracting() = runTest {
        val bridge = FakeWebViewScriptBridge(
            isAttached = true,
            url = "https://www.tiktok.com/@abdullah",
            snapshotText = "Profile Reposts",
            extractedJson = "[]",
            renderDiesOnExtract = true,
        )
        engineScan(bridge).test {
            assertThat((awaitItem() as ScanEvent.Error).reason).isEqualTo(ScanErrorReason.NAVIGATION_FAILED)
            awaitComplete()
        }
    }

    @Test
    fun scanReposts_reportsSelectorMismatchWhenRepostsTabIsMissing() = runTest {
        val bridge = FakeWebViewScriptBridge(
            isAttached = true,
            url = "https://www.tiktok.com/@abdullah",
            snapshotText = "Profile",
            tabResult = "NOT_FOUND",
        )
        engineScan(bridge).test {
            assertThat((awaitItem() as ScanEvent.Error).reason).isEqualTo(ScanErrorReason.SELECTOR_MISMATCH)
            awaitComplete()
        }
    }

    @Test
    fun scanReposts_reportsNavigationFailedWhenThePageLoadTimesOut() = runTest {
        val bridge = FakeWebViewScriptBridge(
            isAttached = true,
            url = "https://www.tiktok.com/@abdullah",
            snapshotText = "Profile Reposts",
            navigationFailure = WebViewPageLoadTimeoutException(),
        )
        engineScan(bridge).test {
            assertThat((awaitItem() as ScanEvent.Error).reason).isEqualTo(ScanErrorReason.NAVIGATION_FAILED)
            awaitComplete()
        }
        // Nothing was read from the page that never finished loading.
        assertThat(bridge.evaluatedScripts).isEqualTo(0)
    }

    @Test
    fun removeRepost_failsRetryablyWithoutClickingWhenThePageLoadTimesOut() = runTest {
        val bridge = FakeWebViewScriptBridge(
            true, "https://www.tiktok.com/@ui/video/7311", "Video detail page",
            navigationFailure = WebViewPageLoadTimeoutException(),
        )
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(
            RemovalOutcome.Failed("7311", retryable = true, failureKind = RemovalFailureKind.SCRIPT_FAILED),
        )
        assertThat(bridge.verifyCalls).isEqualTo(0)
    }

    /**
     * The safety probe must carry the full signature lists into the page itself (issue #1): a
     * captcha widget appended at the very end of a long page has to be found even though the old
     * snapshot script only kept the first 80 elements / 2000 characters.
     */
    @Test
    fun checkPageSafety_sendsFullSignatureListsToThePageProbe() = runTest {
        val bridge = FakeWebViewScriptBridge(true, "https://www.tiktok.com/@abdullah", "Profile Reposts")
        assertThat(buildEngine(bridge, sessionRepo = InMemorySessionStateRepository().apply { markConnected("@abdullah", false) }).checkSession())
            .isEqualTo(SessionCheck.SIGNED_IN)
        val probeScript = bridge.lastProbeScript.orEmpty()
        assertThat(probeScript).contains("PAGE_SAFETY_PROBE")
        assertThat(probeScript).contains("secsdk-captcha")
        assertThat(probeScript).contains("tapping too fast")
        assertThat(probeScript).contains("top-login-button")
    }

    @Test
    fun checkSession_isSignedInWhenTheProfilePageShowsNoSignOfExpiry() = runTest {
        val sessionRepo = InMemorySessionStateRepository().apply { markConnected("@abdullah", false) }
        val bridge = FakeWebViewScriptBridge(true, "https://www.tiktok.com/@abdullah", "Profile Reposts")
        assertThat(buildEngine(bridge, sessionRepo = sessionRepo).checkSession()).isEqualTo(SessionCheck.SIGNED_IN)
        // Checking only reads: the stored state is the caller's to change.
        assertThat(sessionRepo.observeSession().first().state).isEqualTo(SessionConnectionState.CONNECTED)
    }

    @Test
    fun checkSession_isExpiredWhenTikTokRedirectsToLogin() = runTest {
        val sessionRepo = InMemorySessionStateRepository().apply { markConnected("@abdullah", false) }
        val bridge = FakeWebViewScriptBridge(true, "https://www.tiktok.com/login", "Log in")
        assertThat(buildEngine(bridge, sessionRepo = sessionRepo).checkSession()).isEqualTo(SessionCheck.EXPIRED)
        assertThat(sessionRepo.observeSession().first().state).isEqualTo(SessionConnectionState.CONNECTED)
    }

    @Test
    fun checkSession_isInconclusiveWhenThePageDoesNotLoad() = runTest {
        val bridge = FakeWebViewScriptBridge(
            true, "https://www.tiktok.com/login", "Log in",
            navigationFailure = WebViewPageLoadTimeoutException(),
        )
        assertThat(buildEngine(bridge).checkSession()).isEqualTo(SessionCheck.INCONCLUSIVE)
        assertThat(bridge.evaluatedScripts).isEqualTo(0)
    }

    @Test
    fun checkSession_isInconclusiveOnCaptchaOrRateLimit() = runTest {
        val captcha = FakeWebViewScriptBridge(true, "https://www.tiktok.com/@abdullah", "Please complete secsdk-captcha puzzle")
        assertThat(buildEngine(captcha).checkSession()).isEqualTo(SessionCheck.INCONCLUSIVE)
        val rateLimited = FakeWebViewScriptBridge(true, "https://www.tiktok.com/@abdullah", "You're tapping too fast")
        assertThat(buildEngine(rateLimited).checkSession()).isEqualTo(SessionCheck.INCONCLUSIVE)
    }

    @Test
    fun scanReposts_blocksWithRateLimitedOnHttp403Or429WithoutPageBanner() = runTest {
        val bridge = FakeWebViewScriptBridge(
            isAttached = true,
            url = "https://www.tiktok.com/@abdullah",
            snapshotText = "Profile Reposts",
            httpRateLimitOnNavigate = true,
        )
        engineScan(bridge).test {
            assertThat(awaitItem()).isEqualTo(ScanEvent.SafetyBlocked(CleanupStopReason.RATE_LIMITED))
            awaitComplete()
        }
    }

    @Test
    fun removeRepost_blocksWithRateLimitedOnHttp429DuringClick() = runTest {
        val bridge = FakeWebViewScriptBridge(
            isAttached = true,
            url = "https://www.tiktok.com/@ui/video/7311",
            snapshotText = "Video detail page",
            httpRateLimitOnClick = true,
        )
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 0)
        assertThat(outcome).isEqualTo(RemovalOutcome.SafetyBlocked(CleanupStopReason.RATE_LIMITED))
        assertThat(bridge.verifyCalls).isEqualTo(0)
    }

    @Test
    fun checkSession_isInconclusiveOnHttp403Or429() = runTest {
        val bridge = FakeWebViewScriptBridge(
            isAttached = true,
            url = "https://www.tiktok.com/@abdullah",
            snapshotText = "Profile",
            httpRateLimitOnNavigate = true,
        )
        assertThat(buildEngine(bridge).checkSession()).isEqualTo(SessionCheck.INCONCLUSIVE)
    }

    @Test
    fun checkSession_isExpiredWhenTopLoginButtonAppearsInSnapshot() = runTest {
        val bridge = FakeWebViewScriptBridge(
            isAttached = true,
            url = "https://www.tiktok.com/@abdullah",
            snapshotText = "TikTok top-login-button Profile",
        )
        assertThat(buildEngine(bridge).checkSession()).isEqualTo(SessionCheck.EXPIRED)
    }

    private fun engineScan(bridge: WebViewScriptBridge) = buildEngine(bridge).scanReposts()

    private fun removalBridge(clickResult: String, verifyResult: String) = FakeWebViewScriptBridge(
        true, "https://www.tiktok.com/@ui/video/7311", "Video detail page",
        clickResult = clickResult, verifyResult = verifyResult,
    )

    private fun buildEngine(
        bridge: WebViewScriptBridge,
        sleeper: PacingSleeper = RecordingSleeper(),
        sessionRepo: InMemorySessionStateRepository = InMemorySessionStateRepository(),
    ) = TikTokWebViewSessionEngine(
        webViewBridge = bridge,
        selectorProvider = selectorProvider,
        captchaDetector = CaptchaDetector(),
        pacingPolicy = HumanPacingPolicy(random = Random(seed = 11)),
        sleeper = sleeper,
        sessionStateRepository = sessionRepo,
        json = json,
    )

    private fun sampleItem() = RepostItem("7311", "https://www.tiktok.com/@ui/video/7311", "@ui", "Color tokens", null, 0L, isDemo = false)
}

private class RecordingSleeper : PacingSleeper {
    val recordedMillis = mutableListOf<Long>()
    override suspend fun sleep(millis: Long) { recordedMillis.add(millis) }
}

private class FakeWebViewScriptBridge(
    override val isAttached: Boolean,
    private val url: String?,
    private val snapshotText: String,
    private val extractedJson: String = "[]",
    private val clickResult: String = "CLICKED:aria",
    private val verifyResult: String = "REMOVED",
    private val renderDiesOnClick: Boolean = false,
    private val renderDiesOnExtract: Boolean = false,
    private val tabResult: String = "CLICKED",
    private val navigationFailure: Throwable? = null,
    private val httpRateLimitOnNavigate: Boolean = false,
    private val httpRateLimitOnClick: Boolean = false,
) : WebViewScriptBridge {
    var verifyCalls = 0
        private set

    /** Scripts evaluated after navigation; stays empty when the engine correctly gives up on a failed load. */
    var evaluatedScripts = 0
        private set

    /** The most recent PAGE_SAFETY_PROBE script, so tests can assert what was sent into the page. */
    var lastProbeScript: String? = null
        private set

    private var goneCount = 0
    override val renderProcessGoneCount: Int get() = goneCount

    private var rateLimitCount = 0
    override val httpRateLimitCount: Int get() = rateLimitCount

    override fun attach(webView: WebView) = Unit
    override fun detach() = Unit
    override suspend fun navigateTo(url: String): Result<Unit> {
        if (httpRateLimitOnNavigate) rateLimitCount += 1
        return navigationFailure?.let { Result.failure(it) } ?: Result.success(Unit)
    }
    override suspend fun currentUrl(): String? = url
    override suspend fun evaluateJsonString(script: String): Result<String> {
        evaluatedScripts += 1
        return evaluate(script)
    }

    private fun evaluate(script: String): Result<String> = when {
        script.contains("PAGE_SAFETY_PROBE") -> {
            lastProbeScript = script
            Result.success(probeJsonForSnapshot(snapshotText))
        }
        script.contains("JSON.stringify(items)") -> {
            if (renderDiesOnExtract) {
                goneCount += 1
                Result.failure(WebViewRenderGoneException())
            } else {
                Result.success(extractedJson)
            }
        }
        script.contains("window.scrollBy") -> Result.success("SCROLLED")
        script.contains("repost-tab") -> Result.success(tabResult)
        script.contains("UNREPOST_CLICK") -> {
            if (httpRateLimitOnClick) {
                rateLimitCount += 1
            }
            if (renderDiesOnClick) {
                goneCount += 1
                Result.failure(WebViewRenderGoneException())
            } else {
                Result.success(clickResult)
            }
        }
        script.contains("UNREPOST_VERIFY") -> {
            verifyCalls += 1
            Result.success(verifyResult)
        }
        else -> Result.success("")
    }

    /**
     * Stands in for the real probe script: mirrors its decision rule (a signature matches when it
     * appears in the page text) so the engine's handling of captcha / rate-limit / expired probes
     * stays covered without a WebView.
     */
    private fun probeJsonForSnapshot(snapshot: String): String {
        val text = snapshot.lowercase()
        fun match(sigs: List<String>): String? = sigs.firstOrNull { it.isNotBlank() && text.contains(it.lowercase()) }
        val probe = DomSafetyProbe(
            captchaSignature = match(engineTestSelectorConfig.captchaDomSignatures),
            rateLimitSignature = match(engineTestSelectorConfig.rateLimitSignatures),
            sessionExpiredSignature = match(engineTestSelectorConfig.sessionExpiredDomSignatures),
        )
        return Json.encodeToString(DomSafetyProbe.serializer(), probe)
    }
}
