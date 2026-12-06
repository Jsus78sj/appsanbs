package com.repostzap.core.session.engine

import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.RepostItem
import com.repostzap.core.session.pacing.PacingSleeper
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

@Singleton
class FakeDemoSessionEngine(
    private val sleeper: PacingSleeper,
    private val scanStepDelayMillis: Long = DEFAULT_SCAN_STEP_DELAY_MS,
    private val removeStepDelayMillis: Long = DEFAULT_REMOVE_STEP_DELAY_MS,
    private val simulateCaptchaAtCompletedIndex: Int? = null,
) : RepostSessionEngine {

    @Inject
    constructor(sleeper: PacingSleeper) : this(
        sleeper = sleeper,
        scanStepDelayMillis = DEFAULT_SCAN_STEP_DELAY_MS,
        removeStepDelayMillis = DEFAULT_REMOVE_STEP_DELAY_MS,
        simulateCaptchaAtCompletedIndex = null,
    )

    override val isDemoEngine: Boolean = true

    override fun scanReposts(): Flow<ScanEvent> = flow {
        val allItems = buildDemoItems()
        val accumulated = mutableListOf<RepostItem>()

        for (batch in allItems.chunked(BATCH_EMIT_SIZE)) {
            sleeper.sleep(scanStepDelayMillis)
            accumulated.addAll(batch)
            emit(
                ScanEvent.Progress(
                    foundCount = accumulated.size,
                    items = accumulated.toList(),
                ),
            )
        }
        emit(ScanEvent.Completed(items = accumulated.toList()))
    }

    override suspend fun removeRepost(
        item: RepostItem,
        completedInRun: Int,
        onDelayScheduled: (delaySeconds: Int, isBatchPause: Boolean) -> Unit,
    ): RemovalOutcome {
        if (simulateCaptchaAtCompletedIndex != null &&
            completedInRun == simulateCaptchaAtCompletedIndex
        ) {
            return RemovalOutcome.SafetyBlocked(CleanupStopReason.CAPTCHA_DETECTED)
        }

        val delaySeconds = ((removeStepDelayMillis + 500L) / 1_000L).toInt().coerceAtLeast(1)
        onDelayScheduled(delaySeconds, false)
        sleeper.sleep(removeStepDelayMillis)

        return RemovalOutcome.Removed(
            itemId = item.id,
            waitedMillis = removeStepDelayMillis,
        )
    }

    private fun buildDemoItems(): List<RepostItem> {
        val baseTime = System.currentTimeMillis()
        return listOf(
            demoItem("demo_01", "@design.daily", "مقطع قصير عن توازن الألوان وتباين النصوص في الواجهات", baseTime - 1_000L),
            demoItem("demo_02", "@minimal.desk", "Clean desk lighting setup under 5 minutes", baseTime - 2_000L),
            demoItem("demo_03", "@tech.mobile", "أدوات تطوير خفيفة تعمل مباشرة من الهاتف", baseTime - 3_000L),
            demoItem("demo_04", "@daily.coffee", "طريقة تحضير قهوة مقطرة سريعة صباحاً", baseTime - 4_000L),
            demoItem("demo_05", "@ui.craft", "Why flat tonal surfaces beat heavy drop shadows", baseTime - 5_000L),
            demoItem("demo_06", "@quick.clips", "مقطع عشوائي أُعيد نشره بالخطأ قبل أسابيع", baseTime - 6_000L),
            demoItem("demo_07", "@study.focus", "تقنية بومودورو مع فواصل هادئة للمذاكرة", baseTime - 7_000L),
            demoItem("demo_08", "@arch.sketch", "Fast perspective drawing tips for beginners", baseTime - 8_000L),
            demoItem("demo_09", "@print.lab", "اختيار ورق الطباعة القطني وتنسيق الألوان", baseTime - 9_000L),
            demoItem("demo_10", "@sound.loop", "Ambient rain loop for deep evening work", baseTime - 10_000L),
            demoItem("demo_11", "@random.meme", "مقطع قديم لم تعد ترغب بظهوره في بروفايلك", baseTime - 11_000L),
            demoItem("demo_12", "@clean.feed", "Keep your TikTok profile focused on your own posts", baseTime - 12_000L),
        )
    }

    private fun demoItem(
        id: String,
        handle: String,
        caption: String,
        scannedAt: Long,
    ): RepostItem = RepostItem(
        id = id,
        videoUrl = "https://www.tiktok.com/$handle/video/$id",
        authorHandle = handle,
        caption = caption,
        thumbnailUrl = null,
        scannedAtEpochMillis = scannedAt,
        // Safe opt-in default matching live scans: nothing is marked for removal until selected.
        keepSelected = true,
        isDemo = true,
    )

    companion object {
        private const val BATCH_EMIT_SIZE = 4
        const val DEFAULT_SCAN_STEP_DELAY_MS = 350L
        const val DEFAULT_REMOVE_STEP_DELAY_MS = 1_200L
    }
}
