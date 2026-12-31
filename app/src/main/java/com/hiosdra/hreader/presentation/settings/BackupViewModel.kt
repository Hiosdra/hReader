package com.hiosdra.hreader.presentation.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.usecase.settings.BackupDestination
import com.hiosdra.hreader.core.application.usecase.settings.BackupFile
import com.hiosdra.hreader.core.application.usecase.settings.BackupStatus
import com.hiosdra.hreader.core.application.usecase.settings.Backups
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class BackupViewModel(private val backups: Backups) : ViewModel() {
    var status by mutableStateOf(BackupStatus())
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<Int?>(null)
        private set
    var destination by mutableStateOf<BackupDestination?>(null)
        private set
    var files by mutableStateOf<List<BackupFile>>(emptyList())
        private set
    var file by mutableStateOf<String?>(null)
        private set
    var prompt by mutableStateOf(false)
        private set
    var browsing = false
    var email = ""

    fun refresh() = runOperation { }
    fun save() = runOperation { backups.save() }
    fun disable() = runOperation { backups.disable() }

    fun select(target: BackupDestination) {
        destination = target
        if (browsing) runOperation {
            files = backups.list(target)
            if (files.isEmpty()) message = R.string.backup_empty
        } else prompt = true
    }

    fun restore(id: String, local: Boolean = false) {
        if (local) destination = null
        files = emptyList()
        file = id
        prompt = true
    }

    fun cancel() {
        file = null
        files = emptyList()
        prompt = false
        destination = null
    }

    fun confirm(password: String) {
        val target = destination
        val id = file
        cancel()
        runOperation {
            if (id == null) backups.enable(checkNotNull(target), password)
            else {
                backups.restore(target, id, password)
                message = R.string.backup_restored
            }
        }
    }

    fun failed() {
        message = R.string.backup_error
    }

    private fun runOperation(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed()
            }
            try {
                status = backups.status()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status = BackupStatus(failed = true)
            } finally {
                busy = false
            }
        }
    }
}
