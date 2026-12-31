package com.hiosdra.hreader.adapter.backup

import android.content.Context
import androidx.core.net.toUri
import com.hiosdra.hreader.adapter.preferences.SecretPreferenceKeys
import com.hiosdra.hreader.adapter.preferences.PreferenceStorage
import com.hiosdra.hreader.adapter.preferences.defaultSecretCipher
import com.hiosdra.hreader.core.application.port.out.SyncRequester
import com.hiosdra.hreader.core.application.usecase.settings.BackupDestination
import com.hiosdra.hreader.core.application.usecase.settings.BackupFile
import com.hiosdra.hreader.core.application.usecase.settings.BackupStatus
import com.hiosdra.hreader.core.application.usecase.settings.Backups
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

internal class SettingsBackups(
    private val context: Context,
    private val storage: PreferenceStorage,
    private val sync: SyncRequester,
    private val schedule: (Boolean?) -> Unit
) : Backups {
    private val lock = Mutex()
    private val key = SecretPreferenceKeys.backupConfiguration
    private val cipher = defaultSecretCipher()
    private val timestamp = DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss-SSS", java.util.Locale.ROOT)
        .withZone(ZoneOffset.UTC)

    private suspend fun <T> serialized(action: suspend () -> T) = withContext(Dispatchers.IO) {
        lock.withLock {
            storage.awaitReady()
            action()
        }
    }

    private fun config() = storage.getSecret(key)?.let { JSONObject(cipher.decrypt(it)) }

    private fun JSONObject.destination() = BackupDestination(getString("location"), getBoolean("drive"))

    private suspend fun persist(config: JSONObject?) {
        val encrypted = config?.let { cipher.encrypt(it.toString()) }
        storage.updateSecrets { if (encrypted == null) remove(key) else this[key] = encrypted }
        storage.awaitWrites()
    }

    override suspend fun status() = serialized {
        val config = config()
        BackupStatus(config?.destination(), config?.optLong("last") ?: 0L, config?.optBoolean("failed") == true)
    }

    override suspend fun enable(destination: BackupDestination, password: String) = serialized {
        require(password.length >= 12)
        val old = config()
        val owner = old?.optString("owner") ?: UUID.randomUUID().toString()
        val settings = JSONObject().put("drive", destination.drive).put("location", destination.location)
            .put("password", password).put("owner", owner)
        write(settings)
        persist(settings)
        schedule(destination.drive)
    }

    override suspend fun disable() = serialized {
        persist(null)
        schedule(null)
    }

    override suspend fun save() = serialized {
        val settings = config() ?: return@serialized
        try {
            write(settings)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            persist(settings.put("failed", true))
            throw error
        }
        persist(settings)
    }

    private suspend fun write(settings: JSONObject) {
        storage.awaitWrites()
        val data = SettingsArchive.encode(storage.currentPreferences())
        val password = settings.getString("password")
        val archive = SettingsArchive.seal(data, password)
        val folder = folder(settings.destination())
        val now = Instant.now()
        val prefix = "hReader-${settings.getString("owner")}-"
        folder.saveVerified(prefix, timestamp.format(now), archive)
        settings.put("last", now.toEpochMilli()).put("failed", false)
    }

    private fun folder(destination: BackupDestination): BackupFolder =
        if (destination.drive) DriveFolder(context, destination.location)
        else LocalFolder(context.contentResolver, destination.location.toUri())

    override suspend fun list(destination: BackupDestination) = serialized {
        folder(destination).list().filter { it.name.startsWith("hReader-") && it.name.endsWith(".hreader") }
            .sortedByDescending { it.name.takeLast(31) }
    }

    override suspend fun restore(destination: BackupDestination?, id: String, password: String) = serialized {
        val bytes = destination?.let { folder(it).read(id) }
            ?: checkNotNull(context.contentResolver.openInputStream(id.toUri())).readArchive()
        val values = SettingsArchive.open(bytes, password)
        storage.update {
            SettingsArchive.keys.forEach { remove(it) }
            values.asMap().forEach { (key, value) ->
                @Suppress("UNCHECKED_CAST")
                this[key as androidx.datastore.preferences.core.Preferences.Key<Any>] = value
            }
        }
        storage.awaitWrites()
        sync.schedulePeriodicSync()
    }
}

internal fun BackupFolder.saveVerified(prefix: String, date: String, archive: ByteArray) {
    val existing = list().filter { it.name.startsWith(prefix) && it.name.endsWith(".hreader") }
    val id = write("$prefix$date.hreader", archive)
    try {
        check(read(id).contentEquals(archive))
    } catch (error: Exception) {
        runCatching { delete(id) }.exceptionOrNull()?.let(error::addSuppressed)
        throw error
    }
    existing.sortedByDescending(BackupFile::name).drop(6).forEach { delete(it.id) }
}
