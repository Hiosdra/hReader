package com.hiosdra.hreader.presentation.settings

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.domain.model.OfflineReadiness
import com.hiosdra.hreader.core.application.sync.OfflinePreparationStage
import com.hiosdra.hreader.core.application.sync.SyncOperationState
import java.time.Duration
import java.time.Instant

private val BACKLOG_TARGETS = listOf(0, 200, 500, 1000)
private val CACHE_BUDGETS_MB = listOf(200, 500, 1000)
private const val BYTES_PER_MEGABYTE = 1024.0 * 1024

@Composable
fun OfflineReadinessSection(
    state: OfflineUiState,
    onPrepare: (includeFullPages: Boolean) -> Unit,
    onBacklogTargetChange: (Int) -> Unit,
    onImageDownloadEnabledChange: (Boolean) -> Unit,
    onImagesUnmeteredOnlyChange: (Boolean) -> Unit,
    onImageCacheBudgetChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    canPrepare: Boolean = true,
    onRetry: (() -> Unit)? = null,
    downloadSize: (includeFullPages: Boolean) -> String? = { null },
    showDownloadOptions: Boolean = true
) {
    val readiness = state.readiness
    val hasTarget = readiness.offlineTargetCount > 0
    var includeFullPages by rememberSaveable { mutableStateOf(state.isFullOfflinePreparation) }
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = state.headline(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (hasTarget) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { state.contentProgress() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = readiness.detailLine(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.isImageLimitReached) {
                Text(
                    text = stringResource(R.string.offline_image_limit_reached),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            text = stringResource(R.string.offline_last_sync, readiness.lastSyncLabel()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!canPrepare) {
            Text(
                text = stringResource(R.string.travel_mode_offline_required),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        ToggleSettingRow(
            title = stringResource(R.string.offline_download_pages),
            description = stringResource(R.string.offline_full_pages_description),
            checked = includeFullPages,
            onCheckedChange = { includeFullPages = it },
            modifier = Modifier.padding(top = 8.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = { onPrepare(includeFullPages) },
            enabled = !state.isPreparing && canPrepare,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.isPreparing) {
                PreparationProgressContent(state)
            } else {
                Text(stringResource(R.string.offline_download_reading))
            }
        }
        downloadSize(includeFullPages)?.takeIf { hasTarget && !state.isPreparing }?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (state.isPreparing) {
            Spacer(modifier = Modifier.height(8.dp))
            val progress = state.preparationProgress
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                )
            }
        }
        when (state.preparationStatus.state) {
            SyncOperationState.SUCCEEDED -> {
                Text(
                    text = state.completionMessage(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.missingPreparationCount() == 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier.padding(top = 4.dp)
                )
                if (state.missingPreparationCount() > 0) {
                    RetryOfflinePreparationButton(onRetry)
                }
            }
            SyncOperationState.FAILED -> {
                val errorMessage = state.preparationStatus.error?.let { stringResource(it.messageResId) }
                    ?: state.preparationStatus.errorMessage
                    ?: stringResource(R.string.sync_try_again)
                Text(
                    text = stringResource(R.string.offline_download_failed, errorMessage),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp)
                )
                RetryOfflinePreparationButton(onRetry)
            }
            SyncOperationState.CANCELLED -> Text(
                text = stringResource(R.string.offline_download_cancelled),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            SyncOperationState.IDLE,
            SyncOperationState.RUNNING -> Unit
        }

        if (showDownloadOptions) {
            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(16.dp))
            OfflineDownloadOptionsSection(
                state = state,
                onBacklogTargetChange = onBacklogTargetChange,
                onImageDownloadEnabledChange = onImageDownloadEnabledChange,
                onImagesUnmeteredOnlyChange = onImagesUnmeteredOnlyChange,
                onImageCacheBudgetChange = onImageCacheBudgetChange
            )
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun OfflineDownloadOptionsSection(
    state: OfflineUiState,
    onBacklogTargetChange: (Int) -> Unit,
    onImageDownloadEnabledChange: (Boolean) -> Unit,
    onImagesUnmeteredOnlyChange: (Boolean) -> Unit,
    onImageCacheBudgetChange: (Int) -> Unit
) {
    Text(
        text = stringResource(R.string.offline_articles_to_keep),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium
    )
    Text(
        text = stringResource(R.string.offline_articles_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(8.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BACKLOG_TARGETS.forEach { target ->
            FilterChip(
                shape = CircleShape,
                selected = state.backlogTarget == target,
                onClick = { onBacklogTargetChange(target) },
                label = { Text(if (target == 0) stringResource(R.string.offline_unread_only) else target.toString()) }
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))
    ToggleSettingRow(
        title = stringResource(R.string.offline_download_images),
        description = stringResource(R.string.offline_images_description),
        checked = state.imageDownloadEnabled,
        onCheckedChange = onImageDownloadEnabledChange
    )

    if (state.imageDownloadEnabled) {
        ToggleSettingRow(
            title = stringResource(R.string.offline_images_wifi_only),
            description = stringResource(R.string.offline_images_wifi_only_description),
            checked = state.imagesUnmeteredOnly,
            onCheckedChange = onImagesUnmeteredOnlyChange,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = stringResource(R.string.offline_image_limit),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 8.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CACHE_BUDGETS_MB.forEach { budget ->
                FilterChip(
                    shape = CircleShape,
                    selected = state.imageCacheBudgetMegabytes == budget,
                    onClick = { onImageCacheBudgetChange(budget) },
                    label = { Text(stringResource(R.string.offline_image_budget, budget)) }
                )
            }
        }
    }
}

@Composable
private fun RetryOfflinePreparationButton(onRetry: (() -> Unit)?) {
    if (onRetry != null) {
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.action_retry))
        }
    }
}

private fun OfflineUiState.missingPreparationCount(): Int {
    val missingContent = missingContentForPreparation
    val missingPages = if (isFullOfflinePreparation) readiness.missingFullPageCount else 0
    val missingImages = if (imageDownloadEnabled && !isImageLimitReached) readiness.missingImageCount else 0
    return missingContent + missingImages + missingPages
}

private val OfflineUiState.missingContentForPreparation: Int
    get() = if (isFullOfflinePreparation) {
        readiness.missingFullContentCount
    } else {
        readiness.missingContentCount
    }

@Composable
private fun OfflineUiState.completionMessage(): String =
    if (missingPreparationCount() > 0) {
        pluralStringResource(
            R.plurals.offline_download_partial,
            missingPreparationCount(),
            missingPreparationCount()
        )
    } else {
        readiness.downloadCompleteMessage(includeImages = imageDownloadEnabled)
    }

@Composable
private fun OfflineReadiness.downloadCompleteMessage(includeImages: Boolean): String =
    if (includeImages && missingImageCount + unavailableImageCount > 0) {
        pluralStringResource(
            R.plurals.offline_download_complete_missing_images,
            missingImageCount + unavailableImageCount,
            missingImageCount + unavailableImageCount
        )
    } else {
        stringResource(R.string.offline_download_complete)
    }

@Composable
private fun OfflineUiState.headline(): String = when {
    readiness.offlineTargetCount == 0 -> stringResource(R.string.offline_nothing_available)
    missingContentForPreparation == 0 -> pluralStringResource(
        R.plurals.offline_ready,
        readiness.offlineTargetCount,
        readiness.offlineTargetCount
    )
    else -> pluralStringResource(
        R.plurals.offline_available,
        readiness.offlineTargetCount,
        storedContentCountForPreparation,
        readiness.offlineTargetCount
    )
}

private val OfflineUiState.storedContentCountForPreparation: Int
    get() = if (isFullOfflinePreparation) {
        readiness.storedFullContentCount
    } else {
        readiness.storedContentCount
    }

private fun OfflineUiState.contentProgress(): Float =
    if (readiness.offlineTargetCount == 0) {
        0f
    } else {
        (storedContentCountForPreparation.toFloat() / readiness.offlineTargetCount).coerceIn(0f, 1f)
    }

@Composable
private fun OfflineReadiness.detailLine(): String {
    val images = if (expectedImageCount > 0) {
        pluralStringResource(
            R.plurals.offline_images_fraction,
            expectedImageCount,
            storedExpectedImageCount,
            expectedImageCount
        )
    } else {
        pluralStringResource(R.plurals.offline_images_count, storedImageCount, storedImageCount)
    }
    val pages = pluralStringResource(
        R.plurals.offline_original_pages_fraction,
        offlineTargetCount,
        storedFullPageCount,
        offlineTargetCount
    ).takeIf { storedFullPageCount > 0 }
    val unavailable = stringResource(R.string.offline_images_unavailable, unavailableImageCount)
        .takeIf { unavailableImageCount > 0 }
    val size = "%.0f MB".format(storedImageBytes / BYTES_PER_MEGABYTE)
    return listOfNotNull(images, unavailable, pages, size).joinToString(" · ")
}

@Composable
private fun PreparationProgressContent(state: OfflineUiState) {
    CircularProgressIndicator(
        modifier = Modifier.size(16.dp),
        strokeWidth = 2.dp,
        color = MaterialTheme.colorScheme.onPrimary
    )
    Spacer(modifier = Modifier.size(8.dp))
    Text(state.preparationLabel())
}

@Composable
private fun OfflineUiState.preparationLabel(): String {
    val count = if (preparationTotal > 0) {
        stringResource(R.string.offline_progress_count, preparationDone, preparationTotal)
    } else {
        ""
    }
    return when (preparationStage) {
        OfflinePreparationStage.SYNCING -> stringResource(R.string.offline_syncing_articles)
        OfflinePreparationStage.DOWNLOADING_CONTENT -> stringResource(R.string.offline_downloading_content, count)
        OfflinePreparationStage.DOWNLOADING_IMAGES -> stringResource(R.string.offline_downloading_images, count)
        OfflinePreparationStage.ARCHIVING_PAGES -> stringResource(R.string.offline_saving_pages, count)
        OfflinePreparationStage.IDLE -> if (isFullOfflinePreparation) {
            stringResource(R.string.offline_downloading_full_pages)
        } else {
            stringResource(R.string.offline_downloading)
        }
    }
}

@Composable
private fun OfflineReadiness.lastSyncLabel(): String {
    val syncedAt = lastSyncAt ?: return stringResource(R.string.offline_not_synced)
    val elapsed = Duration.between(syncedAt, Instant.now())
    return when {
        elapsed.isNegative -> stringResource(R.string.offline_just_now)
        elapsed.toMinutes() < 1 -> stringResource(R.string.offline_just_now)
        elapsed.toHours() < 1 -> stringResource(R.string.offline_minutes_ago, elapsed.toMinutes())
        elapsed.toDays() < 1 -> stringResource(R.string.offline_hours_ago, elapsed.toHours())
        else -> pluralStringResource(R.plurals.offline_days_ago, elapsed.toDays().toInt(), elapsed.toDays())
    }
}
