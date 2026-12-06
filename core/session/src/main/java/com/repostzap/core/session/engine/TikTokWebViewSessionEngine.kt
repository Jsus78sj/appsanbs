package com.repostzap.core.session.engine

import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.RepostItem
import com.repostzap.core.session.SessionStateRepository
import com.repostzap.core.session.captcha.CaptchaDetector
import com.repostzap.core.session.captcha.DomSafetyProbe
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
) : RepostSessionEngine, SessionChecker {

    override val isDemoEngine: Boolean = false

    override suspend fun checkSession(): SessionCheck {
        val goneAtStart = webViewBridge.renderProcessGoneCount
        val rateLimitAtStart = webViewBridge.httpRateLimitCount
        val config = selectorProvider.getSelectors()
        // A page that never finished loading tells nothing about the session (the bridge reports that as a failure).
        if (webViewBridge.navigateTo(config.profileUrl).isFailure) return SessionCheck.INCONCLUSIVE
        if (httpRateLimitedSince(rateLimitAtStart)) return SessionCheck.INCONCLUSIVE

        sleeper.sleep(INITIAL_PAGE_SETTLE_MS)

        val blocked = checkPageSafety(config)
        // After a crash the WebView is a fresh blank one, which could be mistaken for a signed-out page.
        if (renderGoneSince(goneAtStart)) return SessionCheck.INCONCLUSIVE
        if (httpRateLimitedSince(rateLimitAtStart)) return SessionCheck.INCONCLUSIVE
        return when (blocked?.stopReason) {
            null -> SessionCheck.SIGNED_IN
            CleanupStopReason.SESSION_EXPIRED -> SessionCheck.EXPIRED
            // Captcha or rate limit: TikTok is asking something else of us, not saying the session ended.
            else -> SessionCheck.INCONCLUSIVE
        }
    }

    override fun scanReposts(): Flow<ScanEvent> = flow {
        if (!webViewBridge.isAttached) {
            emit(ScanEvent.Error(ScanErrorReason.WEBVIEW_NOT_ATTACHED))
            return@flow
        }

        val goneAtStart = webViewBridge.renderProcessGoneCount
        val rateLimitAtStart = webViewBridge.httpRateLimitCount
        val config = selectorProvider.getSelectors()
        val navResult = webViewBridge.navigateTo(config.profileUrl)
        if (renderGoneSince(goneAtStart)) {
            emit(ScanEvent.Error(ScanErrorReason.NAVIGATION_FAILED))
            return@flow
        }
        if (httpRateLimitedSince(rateLimitAtStart)) {
            emit(ScanEvent.SafetyBlocked(CleanupStopReason.RATE_LIMITED))
            return@flow
        }
        if (navResult.isFailure) {
            emit(ScanEvent.Error(ScanErrorReason.NAVIGATION_FAILED))
            return@flow
        }

        sleeper.sleep(INITIAL_PAGE_SETTLE_MS)

        val firstSafety = checkPageSafety(config)
        if (renderGoneSince(goneAtStart)) {
            emit(ScanEvent.Error(ScanErrorReason.NAVIGATION_FAILED))
            return@flow
        }
        if (httpRateLimitedSince(rateLimitAtStart)) {
            emit(ScanEvent.SafetyBlocked(CleanupStopReason.RATE_LIMITED))
            return@flow
        }
        firstSafety?.let { blocked ->
            handleSafetySignal(blocked)
            emit(ScanEvent.SafetyBlocked(blocked.stopReason))
            return@flow
        }

        // The profile is a single-page app: the tab bar can render a moment after the page-finished
        // callback, so a missing tab is retried a few times before it counts as a selector failure.
        val tabScript = buildClickRepostsTabScript(config)
        var tabResult = webViewBridge.evaluateJsonString(tabScript)
        var tabAttempt = 1
        while (tabResult.getOrNull().orEmpty().trim() == STATUS_NOT_FOUND &&
            tabAttempt < TAB_FIND_ATTEMPTS &&
            !renderGoneSince(goneAtStart)
        ) {
            sleeper.sleep(TAB_RETRY_MS)
            tabResult = webViewBridge.evaluateJsonString(tabScript)
            tabAttempt += 1
        }
        sleeper.sleep(TAB_SETTLE_MS)
        if (renderGoneSince(goneAtStart)) {
            emit(ScanEvent.Error(ScanErrorReason.NAVIGATION_FAILED))
            return@flow
        }
        if (httpRateLimitedSince(rateLimitAtStart)) {
            emit(ScanEvent.SafetyBlocked(CleanupStopReason.RATE_LIMITED))
            return@flow
        }
        // Without the Reposts tab we would scan the wrong grid and finish with an empty list that
        // wipes the saved one, so a missing tab is a selector failure, not an empty profile.
        if (tabResult.getOrNull().orEmpty().trim() == STATUS_NOT_FOUND) {
            emit(ScanEvent.Error(ScanErrorReason.SELECTOR_MISMATCH))
            return@flow
        }

        val collected = LinkedHashMap<String, RepostItem>()
        var stagnantPasses = 0

        for (pass in 0 until config.maxScrollPasses.coerceAtLeast(1)) {
            val passSafety = checkPageSafety(config)
            if (renderGoneSince(goneAtStart)) {
                emit(ScanEvent.Error(ScanErrorReason.NAVIGATION_FAILED))
                return@flow
            }
            if (httpRateLimitedSince(rateLimitAtStart)) {
                emit(ScanEvent.SafetyBlocked(CleanupStopReason.RATE_LIMITED))
                return@flow
            }
            passSafety?.let { blocked ->
                handleSafetySignal(blocked)
                emit(ScanEvent.SafetyBlocked(blocked.stopReason))
                return@flow
            }

            val evalResult = webViewBridge.evaluateJsonString(buildExtractRepostsScript(config))
            if (renderGoneSince(goneAtStart)) {
                emit(ScanEvent.Error(ScanErrorReason.NAVIGATION_FAILED))
                return@flow
            }
            if (httpRateLimitedSince(rateLimitAtStart)) {
                emit(ScanEvent.SafetyBlocked(CleanupStopReason.RATE_LIMITED))
                return@flow
            }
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
                        // Safe opt-in default: nothing is marked for removal until the user selects it.
                        keepSelected = true,
                        isDemo = false,
                        // Stable secondary sort key: every item of one scan shares `now`.
                        displayOrder = collected.size,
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
            if (httpRateLimitedSince(rateLimitAtStart)) {
                emit(ScanEvent.SafetyBlocked(CleanupStopReason.RATE_LIMITED))
                return@flow
            }
        }

        emit(ScanEvent.Completed(items = collected.values.toList()))
    }

    override suspend fun removeRepost(
        item: RepostItem,
        completedInRun: Int,
        onDelayScheduled: (delaySeconds: Int, isBatchPause: Boolean) -> Unit,
    ): RemovalOutcome {
        if (!webViewBridge.isAttached) {
            return RemovalOutcome.Failed(
                itemId = item.id,
                retryable = true,
                failureKind = RemovalFailureKind.SCRIPT_FAILED,
            )
        }

        val goneAtStart = webViewBridge.renderProcessGoneCount
        val rateLimitAtStart = webViewBridge.httpRateLimitCount
        val config = selectorProvider.getSelectors()

        safetyOrCrash(config, goneAtStart, rateLimitAtStart)?.let { return it }

        val plan = pacingPolicy.nextDelayForAction(completedInRun)
        onDelayScheduled(plan.delaySeconds, plan.isBatchPause)
        sleeper.sleep(plan.delayMillis)

        val navResult = webViewBridge.navigateTo(item.videoUrl)
        if (renderGoneSince(goneAtStart)) return renderGoneOutcome()
        if (httpRateLimitedSince(rateLimitAtStart)) return rateLimitedOutcome()
        if (navResult.isFailure) {
            return RemovalOutcome.Failed(
                itemId = item.id,
                retryable = true,
                failureKind = RemovalFailureKind.SCRIPT_FAILED,
            )
        }
        sleeper.sleep(VIDEO_SETTLE_MS)

        safetyOrCrash(config, goneAtStart, rateLimitAtStart)?.let { return it }

        // The repost button is a toggle: the script clicks it ONLY when the page proves the
        // video is currently reposted, otherwise it would re-repost the video.
        val clickResult = webViewBridge.evaluateJsonString(buildUnrepostClickScript(config))
        if (renderGoneSince(goneAtStart)) return renderGoneOutcome()
        if (httpRateLimitedSince(rateLimitAtStart)) return rateLimitedOutcome()
        val status = clickResult.getOrNull().orEmpty().trim()
        sleeper.sleep(POST_CLICK_SETTLE_MS)

        safetyOrCrash(config, goneAtStart, rateLimitAtStart)?.let { return it }

        if (!status.startsWith("$STATUS_CLICKED:")) {
            // Nothing was clicked. The page told us why in most cases: the video is not reposted
            // anymore (AlreadyRemoved — the list drops it and no quota is charged), the button or
            // its state is missing (non-retryable; feeds the run's consecutive-failure breaker),
            // or the script itself failed (retryable).
            return when (status) {
                STATUS_NOT_REPOSTED -> RemovalOutcome.AlreadyRemoved(itemId = item.id)
                STATUS_NOT_FOUND -> RemovalOutcome.Failed(
                    itemId = item.id,
                    retryable = false,
                    failureKind = RemovalFailureKind.BUTTON_NOT_FOUND,
                )
                STATUS_UNKNOWN_STATE -> RemovalOutcome.Failed(
                    itemId = item.id,
                    retryable = false,
                    failureKind = RemovalFailureKind.STATE_UNREADABLE,
                )
                else -> RemovalOutcome.Failed(
                    itemId = item.id,
                    retryable = true,
                    failureKind = RemovalFailureKind.SCRIPT_FAILED,
                )
            }
        }

        val method = status.substringAfter(':')
        if (method !in STATE_METHODS) {
            return RemovalOutcome.Failed(
                itemId = item.id,
                retryable = false,
                failureKind = RemovalFailureKind.UNVERIFIED,
            )
        }

        // Confirm the click really removed the repost before reporting success.
        var verification = verifyUnrepost(config, method)
        if (verification == VERIFY_STILL_REPOSTED) {
            sleeper.sleep(VERIFY_RETRY_SETTLE_MS)
            verification = verifyUnrepost(config, method)
        }
        if (renderGoneSince(goneAtStart)) return renderGoneOutcome()
        if (httpRateLimitedSince(rateLimitAtStart)) return rateLimitedOutcome()

        return when (verification) {
            VERIFY_REMOVED -> RemovalOutcome.Removed(
                itemId = item.id,
                waitedMillis = plan.delayMillis,
            )
            VERIFY_STILL_REPOSTED -> RemovalOutcome.Failed(
                itemId = item.id,
                retryable = true,
                failureKind = RemovalFailureKind.STILL_REPOSTED,
            )
            else -> RemovalOutcome.Failed(
                itemId = item.id,
                retryable = false,
                failureKind = RemovalFailureKind.UNVERIFIED,
            )
        }
    }

    private fun renderGoneSince(countAtStart: Int): Boolean =
        webViewBridge.renderProcessGoneCount != countAtStart

    private fun httpRateLimitedSince(countAtStart: Int): Boolean =
        webViewBridge.httpRateLimitCount != countAtStart

    /** The page was lost mid-action: stop the run. The item stays in the list for the next run. */
    private fun renderGoneOutcome(): RemovalOutcome =
        RemovalOutcome.SafetyBlocked(CleanupStopReason.WEBVIEW_CRASHED)

    /** TikTok returned HTTP 403/429 during the action: stop the run and trigger cooldown. */
    private fun rateLimitedOutcome(): RemovalOutcome =
        RemovalOutcome.SafetyBlocked(CleanupStopReason.RATE_LIMITED)

    /**
     * Runs the page safety check. A crash or HTTP 403/429 rate-limit signal is reported before the
     * DOM check's result is used, because a blank/error WebView could otherwise be misclassified.
     */
    private suspend fun safetyOrCrash(
        config: DomSelectorConfig,
        countAtStart: Int,
        rateLimitAtStart: Int,
    ): RemovalOutcome? {
        if (renderGoneSince(countAtStart)) return renderGoneOutcome()
        if (httpRateLimitedSince(rateLimitAtStart)) return rateLimitedOutcome()
        val blocked = checkPageSafety(config)
        if (renderGoneSince(countAtStart)) return renderGoneOutcome()
        if (httpRateLimitedSince(rateLimitAtStart)) return rateLimitedOutcome()
        if (blocked != null) {
            handleSafetySignal(blocked)
            return RemovalOutcome.SafetyBlocked(blocked.stopReason)
        }
        return null
    }

    private suspend fun verifyUnrepost(config: DomSelectorConfig, method: String): String =
        webViewBridge
            .evaluateJsonString(buildUnrepostVerifyScript(config, method))
            .getOrNull()
            .orEmpty()
            .trim()

    private suspend fun checkPageSafety(config: DomSelectorConfig): SafetySignal.Blocked? {
        val url = webViewBridge.currentUrl()
        val probeJson = webViewBridge.evaluateJsonString(buildPageSafetyProbeScript(config)).getOrNull()
        val probe = parseSafetyProbe(probeJson)
        return captchaDetector.inspect(
            url = url,
            domProbe = probe,
            config = config,
        ) as? SafetySignal.Blocked
    }

    /**
     * The probe script resolves safety signatures inside the page itself and returns only the
     * verdict. This replaces the old text-snapshot approach (first 80 `[id]/[data-e2e]` elements +
     * first 2000 characters): TikTok appends the captcha widget at the end of a long page, so the
     * snapshot routinely missed it and the run could keep acting through an open captcha.
     */
    private fun parseSafetyProbe(rawJson: String?): DomSafetyProbe? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            json.decodeFromString<DomSafetyProbe>(rawJson)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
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
        // Three strategies, most to least precise, so a TikTok markup change does not kill scanning:
        // 1) the configured CSS selectors, 2) any tab-like element whose aria-label / title /
        // data-e2e / id says "repost", 3) the position inside the profile's icon-only tab bar
        // (videos, [private], reposts, favorites, liked: reposts is 3rd with the owner's private
        // tab, 2nd without it). The result is CLICKED[:how] or exactly NOT_FOUND.
        return """
            (function() {
              const selectors = $selectorsJson;
              function activate(el, how) {
                const target = el.closest("[role='tab'],button,a") || el;
                target.click();
                return "CLICKED:" + how;
              }
              for (const s of selectors) {
                let el = null;
                try { el = document.querySelector(s); } catch (e) { el = null; }
                if (el) return activate(el, "selector");
              }

              const labelPattern = /repost|إعادة\s*النشر|إعادة\s*نشر/i;
              const attrNames = ["aria-label", "title", "data-e2e", "data-testid", "id"];
              const labelled = Array.from(document.querySelectorAll(
                "[role='tab'],[aria-label],[title],[data-e2e],[data-testid]"
              )).find(function(el) {
                if (el.querySelector("a[href*='/video/']")) return false;
                if (el.tagName === "A" && el.href && el.href.indexOf("/video/") >= 0) return false;
                if ((el.innerText || "").trim().length > 40) return false;
                return attrNames.some(function(a) { return labelPattern.test(el.getAttribute(a) || ""); });
              });
              if (labelled) return activate(labelled, "label");

              function isIconOnly(el) {
                return !!el.querySelector("svg") && (el.innerText || "").trim().length < 3;
              }
              function isVisible(el) {
                const r = el.getBoundingClientRect();
                return r.width > 0 && r.height > 0;
              }
              let tabs = Array.from(document.querySelectorAll("[role='tab']")).filter(isVisible);
              if (tabs.length < 3) {
                tabs = [];
                const containers = Array.from(document.querySelectorAll("div,ul,nav,section"));
                for (const c of containers) {
                  const kids = Array.from(c.children);
                  if (kids.length >= 4 && kids.length <= 6 && kids.every(isIconOnly) && kids.every(isVisible)) {
                    tabs = kids;
                    break;
                  }
                }
              }
              if (tabs.length >= 3) {
                const index = tabs.length >= 5 ? 2 : 1;
                return activate(tabs[index], "position");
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
              if (nodes.length === 0) {
                // Markup changed: fall back to every video link on the (already opened) tab.
                const seenHrefs = new Set();
                nodes = Array.from(document.querySelectorAll($linkSel)).filter(function(a) {
                  if (!a.href || seenHrefs.has(a.href)) return false;
                  seenHrefs.add(a.href);
                  return true;
                });
              }
              const items = [];
              for (const node of nodes) {
                const link = node.matches($linkSel) ? node : node.querySelector($linkSel);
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
        val repostedJson = json.encodeToString(
            ListSerializer(String.serializer()),
            config.repostedStateSelectors,
        )
        return """
            /* UNREPOST_CLICK */
            (function() {
              const selectors = $selectorsJson;
              const repostedSelectors = $repostedJson;
              $REPOST_STATE_HELPERS_JS
              const el = resolveButton(selectors);
              if (!el) return "$STATUS_NOT_FOUND";
              const target = el.closest("button,[role='button']") || el;

              // aria-pressed is authoritative when the page provides it.
              const aria = stateBy("aria", el, target, repostedSelectors, false);
              if (aria === true) { target.click(); return "$STATUS_CLICKED:aria"; }
              if (aria === false) return "$STATUS_NOT_REPOSTED";

              const label = stateBy("label", el, target, repostedSelectors, false);
              if (label === true) { target.click(); return "$STATUS_CLICKED:label"; }

              const sel = stateBy("selector", el, target, repostedSelectors, false);
              if (sel === true) { target.click(); return "$STATUS_CLICKED:selector"; }

              if (label === false) return "$STATUS_NOT_REPOSTED";
              return "$STATUS_UNKNOWN_STATE";
            })();
        """.trimIndent()
    }

    private fun buildUnrepostVerifyScript(config: DomSelectorConfig, method: String): String {
        val selectorsJson = json.encodeToString(
            ListSerializer(String.serializer()),
            config.unrepostButtonSelectors,
        )
        val repostedJson = json.encodeToString(
            ListSerializer(String.serializer()),
            config.repostedStateSelectors,
        )
        val methodJson = json.encodeToString(String.serializer(), method)
        return """
            /* UNREPOST_VERIFY */
            (function() {
              const selectors = $selectorsJson;
              const repostedSelectors = $repostedJson;
              const method = $methodJson;
              $REPOST_STATE_HELPERS_JS
              const el = resolveButton(selectors);
              if (!el) return "$VERIFY_UNVERIFIED";
              const target = el.closest("button,[role='button']") || el;
              const st = stateBy(method, el, target, repostedSelectors, true);
              if (st === true) return "$VERIFY_STILL_REPOSTED";
              if (st === false) return "$VERIFY_REMOVED";
              return "$VERIFY_UNVERIFIED";
            })();
        """.trimIndent()
    }

    /**
     * Builds the page-probe script. It returns a JSON object holding the FIRST matching signature
     * of each category (null when none matched). Matching rules, per category:
     *  - captcha signatures: CSS-selector variants, then UI-container text, then full body text.
     *    Missing a captcha is the worst outcome, so text there may match anywhere.
     *  - rate-limit and session-expired signatures: selector variants and UI-container text only —
     *    never video captions or comments, which can contain the same words by coincidence.
     */
    private fun buildPageSafetyProbeScript(config: DomSelectorConfig): String {
        val captchaJson = json.encodeToString(
            ListSerializer(String.serializer()),
            config.captchaDomSignatures,
        )
        val rateJson = json.encodeToString(
            ListSerializer(String.serializer()),
            config.rateLimitSignatures,
        )
        val expiredJson = json.encodeToString(
            ListSerializer(String.serializer()),
            config.sessionExpiredDomSignatures,
        )
        return """
            /* PAGE_SAFETY_PROBE */
            (function() {
              const UI_TEXT_SCOPE = $uiTextScopeJson;
              function variantSelectors(sig) {
                const safe = sig.replace(/'/g, "");
                return [safe, "#" + safe, "." + safe,
                  "[id*='" + safe + "']", "[class*='" + safe + "']",
                  "[data-e2e*='" + safe + "']", "[data-e2e='" + safe + "']"];
              }
              function matchesAnySelector(sig) {
                for (const sel of variantSelectors(sig)) {
                  try { if (document.querySelector(sel)) return true; } catch (e) {}
                }
                return false;
              }
              function matchesScopedText(sig) {
                const needle = sig.toLowerCase();
                if (!needle) return false;
                try {
                  const nodes = document.querySelectorAll(UI_TEXT_SCOPE);
                  for (const node of nodes) {
                    const text = (node.innerText || node.textContent || "").toLowerCase();
                    if (text && text.indexOf(needle) !== -1) return true;
                  }
                } catch (e) {}
                return false;
              }
              function fullBodyTextHas(sig) {
                const body = document.body;
                if (!body) return false;
                return (body.innerText || "").toLowerCase().indexOf(sig.toLowerCase()) !== -1;
              }
              function findMatch(sigs, allowFullText) {
                for (const sig of sigs) {
                  const s = (sig || "").trim();
                  if (!s) continue;
                  if (matchesAnySelector(s) || matchesScopedText(s) || (allowFullText && fullBodyTextHas(s))) return s;
                }
                return null;
              }
              const captchaSigs = $captchaJson;
              const rateSigs = $rateJson;
              const expiredSigs = $expiredJson;
              return JSON.stringify({
                captchaSignature: findMatch(captchaSigs, true),
                rateLimitSignature: findMatch(rateSigs, false),
                sessionExpiredSignature: findMatch(expiredSigs, false)
              });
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

    /**
     * Elements whose text may legitimately announce rate limiting, a login prompt or a captcha
     * widget: dialogs, alerts, toasts, banners, and elements whose own class/id/data-e2e mention
     * captcha, verify, login or dialog/toast. Video captions and comments are deliberately NOT in
     * this scope, so a caption written by another user cannot stop a run.
     */
    private val uiTextScopeJson: String = Json.encodeToString(
        String.serializer(),
        UI_TEXT_SCOPE_SELECTOR,
    )

    private companion object {
        const val UNKNOWN_HANDLE = "@tiktok"
        const val STATUS_CLICKED = "CLICKED"
        const val STATUS_NOT_FOUND = "NOT_FOUND"
        const val STATUS_NOT_REPOSTED = "NOT_REPOSTED"
        const val STATUS_UNKNOWN_STATE = "UNKNOWN_STATE"
        const val VERIFY_REMOVED = "REMOVED"
        const val VERIFY_STILL_REPOSTED = "STILL_REPOSTED"
        const val VERIFY_UNVERIFIED = "UNVERIFIED"
        val STATE_METHODS = setOf("aria", "label", "selector")
        const val VERIFY_RETRY_SETTLE_MS = 1_500L
        const val MAX_STAGNANT_PASSES = 2
        const val INITIAL_PAGE_SETTLE_MS = 1_500L
        const val TAB_SETTLE_MS = 1_200L
        const val TAB_FIND_ATTEMPTS = 4
        const val TAB_RETRY_MS = 1_500L
        const val SCROLL_SETTLE_MS = 1_000L
        const val VIDEO_SETTLE_MS = 1_200L
        const val POST_CLICK_SETTLE_MS = 800L

        /**
         * Elements whose text may legitimately announce rate limiting, a login prompt or a captcha
         * widget: dialogs, alerts, toasts, banners, and elements whose own class/id/data-e2e
         * mention captcha, verify, login or dialog/toast. Video captions and comments are
         * deliberately NOT in this scope, so a caption written by another user cannot stop a run.
         */
        const val UI_TEXT_SCOPE_SELECTOR =
            "[role='dialog'],[role='alertdialog'],[role='alert'],[role='status'],[role='banner']," +
                "[class*='captcha'],[class*='Captcha'],[class*='verify'],[class*='Verify']," +
                "[class*='dialog'],[class*='Dialog'],[class*='modal'],[class*='Modal']," +
                "[class*='toast'],[class*='Toast'],[class*='login'],[class*='Login']," +
                "[id*='captcha'],[id*='login'],[id*='Login'],[id*='verify'],[id*='Verify']," +
                "[data-e2e*='captcha'],[data-e2e*='verify'],[data-e2e*='toast']," +
                "[data-e2e*='login'],[data-e2e*='Login']"

        /**
         * Shared JS helpers. stateBy() returns true (reposted), false (not reposted) or null
         * (cannot tell) using one detection method:
         *  - "aria": aria-pressed on the button or its inner element
         *  - "label": aria-label ("Remove repost" => reposted, plain "Repost" => not reposted)
         *  - "selector": the element/ancestor matches one of repostedStateSelectors
         * With missIsFalse, a "selector" miss means false (used after the click to confirm the change).
         */
        const val REPOST_STATE_HELPERS_JS = """
            function resolveButton(list) {
              for (const s of list) {
                let found = null;
                try { found = document.querySelector(s); } catch (e) { found = null; }
                if (found) return found;
              }
              return null;
            }
            function stateBy(method, el, target, repostedSelectors, missIsFalse) {
              if (method === "aria") {
                for (const node of [el, target]) {
                  const p = node.getAttribute("aria-pressed");
                  if (p === "true") return true;
                  if (p === "false") return false;
                }
                return null;
              }
              if (method === "label") {
                const label = ((el.getAttribute("aria-label") || "") + " " +
                  (target.getAttribute("aria-label") || "")).toLowerCase();
                if (/remove|undo|unrepost|إزالة|إلغاء/.test(label)) return true;
                if (/repost|إعادة/.test(label)) return false;
                return null;
              }
              for (const s of repostedSelectors) {
                try {
                  if (el.matches(s) || target.matches(s) || el.closest(s)) return true;
                } catch (e) {}
              }
              return missIsFalse ? false : null;
            }
        """

        const val SCROLL_DOWN_SCRIPT = """
            (function() {
              window.scrollBy(0, Math.round(window.innerHeight * 0.85));
              return "SCROLLED";
            })();
        """
    }
}
