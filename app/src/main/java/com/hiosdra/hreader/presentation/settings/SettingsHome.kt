package com.hiosdra.hreader.presentation.settings

import androidx.annotation.DrawableRes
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
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
    @DrawableRes val icon: Int,
    val category: SettingsCategory
) {
    SERVER(R.string.settings_rss_server, R.drawable.ic_dns_24, SettingsCategory.ACCOUNT),
    SYNC(R.string.settings_sync, R.drawable.ic_sync_24, SettingsCategory.ACCOUNT),
    TRAVEL(R.string.travel_mode_title, R.drawable.ic_flight_24, SettingsCategory.ACCOUNT),
    READING(R.string.settings_reading_experience, R.drawable.ic_local_library_24, SettingsCategory.READING),
    LOCAL_AI(R.string.settings_local_ai, R.drawable.ic_memory_24, SettingsCategory.READING),
    CLOUD_AI(R.string.settings_ai_features, R.drawable.ic_cloud_24, SettingsCategory.READING),
    PRIVACY(R.string.settings_privacy_diagnostics, R.drawable.ic_lock_24, SettingsCategory.APP),
    STORAGE(R.string.settings_storage, R.drawable.ic_storage_24, SettingsCategory.APP),
    LICENSES(R.string.settings_licenses, R.drawable.ic_description_24, SettingsCategory.APP);

    val configuresAi: Boolean
        get() = this == LOCAL_AI || this == CLOUD_AI
}

@Composable
internal fun SettingsHome(
    summaries: Map<SettingsPage, String>,
    onOpen: (SettingsPage) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    smartFeaturesEnabled: Boolean = true,
    isDemo: Boolean = false
) {
    val pagesByCategory = SettingsPage.entries
        .filter { smartFeaturesEnabled || !it.configuresAi }
        .filterNot { isDemo && (it == SettingsPage.SYNC || it == SettingsPage.TRAVEL) }
        .groupBy { it.category }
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
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 72.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                )
            }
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
                painter = painterResource(page.icon),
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
