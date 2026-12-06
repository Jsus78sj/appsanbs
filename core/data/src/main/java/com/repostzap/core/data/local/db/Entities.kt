package com.repostzap.core.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.repostzap.core.model.CleanupEntryStatus
import com.repostzap.core.model.CleanupLogEntry
import com.repostzap.core.model.CleanupRun
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.RepostItem

@Entity(tableName = "scanned_reposts")
data class ScannedRepostEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "video_url") val videoUrl: String,
    @ColumnInfo(name = "author_handle") val authorHandle: String,
    @ColumnInfo(name = "caption") val caption: String,
    @ColumnInfo(name = "thumbnail_url") val thumbnailUrl: String?,
    @ColumnInfo(name = "scanned_at") val scannedAtEpochMillis: Long,
    @ColumnInfo(name = "keep_selected") val keepSelected: Boolean,
    @ColumnInfo(name = "is_demo") val isDemo: Boolean,
    @ColumnInfo(name = "display_order") val displayOrder: Int = 0,
)

@Entity(tableName = "cleanup_runs")
data class CleanupRunEntity(
    @PrimaryKey @ColumnInfo(name = "run_id") val runId: String,
    @ColumnInfo(name = "started_at") val startedAtEpochMillis: Long,
    @ColumnInfo(name = "finished_at") val finishedAtEpochMillis: Long?,
    @ColumnInfo(name = "planned_count") val plannedCount: Int,
    @ColumnInfo(name = "removed_count") val removedCount: Int,
    @ColumnInfo(name = "failed_count") val failedCount: Int,
    @ColumnInfo(name = "stop_reason") val stopReason: String,
    @ColumnInfo(name = "is_demo") val isDemo: Boolean,
)

@Entity(
    tableName = "cleanup_log_entries",
    foreignKeys = [
        ForeignKey(
            entity = CleanupRunEntity::class,
            parentColumns = ["run_id"],
            childColumns = ["run_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["run_id"])],
)
data class CleanupLogEntryEntity(
    @PrimaryKey @ColumnInfo(name = "entry_id") val entryId: String,
    @ColumnInfo(name = "run_id") val runId: String,
    @ColumnInfo(name = "video_id") val videoId: String,
    @ColumnInfo(name = "video_url") val videoUrl: String,
    @ColumnInfo(name = "author_handle") val authorHandle: String,
    @ColumnInfo(name = "caption") val caption: String,
    @ColumnInfo(name = "removed_at") val removedAtEpochMillis: Long,
    @ColumnInfo(name = "status") val status: String,
)

internal fun ScannedRepostEntity.toDomain(): RepostItem = RepostItem(
    id = id,
    videoUrl = videoUrl,
    authorHandle = authorHandle,
    caption = caption,
    thumbnailUrl = thumbnailUrl,
    scannedAtEpochMillis = scannedAtEpochMillis,
    keepSelected = keepSelected,
    isDemo = isDemo,
    displayOrder = displayOrder,
)

internal fun RepostItem.toEntity(): ScannedRepostEntity = ScannedRepostEntity(
    id = id,
    videoUrl = videoUrl,
    authorHandle = authorHandle,
    caption = caption,
    thumbnailUrl = thumbnailUrl,
    scannedAtEpochMillis = scannedAtEpochMillis,
    keepSelected = keepSelected,
    isDemo = isDemo,
    displayOrder = displayOrder,
)

internal fun CleanupRunEntity.toDomain(): CleanupRun = CleanupRun(
    runId = runId,
    startedAtEpochMillis = startedAtEpochMillis,
    finishedAtEpochMillis = finishedAtEpochMillis,
    plannedCount = plannedCount,
    removedCount = removedCount,
    failedCount = failedCount,
    stopReason = runCatching { CleanupStopReason.valueOf(stopReason) }
        .getOrDefault(CleanupStopReason.USER_STOPPED),
    isDemo = isDemo,
)

internal fun CleanupRun.toEntity(): CleanupRunEntity = CleanupRunEntity(
    runId = runId,
    startedAtEpochMillis = startedAtEpochMillis,
    finishedAtEpochMillis = finishedAtEpochMillis,
    plannedCount = plannedCount,
    removedCount = removedCount,
    failedCount = failedCount,
    stopReason = stopReason.name,
    isDemo = isDemo,
)

internal fun CleanupLogEntryEntity.toDomain(): CleanupLogEntry = CleanupLogEntry(
    entryId = entryId,
    runId = runId,
    videoId = videoId,
    videoUrl = videoUrl,
    authorHandle = authorHandle,
    caption = caption,
    removedAtEpochMillis = removedAtEpochMillis,
    status = runCatching { CleanupEntryStatus.valueOf(status) }
        .getOrDefault(CleanupEntryStatus.REMOVED),
)

internal fun CleanupLogEntry.toEntity(): CleanupLogEntryEntity = CleanupLogEntryEntity(
    entryId = entryId,
    runId = runId,
    videoId = videoId,
    videoUrl = videoUrl,
    authorHandle = authorHandle,
    caption = caption,
    removedAtEpochMillis = removedAtEpochMillis,
    status = status.name,
)
