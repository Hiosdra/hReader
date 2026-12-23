package com.hiosdra.hreader.presentation.article

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import coil3.ImageLoader as CoilImageLoader
import com.hiosdra.hreader.core.application.port.out.ArticleImageLoader
import com.hiosdra.hreader.core.application.port.out.RemoteResourcePolicy
import com.hiosdra.hreader.presentation.components.OfflineAwareImage
import com.hiosdra.hreader.presentation.theme.Motion
import com.hiosdra.hreader.presentation.theme.MotionDuration
import kotlinx.coroutines.launch

private const val DOUBLE_TAP_SCALE = 2.5f
private const val MAX_SCALE = 5f

@Composable
fun ZoomableImage(
    entryId: Long,
    url: String,
    isOnline: Boolean,
    articleImageLoader: ArticleImageLoader,
    coilImageLoader: CoilImageLoader,
    remoteResourcePolicy: RemoteResourcePolicy,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val scope = rememberCoroutineScope()

    fun moveTo(nextScale: Float, nextOffset: Offset) {
        val limitX = containerSize.width * (nextScale - 1f) / 2f
        val limitY = containerSize.height * (nextScale - 1f) / 2f
        scale = nextScale
        offset = Offset(nextOffset.x.coerceIn(-limitX, limitX), nextOffset.y.coerceIn(-limitY, limitY))
    }

    fun toggleZoom(tap: Offset) {
        val startScale = scale
        val startOffset = offset
        val targetScale = if (startScale > 1f) 1f else DOUBLE_TAP_SCALE
        val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
        val targetOffset = (center - tap) * (targetScale - 1f)
        scope.launch {
            animate(0f, 1f, animationSpec = Motion.enter(MotionDuration.SCREEN)) { fraction, _ ->
                moveTo(lerp(startScale, targetScale, fraction), lerp(startOffset, targetOffset, fraction))
            }
        }
    }

    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { containerSize = it }
                .semantics {
                    onClick {
                        onDismiss()
                        true
                    }
                }
                .pointerInput(onDismiss) {
                    detectTapGestures(onTap = { onDismiss() }, onDoubleTap = ::toggleZoom)
                }
                .pointerInput(containerSize) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        moveTo((scale * zoom).coerceIn(1f, MAX_SCALE), offset + pan)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            OfflineAwareImage(
                entryId = entryId,
                imageUrl = url,
                contentDescription = null,
                isOnline = isOnline,
                articleImageLoader = articleImageLoader,
                coilImageLoader = coilImageLoader,
                remoteResourcePolicy = remoteResourcePolicy,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        }
    }
}
