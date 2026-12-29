package com.hiosdra.hreader.presentation.network

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.hiosdra.hreader.R

@Composable
fun LocalNetworkPermissionEffect(isNeeded: Boolean, onAnswered: () -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onAnswered() }
    LaunchedEffect(isNeeded) {
        if (!isNeeded) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        } else {
            onAnswered()
        }
    }
}

@Composable
fun rememberLocalNetworkPermissionRequest(onGranted: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var couldExplainBefore by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        when {
            granted -> onGranted()
            !couldExplainBefore && !activity.canExplainLocalNetwork() -> context.openAppSettings()
        }
    }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            couldExplainBefore = activity.canExplainLocalNetwork()
            launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }
}

@Composable
internal fun LocalNetworkAccessBanner(onAllow: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = stringResource(R.string.local_network_banner_title),
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = stringResource(R.string.local_network_banner_message),
                style = MaterialTheme.typography.bodyMedium
            )
            TextButton(onClick = onAllow) {
                Text(stringResource(R.string.local_network_allow))
            }
        }
    }
}

private fun Activity?.canExplainLocalNetwork(): Boolean =
    this != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
        shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK)

private fun Context.openAppSettings() {
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
}
