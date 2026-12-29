package com.hiosdra.hreader.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import java.io.File
import java.util.Locale

internal val LocalFeedIcons = compositionLocalOf<Map<Long, String>> { emptyMap() }

@Composable
internal fun FeedIcon(feedId: Long, title: String, size: Dp, modifier: Modifier = Modifier) {
    val path = LocalFeedIcons.current[feedId]
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(percent = 25))
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        if (path == null) {
            FeedInitial(title, size)
        } else {
            val iconFile = remember(path) { File(path) }
            AsyncImage(
                model = iconFile,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun FeedInitial(title: String, size: Dp) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        val fontSize = with(LocalDensity.current) { (size * 0.58f).toSp() }
        Text(
            text = feedInitial(title),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = fontSize,
                lineHeight = fontSize,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 1
        )
    }
}

internal fun feedInitial(title: String): String {
    val start = title.indexOfFirst(Char::isLetterOrDigit).takeIf { it >= 0 } ?: return "•"
    val end = title.offsetByCodePoints(start, 1)
    return title.substring(start, end).uppercase(Locale.getDefault())
}
