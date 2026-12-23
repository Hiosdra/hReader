package com.hiosdra.hreader.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.presentation.theme.Motion
import com.hiosdra.hreader.presentation.theme.MotionDuration

private const val COMPLETION_START_SCALE = 0.7f

@Composable
internal fun CompletionMark(modifier: Modifier = Modifier) {
    val progress = remember { Animatable(if (MotionDuration.areAnimationsEnabled()) 0f else 1f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, Motion.enter(MotionDuration.SCREEN, delayMillis = MotionDuration.EXIT))
    }
    Box(
        modifier = modifier
            .size(72.dp)
            .graphicsLayer {
                val scale = COMPLETION_START_SCALE + (1f - COMPLETION_START_SCALE) * progress.value
                scaleX = scale
                scaleY = scale
                alpha = progress.value
            }
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.Done,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(36.dp)
        )
    }
}
