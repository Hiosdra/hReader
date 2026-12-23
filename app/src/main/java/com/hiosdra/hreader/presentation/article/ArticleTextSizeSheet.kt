package com.hiosdra.hreader.presentation.article

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.theme.HReaderSpacing
import kotlin.math.roundToInt

private const val TEXT_SCALE_STEP_PERCENT = 5
private const val SMALL_LETTER = "A−"
private const val LARGE_LETTER = "A+"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArticleTextSizeSheet(
    textScale: Float,
    onTextScaleChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrimColor = Color.Transparent,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        ArticleTextSizeControls(textScale, onTextScaleChange)
    }
}

@Composable
internal fun ArticleTextSizeControls(textScale: Float, onTextScaleChange: (Float) -> Unit) {
    val title = stringResource(R.string.article_text_size)
    val percent = textScale.toPercent()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HReaderSpacing.space6, end = HReaderSpacing.space6, bottom = HReaderSpacing.space6),
        verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space2)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(
                "$percent%",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { onTextScaleChange(1f) }, enabled = percent != 100) {
                Text(stringResource(R.string.article_reset_text_size))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space3)
        ) {
            StepButton(
                label = SMALL_LETTER,
                description = stringResource(R.string.article_decrease_text_size),
                enabled = textScale > MIN_ARTICLE_TEXT_SCALE,
                onClick = { onTextScaleChange(textScale.stepped(-TEXT_SCALE_STEP_PERCENT)) }
            )
            Slider(
                value = textScale,
                onValueChange = { onTextScaleChange(it.toNearestStep()) },
                valueRange = MIN_ARTICLE_TEXT_SCALE..MAX_ARTICLE_TEXT_SCALE,
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = title
                        stateDescription = "$percent%"
                    }
            )
            StepButton(
                label = LARGE_LETTER,
                description = stringResource(R.string.article_increase_text_size),
                enabled = textScale < MAX_ARTICLE_TEXT_SCALE,
                onClick = { onTextScaleChange(textScale.stepped(TEXT_SCALE_STEP_PERCENT)) }
            )
        }
    }
}

@Composable
private fun StepButton(label: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = description }
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

private fun Float.toPercent(): Int = (this * 100).roundToInt()

internal fun Float.stepped(percent: Int): Float =
    ((toPercent() + percent) / 100f).coerceIn(MIN_ARTICLE_TEXT_SCALE, MAX_ARTICLE_TEXT_SCALE)

internal fun Float.toNearestStep(): Float =
    (toPercent().toFloat() / TEXT_SCALE_STEP_PERCENT).roundToInt() * TEXT_SCALE_STEP_PERCENT / 100f
