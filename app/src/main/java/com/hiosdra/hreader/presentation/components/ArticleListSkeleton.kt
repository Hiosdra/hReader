package com.hiosdra.hreader.presentation.components

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.theme.HReaderSpacing

private const val PLACEHOLDER_ROWS = 8

@Composable
fun ArticleListSkeleton(modifier: Modifier = Modifier) {
    val loadingDescription = stringResource(R.string.loading_articles)
    Column(
        modifier = modifier
            .fillMaxSize()
            .wrapContentWidth()
            .widthIn(max = ReadableMaxWidth)
            .clipToBounds()
            .clearAndSetSemantics { contentDescription = loadingDescription }
            .shimmer()
    ) {
        repeat(PLACEHOLDER_ROWS) { PlaceholderRow(shortTitle = it % 3 == 1) }
    }
}

@Composable
private fun PlaceholderRow(shortTitle: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HReaderSpacing.space4, vertical = HReaderSpacing.space4),
        horizontalArrangement = Arrangement.spacedBy(HReaderSpacing.space8)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape))
                Spacer(Modifier.width(HReaderSpacing.space2))
                PlaceholderBar(widthFraction = 0.36f, height = 10.dp)
            }
            Spacer(Modifier.height(HReaderSpacing.space3))
            PlaceholderBar(widthFraction = 0.94f, height = 16.dp)
            if (!shortTitle) {
                Spacer(Modifier.height(HReaderSpacing.space2))
                PlaceholderBar(widthFraction = 0.52f, height = 16.dp)
            }
            Spacer(Modifier.height(HReaderSpacing.space3))
            PlaceholderBar(widthFraction = 1f, height = 11.dp)
            Spacer(Modifier.height(HReaderSpacing.space2))
            PlaceholderBar(widthFraction = 0.76f, height = 11.dp)
        }
        Box(
            Modifier
                .padding(HReaderSpacing.space1)
                .size(22.dp)
                .border(1.5.dp, MaterialTheme.colorScheme.surfaceContainer, CircleShape)
        )
    }
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = HReaderSpacing.space4),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    )
}
