package com.repostzap.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class RepostZapSpacing(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val xxl: Dp = 48.dp,
    val minTouchTarget: Dp = 48.dp,
    val borderThin: Dp = 1.dp,
)

@Immutable
data class RepostZapMotion(
    val fastMs: Int = 180,
    val standardMs: Int = 240,
    val emphasizedMs: Int = 280,
)

val LocalRepostZapSpacing = staticCompositionLocalOf { RepostZapSpacing() }
val LocalRepostZapMotion = staticCompositionLocalOf { RepostZapMotion() }
