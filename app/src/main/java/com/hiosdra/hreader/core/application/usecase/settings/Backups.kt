package com.hiosdra.hreader.core.application.usecase.settings

internal data class BackupDestination(val location: String, val drive: Boolean)
internal data class BackupFile(val id: String, val name: String)
internal data class BackupStatus(val destination: BackupDestination? = null, val lastSuccess: Long = 0, val failed: Boolean = false)

internal interface Backups {
    suspend fun status(): BackupStatus
    suspend fun enable(destination: BackupDestination, password: String)
    suspend fun disable()
    suspend fun save()
    suspend fun list(destination: BackupDestination): List<BackupFile>
    suspend fun restore(destination: BackupDestination?, id: String, password: String)
}
