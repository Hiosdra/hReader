package com.hiosdra.hreader.presentation.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.presentation.theme.Motion

private const val FIRST_STROKE_SHARE = 0.35f

@Composable
internal fun ReadToggle(
    isRead: Boolean,
    actionLabel: String,
    animated: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val target = if (isRead) 1f else 0f
    val animatedProgress by animateFloatAsState(target, Motion.standard(), label = "read toggle")
    val progress = if (animated) animatedProgress else target
    val outline = MaterialTheme.colorScheme.outline
    val fill = MaterialTheme.colorScheme.secondaryContainer
    val check = MaterialTheme.colorScheme.onSecondaryContainer
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .toggleable(
                value = isRead,
                role = Role.Checkbox,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 24.dp),
                onValueChange = onChange
            )
            .semantics { contentDescription = actionLabel }
    ) {
        Canvas(Modifier.size(24.dp)) {
            drawCircle(outline.copy(alpha = 1f - progress), radius = 10.dp.toPx(), style = Stroke(1.5.dp.toPx()))
            if (progress > 0f) {
                drawCircle(fill.copy(alpha = progress), radius = 11.dp.toPx() * (0.6f + 0.4f * progress))
                drawCheck(check, progress)
            }
        }
    }
}

private fun DrawScope.drawCheck(color: Color, progress: Float) {
    val start = Offset(size.width * 0.31f, size.height * 0.52f)
    val corner = Offset(size.width * 0.44f, size.height * 0.65f)
    val end = Offset(size.width * 0.69f, size.height * 0.38f)
    val stroke = 2.dp.toPx()
    val first = (progress / FIRST_STROKE_SHARE).coerceIn(0f, 1f)
    drawLine(color, start, lerp(start, corner, first), stroke, StrokeCap.Round)
    val second = (progress - FIRST_STROKE_SHARE) / (1f - FIRST_STROKE_SHARE)
    if (second > 0f) drawLine(color, corner, lerp(corner, end, second), stroke, StrokeCap.Round)
}
