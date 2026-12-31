package com.hiosdra.hreader.presentation.settings

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.content.Intent
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.usecase.settings.BackupDestination
import java.text.DateFormat
import java.util.Date

@Composable
internal fun BackupSection(vm: BackupViewModel, restoreOnly: Boolean = false) {
    val context = LocalContext.current
    LaunchedEffect(vm) { vm.refresh() }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) try {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            vm.browsing = false
            vm.select(BackupDestination(uri.toString(), false))
        } catch (_: SecurityException) {
            vm.failed()
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.restore(uri.toString(), local = true)
    }
    val drive = drivePicker(vm)
    SettingsCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
            if (!restoreOnly) {
                Text(stringResource(R.string.backup_summary), style = MaterialTheme.typography.bodyMedium)
                val status = vm.status
                status.destination?.let {
                    Text(if (it.drive) "Google Drive · ${it.location}" else it.location.toUri().lastPathSegment.orEmpty())
                    if (status.lastSuccess > 0) Text(stringResource(
                        R.string.backup_last, DateFormat.getDateTimeInstance().format(Date(status.lastSuccess))
                    ))
                    TextButton(onClick = vm::save, enabled = !vm.busy) { Text(stringResource(R.string.backup_now)) }
                }
                if (status.failed) Text(stringResource(R.string.backup_error), color = MaterialTheme.colorScheme.error)
                if (status.destination != null || status.failed) {
                    TextButton(onClick = vm::disable, enabled = !vm.busy) { Text(stringResource(R.string.backup_disable)) }
                } else {
                    TextButton(onClick = { drive(false) }, enabled = !vm.busy) { Text(stringResource(R.string.backup_drive)) }
                    TextButton(onClick = { tree.launch(null) }, enabled = !vm.busy) { Text(stringResource(R.string.backup_folder)) }
                }
            }
            TextButton(onClick = { drive(true) }, enabled = !vm.busy) { Text(stringResource(R.string.backup_from_drive)) }
            TextButton(onClick = { file.launch(arrayOf("*/*")) }, enabled = !vm.busy) { Text(stringResource(R.string.backup_from_file)) }
            if (vm.busy) LinearProgressIndicator()
            vm.message?.let { Text(stringResource(it)) }
        }
    }
    if (vm.files.isNotEmpty()) AlertDialog(
        onDismissRequest = vm::cancel,
        title = { Text(stringResource(R.string.backup_from_drive)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                vm.files.forEach { item ->
                    TextButton(onClick = { vm.restore(item.id) }) { Text(item.name) }
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::cancel) { Text(stringResource(R.string.action_cancel)) } }
    )
    if (vm.prompt) BackupPassword(vm.file != null, vm::confirm, vm::cancel)
}

@Composable
private fun drivePicker(vm: BackupViewModel): (Boolean) -> Unit {
    val context = LocalContext.current
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) vm.select(BackupDestination(vm.email, true))
        else vm.failed()
    }
    val account = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val email = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        if (result.resultCode == Activity.RESULT_OK && email != null) {
            vm.email = email
            val request = AuthorizationRequest.builder().setAccount(Account(email, "com.google"))
                .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
            Identity.getAuthorizationClient(context).authorize(request)
                .addOnSuccessListener {
                    val pending = it.pendingIntent
                    if (pending != null) consent.launch(IntentSenderRequest.Builder(pending).build())
                    else vm.select(BackupDestination(email, true))
                }
                .addOnFailureListener { vm.failed() }
        }
    }
    return { browse ->
        vm.browsing = browse
        try {
            account.launch(AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null))
        } catch (_: android.content.ActivityNotFoundException) {
            vm.failed()
        }
    }
}

@Composable
private fun BackupPassword(restoring: Boolean, confirm: (String) -> Unit, cancel: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(R.string.backup_password)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (restoring) R.string.backup_replace else R.string.backup_hint))
                OutlinedTextField(password, { password = it }, singleLine = true,
                    label = { Text(stringResource(R.string.backup_password)) },
                    visualTransformation = PasswordVisualTransformation())
                if (!restoring) OutlinedTextField(repeat, { repeat = it }, singleLine = true,
                    label = { Text(stringResource(R.string.backup_repeat)) },
                    visualTransformation = PasswordVisualTransformation())
            }
        },
        confirmButton = {
            TextButton(onClick = { confirm(password) }, enabled = password.length >= 12 && (restoring || password == repeat)) {
                Text(stringResource(if (restoring) R.string.backup_restore else R.string.backup_enable))
            }
        },
        dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.action_cancel)) } }
    )
}
