package com.hiosdra.hreader.presentation.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hiosdra.hreader.R
import com.hiosdra.hreader.presentation.components.rememberNotificationPermissionRequest
import com.hiosdra.hreader.presentation.network.LocalNetworkPermissionEffect
import com.hiosdra.hreader.presentation.settings.BackendServerFields
import com.hiosdra.hreader.presentation.settings.OpenRouterKeyField
import com.hiosdra.hreader.presentation.settings.SettingsViewModel
import com.hiosdra.hreader.presentation.settings.SettingsGroup
import com.hiosdra.hreader.presentation.settings.secretHintRes
import com.hiosdra.hreader.presentation.settings.secretLabelRes
import com.hiosdra.hreader.presentation.theme.sectionCardColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerSetupScreen(
    onSetupFinished: () -> Unit,
    settingsViewModel: SettingsViewModel
) {
    val serverSettings by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val openRouterApiKey by settingsViewModel.openRouterApiKey.collectAsStateWithLifecycle()
    val requestNotificationPermission = rememberNotificationPermissionRequest()
    LocalNetworkPermissionEffect(
        isNeeded = serverSettings.needsLocalNetworkAccess,
        onAnswered = settingsViewModel::onLocalNetworkAccessAnswered
    )
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.onboarding_connect_server), style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(
                    R.string.onboarding_description,
                    stringResource(serverSettings.backendType.secretLabelRes).lowercase(),
                    stringResource(serverSettings.backendType.secretHintRes)
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            androidx.compose.material3.FilledTonalButton(
                onClick = { settingsViewModel.startDemo(onSetupFinished) },
                enabled = !serverSettings.isTesting && !serverSettings.isApplying && !serverSettings.isSwitchingBackend,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.try_demo))
            }
            if (serverSettings.isApplying) {
                androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = sectionCardColors()
            ) {
                BackendServerFields(
                    state = serverSettings,
                    onBackendTypeChange = settingsViewModel::selectSetupBackend,
                    onServerUrlChange = settingsViewModel::onServerUrlChange,
                    onUsernameChange = settingsViewModel::onUsernameChange,
                    onSecretChange = settingsViewModel::onSecretChange,
                    onTestConnection = settingsViewModel::testConnection,
                    modifier = Modifier.padding(16.dp)
                )
            }
            SettingsGroup(
                title = stringResource(R.string.onboarding_optional_settings),
                summary = stringResource(R.string.onboarding_optional_settings_summary)
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    shape = MaterialTheme.shapes.medium,
                    colors = sectionCardColors()
                ) {
                    OpenRouterKeyField(
                        apiKey = openRouterApiKey,
                        onApiKeyChange = settingsViewModel::onOpenRouterApiKeyChange
                    )
                }
            }
            if (serverSettings.isConnected) {
                Button(
                    onClick = { requestNotificationPermission { settingsViewModel.onSetupFinished(onSetupFinished) } },
                    enabled = serverSettings.hasAllFields,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.onboarding_start_reading))
                }
            } else {
                TextButton(
                    onClick = { requestNotificationPermission { settingsViewModel.onSetupFinished(onSetupFinished) } },
                    enabled = serverSettings.hasAllFields,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.onboarding_continue_without_testing))
                }
            }
        }
    }
}
