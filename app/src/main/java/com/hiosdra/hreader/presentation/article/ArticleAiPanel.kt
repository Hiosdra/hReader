package com.hiosdra.hreader.presentation.article

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.components.rememberLastNonNull
import com.hiosdra.hreader.presentation.theme.HReaderSpacing
import com.hiosdra.hreader.presentation.theme.Motion

@Composable
internal fun AiActionChip(
    label: String,
    @DrawableRes iconRes: Int,
    expanded: Boolean,
    available: Boolean,
    generating: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val open = expanded && (available || generating)
    val status = stringResource(if (open) R.string.settings_group_expanded else R.string.settings_group_collapsed)
    FilterChip(
        selected = open,
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        label = { Text(label) },
        leadingIcon = {
            AnimatedContent(
                targetState = generating,
                transitionSpec = { Motion.iconSwap() },
                contentAlignment = Alignment.Center,
                label = "AI action icon"
            ) { busy ->
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(painterResource(iconRes), contentDescription = null, Modifier.size(18.dp))
                }
            }
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = if (available) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
            labelColor = MaterialTheme.colorScheme.onSurface,
            iconColor = MaterialTheme.colorScheme.primary,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.primary
        ),
        modifier = Modifier.semantics { stateDescription = status }
    )
}

@Composable
internal fun AiPanel(
    visible: Boolean,
    title: String,
    @DrawableRes iconRes: Int,
    text: String?,
    generating: Boolean,
    progressLabel: String,
    draftTitle: String,
    draft: String?
) {
    val shownText = rememberLastNonNull(text).orEmpty()
    AnimatedVisibility(visible = visible, enter = Motion.expand(), exit = Motion.collapse()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HReaderSpacing.space2),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(
                modifier = Modifier.padding(HReaderSpacing.space4),
                verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space2)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space2)
                ) {
                    Icon(
                        painterResource(iconRes),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                AnimatedContent(
                    targetState = generating,
                    transitionSpec = { Motion.contentFade() },
                    label = "AI panel content"
                ) { inProgress ->
                    if (inProgress) {
                        AiPanelProgress(progressLabel, draftTitle, draft)
                    } else {
                        AiPanelText(shownText)
                    }
                }
            }
        }
    }
}

@Composable
private fun AiPanelProgress(label: String, draftTitle: String, draft: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space2)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!draft.isNullOrBlank()) {
            Text(
                text = draftTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            AiPanelText(draft)
        }
    }
}

@Composable
private fun AiPanelText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        lineHeight = MaterialTheme.typography.bodyMedium.lineHeight * 1.2,
        color = MaterialTheme.colorScheme.onSurface
    )
}
