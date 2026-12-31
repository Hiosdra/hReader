package com.hiosdra.hreader.adapter.backup

import androidx.datastore.preferences.core.preferencesOf
import com.hiosdra.hreader.adapter.preferences.CurationPreferenceKeys
import com.hiosdra.hreader.adapter.preferences.ReaderPreferenceKeys
import com.hiosdra.hreader.adapter.preferences.SecretPreferenceKeys
import com.hiosdra.hreader.adapter.preferences.SyncPreferenceKeys
import com.hiosdra.hreader.adapter.preferences.TtsPreferenceKeys
import com.hiosdra.hreader.core.application.usecase.settings.BackupFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsArchiveTest {
    @Test
    fun roundTripExcludesCredentialsAndCheckpoint() {
        val settings = preferencesOf(
            ReaderPreferenceKeys.articleTextScale to 1.25f,
            SyncPreferenceKeys.imageDownloadEnabled to false,
            SyncPreferenceKeys.quietHoursStart to 23,
            TtsPreferenceKeys.ttsLanguageOverrides to setOf("pl", "en"),
            CurationPreferenceKeys.curationState to "ż".repeat(70000)
        )
        val input = settings.toMutablePreferences().apply {
            this[SecretPreferenceKeys.openRouterApiKey] = "fixture"
            this[SyncPreferenceKeys.syncCheckpoint] = "stale"
        }
        val bytes = SettingsArchive.seal(SettingsArchive.encode(input), "test password")
        assertEquals(settings, SettingsArchive.open(bytes, "test password"))
        assertTrue(runCatching { SettingsArchive.open(bytes, "wrong password") }.isFailure)
        bytes[bytes.lastIndex] = bytes.last().toInt().inv().toByte()
        assertTrue(runCatching { SettingsArchive.open(bytes, "test password") }.isFailure)
    }

    @Test
    fun verificationPrecedesRotationAndOtherDevicesStayUntouched() {
        val deleted = mutableListOf<String>()
        var corrupted = true
        val folder = object : BackupFolder {
            override fun list() = (1..9).map { BackupFile("$it", "mine-$it.hreader") } +
                BackupFile("other", "other-1.hreader")
            override fun write(name: String, data: ByteArray) = "new"
            override fun read(id: String) = if (corrupted) byteArrayOf() else byteArrayOf(1)
            override fun delete(id: String) { deleted.add(id) }
        }
        assertTrue(runCatching { folder.saveVerified("mine-", "new", byteArrayOf(1)) }.isFailure)
        assertEquals(listOf("new"), deleted)
        deleted.clear()
        corrupted = false
        folder.saveVerified("mine-", "new", byteArrayOf(1))
        assertEquals(listOf("3", "2", "1"), deleted)
    }
}
