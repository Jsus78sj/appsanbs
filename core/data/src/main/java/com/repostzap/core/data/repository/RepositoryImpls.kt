package com.repostzap.core.data.repository

import com.repostzap.core.data.di.IoDispatcher
import com.repostzap.core.data.export.CsvExporter
import com.repostzap.core.data.local.datastore.QuotaPreferencesDataSource
import com.repostzap.core.data.local.db.CleanupHistoryDao
import com.repostzap.core.data.local.db.ScannedRepostDao
import com.repostzap.core.data.local.db.toDomain
import com.repostzap.core.data.local.db.toEntity
import com.repostzap.core.data.quota.QuotaConsumeResult
import com.repostzap.core.data.quota.QuotaPolicyEngine
import com.repostzap.core.data.quota.TimeProvider
import com.repostzap.core.model.CleanupLogEntry
import com.repostzap.core.model.CleanupRun
import com.repostzap.core.model.QuotaSnapshot
import com.repostzap.core.model.RepostItem
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class DefaultScannedRepostRepository @Inject constructor(
    private val dao: ScannedRepostDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ScannedRepostRepository {

    override fun observeScannedReposts(): Flow<List<RepostItem>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun getMarkedForRemoval(): List<RepostItem> = withContext(ioDispatcher) {
        dao.getMarkedForRemoval().map { it.toDomain() }
    }

    override suspend fun replaceScannedReposts(items: List<RepostItem>) = withContext(ioDispatcher) {
        // Preserves keep_selected for ids the user already reviewed (see the DAO's doc).
        dao.replaceAllPreservingSelection(items.map { it.toEntity() })
    }

    override suspend fun setKeepSelected(id: String, keepSelected: Boolean) = withContext(ioDispatcher) {
        dao.setKeepSelected(id, keepSelected)
    }

    override suspend fun setAllKeepSelected(keepSelected: Boolean) = withContext(ioDispatcher) {
        dao.setAllKeepSelected(keepSelected)
    }

    override suspend fun removeItemsByIds(ids: List<String>) = withContext(ioDispatcher) {
        if (ids.isNotEmpty()) {
            dao.deleteByIds(ids)
        }
    }

    override suspend fun clearAll() = withContext(ioDispatcher) {
        dao.clearAll()
    }
}

@Singleton
class DefaultCleanupHistoryRepository @Inject constructor(
    private val dao: CleanupHistoryDao,
    private val csvExporter: CsvExporter,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : CleanupHistoryRepository {

    override fun observeRuns(): Flow<List<CleanupRun>> =
        dao.observeRuns().map { entities -> entities.map { it.toDomain() } }

    override fun observeLiveRemovedTotal(): Flow<Int> = dao.observeLiveRemovedTotal()

    override fun observeAllRemovedTotal(): Flow<Int> = dao.observeAllRemovedTotal()

    override suspend fun saveRunWithEntries(
        run: CleanupRun,
        entries: List<CleanupLogEntry>,
    ) = withContext(ioDispatcher) {
        dao.saveRunWithEntries(
            run = run.toEntity(),
            entries = entries.map { it.toEntity() },
        )
    }

    override suspend fun exportAllToCsv(outputStream: OutputStream): Int = withContext(ioDispatcher) {
        val entries = dao.getAllLogEntries().map { it.toDomain() }
        csvExporter.writeCsv(entries, outputStream)
        entries.size
    }

    override suspend fun clearAllHistory() = withContext(ioDispatcher) {
        dao.clearAllHistory()
    }
}

@Singleton
class DefaultQuotaRepository @Inject constructor(
    private val preferences: QuotaPreferencesDataSource,
    private val policyEngine: QuotaPolicyEngine,
    private val timeProvider: TimeProvider,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : QuotaRepository {

    override fun observeQuota(): Flow<QuotaSnapshot> = preferences.ledgerFlow.map { state ->
        policyEngine.toSnapshot(
            state = state,
            currentEpochDay = timeProvider.currentLocalEpochDay(),
            nowEpochMillis = timeProvider.nowEpochMillis(),
        )
    }

    override fun observeDemoMode(): Flow<Boolean> = preferences.isDemoModeFlow

    override suspend fun setDemoMode(enabled: Boolean) = withContext(ioDispatcher) {
        preferences.setDemoMode(enabled)
    }

    override suspend fun getSnapshot(): QuotaSnapshot = withContext(ioDispatcher) {
        val ledger = preferences.getCurrentLedger()
        policyEngine.toSnapshot(
            state = ledger,
            currentEpochDay = timeProvider.currentLocalEpochDay(),
            nowEpochMillis = timeProvider.nowEpochMillis(),
        )
    }

    override suspend fun consumeDailyQuota(): QuotaConsumeResult = withContext(ioDispatcher) {
        val day = timeProvider.currentLocalEpochDay()
        val now = timeProvider.nowEpochMillis()
        lateinit var outcome: QuotaConsumeResult
        preferences.updateLedger { current ->
            val result = policyEngine.consumeOne(current, day, now)
            outcome = result
            when (result) {
                is QuotaConsumeResult.Allowed -> result.updatedState
                is QuotaConsumeResult.Blocked -> policyEngine.reconcile(current, day, now)
            }
        }
        outcome
    }

    override suspend fun recordCleanSessionCompletion(
        removedCount: Int,
        isDemo: Boolean,
    ) {
        withContext(ioDispatcher) {
            val day = timeProvider.currentLocalEpochDay()
            val now = timeProvider.nowEpochMillis()
            preferences.updateLedger { current ->
                policyEngine.recordCleanSessionCompletion(
                    state = current,
                    removedInSession = removedCount,
                    isDemo = isDemo,
                    currentEpochDay = day,
                    nowEpochMillis = now,
                )
            }
        }
    }

    override suspend fun recordSafetyIncident(isCaptcha: Boolean) {
        withContext(ioDispatcher) {
            val now = timeProvider.nowEpochMillis()
            preferences.updateLedger { current ->
                policyEngine.recordSafetyIncident(
                    state = current,
                    isCaptcha = isCaptcha,
                    nowEpochMillis = now,
                )
            }
        }
    }

    override suspend fun clearCaptchaPause() {
        withContext(ioDispatcher) {
            preferences.updateLedger { current ->
                policyEngine.clearCaptchaPause(current)
            }
        }
    }

    override fun millisUntilMidnightReset(): Long = timeProvider.millisUntilLocalMidnight()
}

@Singleton
class LocalReferralRepository @Inject constructor(
    private val preferences: QuotaPreferencesDataSource,
    private val policyEngine: QuotaPolicyEngine,
    private val timeProvider: TimeProvider,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ReferralRepository {

    override fun observeQuotaWithReferrals(): Flow<QuotaSnapshot> =
        preferences.ledgerFlow.map { state ->
            policyEngine.toSnapshot(
                state = state,
                currentEpochDay = timeProvider.currentLocalEpochDay(),
                nowEpochMillis = timeProvider.nowEpochMillis(),
            )
        }

    override suspend fun recordVerifiedReferralLocalStub(): QuotaSnapshot = withContext(ioDispatcher) {
        val day = timeProvider.currentLocalEpochDay()
        val now = timeProvider.nowEpochMillis()
        val updated = preferences.updateLedger { current ->
            policyEngine.applyVerifiedReferrals(
                state = current,
                verifiedCount = current.verifiedReferralCount + 1,
            )
        }
        policyEngine.toSnapshot(updated, day, now)
    }
}
