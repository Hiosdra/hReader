package com.hiosdra.hreader.adapter.backup

import android.app.Application
import android.net.Uri
import androidx.datastore.preferences.core.preferencesOf
import com.hiosdra.hreader.adapter.preferences.PreferenceStorage
import com.hiosdra.hreader.adapter.preferences.ReaderPreferenceKeys
import com.hiosdra.hreader.adapter.preferences.SyncPreferenceKeys
import com.hiosdra.hreader.core.application.port.out.SyncRequester
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
@ConscryptMode(ConscryptMode.Mode.OFF)
class SettingsRestoreTest {
    @Test
    fun restoreReplacesPreferencesOnlyAfterAuthenticationAndSurvivesRestart() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val file = context.cacheDir.resolve("fixture.hreader")
        val scale = ReaderPreferenceKeys.articleTextScale
        val input = SettingsArchive.encode(preferencesOf(scale to 1.25f))
        file.writeBytes(SettingsArchive.seal(input, "test password"))
        val uri = Uri.fromFile(file).toString()
        val storage = PreferenceStorage(context)
        val sync = mockk<SyncRequester>(relaxed = true)
        try {
            storage.awaitReady()
            storage.update {
                this[scale] = 1.5f
                this[SyncPreferenceKeys.syncCheckpoint] = "keep"
                this[ReaderPreferenceKeys.bionicReadingEnabled] = true
            }
            val backups = SettingsBackups(context, storage, sync) {}
            assertTrue(runCatching { backups.restore(null, uri, "wrong password") }.isFailure)
            assertEquals(1.5f, storage.get(scale))
            backups.restore(null, uri, "test password")
            verify(exactly = 1) { sync.schedulePeriodicSync() }
        } finally {
            storage.close()
        }
        val reopened = PreferenceStorage(context)
        try {
            reopened.awaitReady()
            assertEquals(1.25f, reopened.get(scale))
            assertEquals("keep", reopened.get(SyncPreferenceKeys.syncCheckpoint))
            assertEquals(null, reopened.get(ReaderPreferenceKeys.bionicReadingEnabled))
        } finally {
            reopened.close()
        }
    }
}
