package com.hiosdra.hreader.presentation.settings

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.domain.model.BackendType
import com.hiosdra.hreader.presentation.components.rememberLastNonNull
import com.hiosdra.hreader.presentation.text.resolve
import com.hiosdra.hreader.presentation.theme.Motion

@Composable
fun BackendServerFields(
    state: ServerSettingsUiState,
    onBackendTypeChange: (BackendType) -> Unit,
    onServerUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onSecretChange: (String) -> Unit,
    onTestConnection: () -> Unit,
    onApplySettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    isCleartextPermitted: (String) -> Boolean = ::isCleartextPermitted
) {
    val isCleartextBlocked = isBlockedCleartextUrl(state.serverUrl, isCleartextPermitted)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BackendType.entries.filterNot { it == BackendType.DEMO }.forEach { backendType ->
                FilterChip(
                    shape = CircleShape,
                    selected = state.backendType == backendType,
                    onClick = { onBackendTypeChange(backendType) },
                    enabled = !state.isSwitchingBackend && !state.isApplying,
                    label = { Text(stringResource(backendType.displayNameRes)) }
                )
            }
        }
        OutlinedTextField(
            value = state.serverUrl,
            onValueChange = onServerUrlChange,
            label = { Text(stringResource(R.string.server_url)) },
            placeholder = { Text(stringResource(R.string.server_url_placeholder)) },
            supportingText = if (isCleartextBlocked) {
                { Text(stringResource(R.string.server_url_requires_https)) }
            } else {
                null
            },
            isError = isCleartextBlocked,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            enabled = !state.isSwitchingBackend && !state.isApplying,
            modifier = Modifier.fillMaxWidth()
        )
        if (state.backendType.requiresUsername) {
            OutlinedTextField(
                value = state.username,
                onValueChange = onUsernameChange,
                label = { Text(stringResource(R.string.server_username)) },
                singleLine = true,
                enabled = !state.isSwitchingBackend && !state.isApplying,
                modifier = Modifier.fillMaxWidth()
            )
        }
        SecretSettingRow(
            title = stringResource(state.backendType.secretLabelRes),
            value = state.secret,
            supportingText = stringResource(state.backendType.secretHintRes),
            onSave = onSecretChange
        )
        Button(
            onClick = onTestConnection,
            enabled = !state.isTesting && !state.isApplying && state.hasAllFields,
            colors = if (state.isConnected) {
                ButtonDefaults.filledTonalButtonColors()
            } else {
                ButtonDefaults.buttonColors()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(if (state.isTesting) R.string.server_testing else R.string.server_test_connection))
        }
        onApplySettings?.let { apply ->
            Button(
                onClick = apply,
                enabled = !state.isTesting && !state.isApplying && state.isDirty && state.hasAllFields,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.settings_save_server_settings))
            }
        }
        val message = rememberLastNonNull(state.statusMessage)
        AnimatedVisibility(
            visible = state.statusMessage != null,
            enter = Motion.expand(),
            exit = Motion.collapse()
        ) {
            Text(
                text = message?.resolve().orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.isConnected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                }
            )
        }
    }
}
