package com.repostzap.core.data.repository

import com.repostzap.core.data.quota.QuotaConsumeResult
import com.repostzap.core.model.CleanupLogEntry
import com.repostzap.core.model.CleanupRun
import com.repostzap.core.model.QuotaSnapshot
import com.repostzap.core.model.RepostItem
import java.io.OutputStream
import kotlinx.coroutines.flow.Flow

interface ScannedRepostRepository {
    fun observeScannedReposts(): Flow<List<RepostItem>>
    suspend fun getMarkedForRemoval(): List<RepostItem>
    suspend fun replaceScannedReposts(items: List<RepostItem>)
    suspend fun setKeepSelected(id: String, keepSelected: Boolean)
    suspend fun setAllKeepSelected(keepSelected: Boolean)
    suspend fun removeItemsByIds(ids: List<String>)
    suspend fun clearAll()
}

interface CleanupHistoryRepository {
    fun observeRuns(): Flow<List<CleanupRun>>
    fun observeLiveRemovedTotal(): Flow<Int>
    fun observeAllRemovedTotal(): Flow<Int>
    suspend fun saveRunWithEntries(run: CleanupRun, entries: List<CleanupLogEntry>)
    suspend fun exportAllToCsv(outputStream: OutputStream): Int
    suspend fun clearAllHistory()
}

interface QuotaRepository {
    fun observeQuota(): Flow<QuotaSnapshot>
    fun observeDemoMode(): Flow<Boolean>
    suspend fun setDemoMode(enabled: Boolean)
    suspend fun getSnapshot(): QuotaSnapshot
    suspend fun consumeDailyQuota(): QuotaConsumeResult
    suspend fun recordCleanSessionCompletion(removedCount: Int, isDemo: Boolean)
    suspend fun recordSafetyIncident(isCaptcha: Boolean)
    suspend fun clearCaptchaPause()
    fun millisUntilMidnightReset(): Long
}

interface ReferralRepository {
    fun observeQuotaWithReferrals(): Flow<QuotaSnapshot>
    suspend fun recordVerifiedReferralLocalStub(): QuotaSnapshot
}
