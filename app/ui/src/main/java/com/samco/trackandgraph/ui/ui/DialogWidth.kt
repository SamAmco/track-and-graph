package com.samco.trackandgraph.ui.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Shared width policies: ordinary prompts stay standard; substantial forms and pickers expand. */
enum class DialogWidth {
    Standard,
    Expanded;

    internal fun widthFor(availableWidth: Dp): Dp? = when (this) {
        Standard -> null
        Expanded -> (availableWidth.coerceAtLeast(0.dp) * 0.9f).coerceAtMost(560.dp)
    }
}

/**
 * Applies the shared surface width, excluding unsafe horizontal window insets.
 * Custom Dialog hosts must also disable platform-default width for [DialogWidth.Expanded].
 * This deliberately does not change height, keyboard handling, or window animation behaviour.
 */
@Composable
fun Modifier.dialogWidth(policy: DialogWidth): Modifier {
    if (policy == DialogWidth.Standard) return this
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val insets = WindowInsets.safeDrawing
    val availableWidth = with(density) {
        (LocalWindowInfo.current.containerSize.width -
            insets.getLeft(this, layoutDirection) - insets.getRight(this, layoutDirection)).toDp()
    }
    return width(checkNotNull(policy.widthFor(availableWidth)))
}
