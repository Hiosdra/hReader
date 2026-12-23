package com.hiosdra.hreader.presentation.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp

internal val ReadableMaxWidth = 760.dp

@Composable
internal fun ReadableWidth(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    content: @Composable (PaddingValues) -> Unit
) {
    BoxWithConstraints(modifier) {
        val direction = LocalLayoutDirection.current
        val margin = readableMargin(maxWidth)
        content(
            PaddingValues(
                start = contentPadding.calculateStartPadding(direction) + margin,
                top = contentPadding.calculateTopPadding(),
                end = contentPadding.calculateEndPadding(direction) + margin,
                bottom = contentPadding.calculateBottomPadding()
            )
        )
    }
}

internal fun readableMargin(available: Dp): Dp = ((available - ReadableMaxWidth) / 2).coerceAtLeast(0.dp)
