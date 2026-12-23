package com.hiosdra.hreader.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.theme.HReaderSpacing

private val bodyLineWidths = listOf(1f, 0.96f, 0.99f, 0.58f)
private const val BODY_PARAGRAPHS = 3

@Composable
internal fun ArticleSkeleton(modifier: Modifier = Modifier) {
    val loadingDescription = stringResource(R.string.loading_articles)
    Column(
        modifier = modifier
            .clipToBounds()
            .clearAndSetSemantics { contentDescription = loadingDescription }
            .shimmer()
            .padding(top = HReaderSpacing.space4)
    ) {
        PlaceholderBar(widthFraction = 0.32f, height = 12.dp)
        Spacer(Modifier.height(HReaderSpacing.space4))
        PlaceholderBar(widthFraction = 0.94f, height = 22.dp)
        Spacer(Modifier.height(HReaderSpacing.space3))
        PlaceholderBar(widthFraction = 0.6f, height = 22.dp)
        Spacer(Modifier.height(HReaderSpacing.space5))
        PlaceholderBar(widthFraction = 0.5f, height = 11.dp)
        Spacer(Modifier.height(HReaderSpacing.space6))
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.large)
        )
        Spacer(Modifier.height(HReaderSpacing.space6))
        BodyLines()
    }
}

@Composable
internal fun ArticleBodySkeleton(modifier: Modifier = Modifier) {
    BodyLines(modifier.shimmer())
}

@Composable
private fun BodyLines(modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space6)) {
        repeat(BODY_PARAGRAPHS) {
            Column(verticalArrangement = Arrangement.spacedBy(HReaderSpacing.space3)) {
                bodyLineWidths.forEach { PlaceholderBar(widthFraction = it, height = 12.dp) }
            }
        }
    }
}
