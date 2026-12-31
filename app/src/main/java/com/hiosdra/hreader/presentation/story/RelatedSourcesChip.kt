package com.hiosdra.hreader.presentation.story

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R

@Composable
internal fun RelatedSourcesChip(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = showRelatedSourcesLabel(count)
    AssistChip(
        onClick = onClick,
        shape = CircleShape,
        label = {
            Text(
                text = pluralStringResource(R.plurals.article_related_sources, count, count),
                modifier = Modifier.clearAndSetSemantics { }
            )
        },
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_layers_24),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            labelColor = MaterialTheme.colorScheme.onSurface,
            leadingIconContentColor = MaterialTheme.colorScheme.primary
        ),
        modifier = modifier.semantics { contentDescription = description }
    )
}

@Composable
internal fun showRelatedSourcesLabel(count: Int): String =
    pluralStringResource(R.plurals.article_show_related_sources, count, count)
