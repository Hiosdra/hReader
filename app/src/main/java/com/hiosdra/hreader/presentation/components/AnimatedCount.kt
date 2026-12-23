package com.hiosdra.hreader.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.hiosdra.hreader.presentation.theme.Motion

@Composable
internal fun AnimatedCount(
    count: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    format: (Int) -> String = Int::toString
) {
    AnimatedContent(
        targetState = count,
        modifier = modifier,
        transitionSpec = { Motion.count(increasing = targetState > initialState) },
        label = "count"
    ) { value ->
        Text(text = format(value), style = style, color = color, maxLines = 1, softWrap = false)
    }
}
