package com.hiosdra.hreader.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import com.hiosdra.hreader.presentation.theme.Motion
import com.hiosdra.hreader.presentation.theme.MotionDuration
import kotlinx.coroutines.delay

private const val REVEAL_TIMEOUT_MILLIS = 600L

@Composable
internal fun Modifier.revealWhen(ready: Boolean): Modifier {
    val veil = remember { Animatable(if (MotionDuration.areAnimationsEnabled()) 1f else 0f) }
    val veilColor = MaterialTheme.colorScheme.surface
    LaunchedEffect(ready) {
        if (!ready) delay(REVEAL_TIMEOUT_MILLIS)
        veil.animateTo(0f, Motion.standard())
    }
    return drawWithContent {
        drawContent()
        if (veil.value > 0f) drawRect(veilColor, alpha = veil.value)
    }
}
