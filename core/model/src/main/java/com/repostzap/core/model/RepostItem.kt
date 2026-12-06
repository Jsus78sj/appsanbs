package com.repostzap.core.model

data class RepostItem(
    val id: String,
    val videoUrl: String,
    val authorHandle: String,
    val caption: String,
    val thumbnailUrl: String?,
    val scannedAtEpochMillis: Long,
    val keepSelected: Boolean = true,
    val isDemo: Boolean = false,
    /**
     * Position in the scan's encounter order. All items found in one scan share the same
     * scannedAt timestamp, so this is the secondary (stable) sort key for the saved list.
     */
    val displayOrder: Int = 0,
) {
    val markedForRemoval: Boolean
        get() = !keepSelected
}
