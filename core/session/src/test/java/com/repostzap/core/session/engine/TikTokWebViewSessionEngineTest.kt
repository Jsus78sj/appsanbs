package com.repostzap.core.session.engine

import android.webkit.WebView
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.RepostItem
import com.repostzap.core.model.SessionConnectionState
import com.repostzap.core.session.InMemorySessionStateRepository
import com.repostzap.core.session.captcha.CaptchaDetector
import com.repostzap.core.session.pacing.HumanPacingPolicy
import com.repostzap.core.session.pacing.PacingSleeper
import com.repostzap.core.session.selectors.DomSelectorConfig
import com.repostzap.core.session.selectors.DomSelectorProvider
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test

class TikTokWebViewSessionEngineTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val selectorProvider = object : DomSelectorProvider {
        override suspend fun getSelectors(forceRefresh: Boolean): DomSelectorConfig =
            DomSelectorConfig(
                repostsTabSelectors = listOf("[data-e2e='repost-tab']"),
                repostItemSelectors = listOf("[data-e2e='user-repost-item']"),
                unrepostButtonSelectors = listOf("[data-e2e='repost-icon']"),
                captchaUrlPatterns = listOf("captcha"),
                captchaDomSignatures = listOf("secsdk-captcha"),
                rateLimitSignatures = listOf("tapping too fast"),
                sessionExpiredUrlPatterns = listOf("/login"),
                maxScrollPasses = 2,
            )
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
        val bridge = FakeWebViewScriptBridge(true, "https://www.tiktok.com/@ui/video/7311", "Video detail page", clickResult = "CLICKED")
        var reportedSeconds = -1
        val outcome = buildEngine(bridge).removeRepost(sampleItem(), completedInRun = 2) { s, _ -> reportedSeconds = s }
        val removed = outcome as RemovalOutcome.Removed
        assertThat(removed.waitedMillis).isAtLeast(4_000L)
        assertThat(removed.waitedMillis).isAtMost(9_000L)
        assertThat(reportedSeconds).isAtLeast(4)
        assertThat(reportedSeconds).isAtMost(9)
    }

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
    private val clickResult: String = "CLICKED",
) : WebViewScriptBridge {
    override fun attach(webView: WebView) = Unit
    override fun detach() = Unit
    override suspend fun navigateTo(url: String): Result<Unit> = Result.success(Unit)
    override suspend fun currentUrl(): String? = url
    override suspend fun evaluateJsonString(script: String): Result<String> = when {
        script.contains("document.body.innerText") -> Result.success(snapshotText)
        script.contains("JSON.stringify(items)") -> Result.success(extractedJson)
        script.contains("window.scrollBy") -> Result.success("SCROLLED")
        script.contains("CLICKED") -> Result.success(clickResult)
        else -> Result.success("")
    }
}
