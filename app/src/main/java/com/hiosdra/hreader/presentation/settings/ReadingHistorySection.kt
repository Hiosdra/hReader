package com.hiosdra.hreader.presentation.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.history.ReadingHistorySummary
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import com.hiosdra.hreader.presentation.theme.sectionCardColors
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.text.Charsets.UTF_8
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val READING_HISTORY_MIME_TYPE = "application/json"
private const val MAX_IMPORT_BYTES = 64 * 1024 * 1024
private val IMPORTABLE_MIME_TYPES = arrayOf(READING_HISTORY_MIME_TYPE, "text/plain", "application/octet-stream")

@Composable
internal fun ReadingHistorySection(
    state: ReadingHistoryUiState,
    onEnabledChange: (Boolean) -> Unit,
    onExport: (suspend (String) -> Boolean) -> Unit,
    onImport: (suspend () -> String?) -> Unit,
    onClear: () -> Unit
) {
    val context = LocalContext.current
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    val exportFilename = stringResource(R.string.reading_history_export_filename)
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(READING_HISTORY_MIME_TYPE)
    ) { uri: Uri? ->
        if (uri != null) onExport { json -> writeReadingHistory(context, uri, json) }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) onImport { readReadingHistory(context, uri) }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = sectionCardColors()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            ToggleSettingRow(
                title = stringResource(R.string.reading_history_title),
                description = stringResource(R.string.reading_history_description),
                checked = state.enabled,
                onCheckedChange = onEnabledChange
            )
            Text(
                text = readingHistorySummaryText(state.summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
            )
            ReadingHistoryStatus(state.status)
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            TextButton(
                onClick = { exportLauncher.launch(exportFilename) },
                enabled = !state.isBusy && !state.summary.isEmpty,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.reading_history_export))
            }
            TextButton(
                onClick = { importLauncher.launch(IMPORTABLE_MIME_TYPES) },
                enabled = !state.isBusy && state.enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.reading_history_import))
            }
            TextButton(
                onClick = { showClearDialog = true },
                enabled = !state.isBusy && !state.summary.isEmpty,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.reading_history_clear),
                    color = if (state.isBusy || state.summary.isEmpty) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.reading_history_clear_confirm_title)) },
            text = { Text(stringResource(R.string.reading_history_clear_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClear()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.reading_history_clear_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun readingHistorySummaryText(summary: ReadingHistorySummary): String {
    if (summary.isEmpty) return stringResource(R.string.reading_history_empty)
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    val counts = stringResource(
        R.string.reading_history_counts,
        summary.sessionCount,
        summary.impressionCount,
        summary.interactionCount
    )
    val since = summary.since ?: return counts
    return counts + "\n" + stringResource(R.string.reading_history_since, dateFormatter.format(since))
}

@Composable
private fun ReadingHistoryStatus(status: ReadingHistoryOperationStatus) {
    val (messageRes, isError) = when (status) {
        ReadingHistoryOperationStatus.IDLE -> return
        ReadingHistoryOperationStatus.EXPORTED -> R.string.reading_history_exported to false
        ReadingHistoryOperationStatus.EXPORT_FAILED -> R.string.reading_history_export_failed to true
        ReadingHistoryOperationStatus.IMPORTED -> R.string.reading_history_imported to false
        ReadingHistoryOperationStatus.IMPORT_FAILED -> R.string.reading_history_import_failed to true
        ReadingHistoryOperationStatus.CLEARED -> R.string.reading_history_cleared to false
        ReadingHistoryOperationStatus.CLEAR_FAILED -> R.string.reading_history_clear_failed to true
    }
    Text(
        text = stringResource(messageRes),
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    )
}

private suspend fun writeReadingHistory(context: Context, uri: Uri, json: String): Boolean =
    withContext(Dispatchers.IO) {
        runCatchingCancellable {
            context.contentResolver.openOutputStream(uri)?.use { output -> writeReadingHistory(output, json) }
                ?: false
        }.getOrDefault(false)
    }

private suspend fun readReadingHistory(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(uri)?.use { readReadingHistory(it) }
}

internal fun readReadingHistory(input: InputStream, maxBytes: Int = MAX_IMPORT_BYTES): String? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) return output.toString(UTF_8.name())
        if (output.size() + count > maxBytes) return null
        output.write(buffer, 0, count)
    }
}

internal fun writeReadingHistory(output: OutputStream, json: String): Boolean = runCatching {
    output.write(json.toByteArray(UTF_8))
}.isSuccess
