package com.repostzap.core.model

data class RepostItem(
    val id: String,
    val videoUrl: String,
    val authorHandle: String,
    val caption: String,
    val thumbnailUrl: String?,
    val scannedAtEpochMillis: Long,
    val keepSelected: Boolean = false,
    val isDemo: Boolean = false,
) {
    val markedForRemoval: Boolean
        get() = !keepSelected
}
