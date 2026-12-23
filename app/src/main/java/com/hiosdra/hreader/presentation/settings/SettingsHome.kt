package com.hiosdra.hreader.presentation.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.theme.sectionCardColors

internal enum class SettingsCategory(@StringRes val titleRes: Int) {
    ACCOUNT(R.string.settings_category_account),
    READING(R.string.settings_category_reading),
    APP(R.string.settings_category_app)
}

internal enum class SettingsPage(
    @StringRes val titleRes: Int,
    val icon: ImageVector,
    val category: SettingsCategory
) {
    SERVER(R.string.settings_rss_server, Icons.Filled.AccountCircle, SettingsCategory.ACCOUNT),
    SYNC(R.string.settings_sync, Icons.Filled.Refresh, SettingsCategory.ACCOUNT),
    TRAVEL(R.string.travel_mode_title, Icons.Filled.Place, SettingsCategory.ACCOUNT),
    READING(R.string.settings_reading_experience, Icons.Filled.Face, SettingsCategory.READING),
    LOCAL_AI(R.string.settings_local_ai, Icons.Filled.Phone, SettingsCategory.READING),
    CLOUD_AI(R.string.settings_ai_features, Icons.AutoMirrored.Filled.Send, SettingsCategory.READING),
    PRIVACY(R.string.settings_privacy_diagnostics, Icons.Filled.Lock, SettingsCategory.APP),
    STORAGE(R.string.settings_storage, Icons.AutoMirrored.Filled.List, SettingsCategory.APP),
    LICENSES(R.string.settings_licenses, Icons.Filled.Info, SettingsCategory.APP)
}

@Composable
internal fun SettingsHome(
    summaries: Map<SettingsPage, String>,
    onOpen: (SettingsPage) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    val pagesByCategory = SettingsPage.entries.groupBy { it.category }
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SettingsCategory.entries.forEach { category ->
            val pages = pagesByCategory[category].orEmpty()
            if (pages.isEmpty()) return@forEach
            item(key = "category-$category") {
                Text(
                    text = stringResource(category.titleRes),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
                )
            }
            item(key = "pages-$category") {
                SettingsPageCard(pages = pages, summaries = summaries, onOpen = onOpen)
            }
        }
    }
}

@Composable
private fun SettingsPageCard(
    pages: List<SettingsPage>,
    summaries: Map<SettingsPage, String>,
    onOpen: (SettingsPage) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = sectionCardColors()
    ) {
        pages.forEachIndexed { index, page ->
            if (index > 0) HorizontalDivider(
                    modifier = Modifier.padding(start = 72.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                )
            SettingsPageRow(page = page, summary = summaries[page].orEmpty(), onClick = { onOpen(page) })
        }
    }
}

@Composable
private fun SettingsPageRow(page: SettingsPage, summary: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = page.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(page.titleRes),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (summary.isNotBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = sectionCardColors()
    ) {
        content()
    }
}
