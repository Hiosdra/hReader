package com.hiosdra.hreader.entrypoint.tts

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.port.out.ArticleTtsPlayer
import com.hiosdra.hreader.core.application.port.out.ArticleTtsState
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowPowerManager

@RunWith(RobolectricTestRunner::class)
@Config(application = ArticleTtsPlaybackServiceTestApplication::class, sdk = [35])
class ArticleTtsPlaybackServiceTest {
    private val application = RuntimeEnvironment.getApplication()
    private val reading = ArticleTtsState(
        articleId = 1L,
        title = "Title",
        isPlaying = true,
        totalChunks = 4,
        paragraphCount = 3
    )
    private val playerState = MutableStateFlow(reading)
    private val player = mockk<ArticleTtsPlayer>(relaxed = true) { every { state } returns playerState }

    @Before
    fun setUp() {
        startKoin { modules(module { single { player } }) }
    }

    @After
    fun tearDown() = stopKoin()

    @Test
    fun `the phone stays awake only while an article is being read`() {
        val service = startService()
        val wakeLock = ShadowPowerManager.getLatestWakeLock()
        assertTrue(wakeLock.isHeld)

        show(reading.copy(isPlaying = false, isPaused = true))
        assertFalse(wakeLock.isHeld)
        show(reading.copy(isPlaying = false, isPreparing = true))
        assertTrue(wakeLock.isHeld)
        show(ArticleTtsState())
        assertFalse(wakeLock.isHeld)

        show(reading)
        service.destroy()
        assertFalse(wakeLock.isHeld)
    }

    @Test
    fun `the lock screen gets a media player with matching controls`() {
        startService()
        assertEquals(
            listOf(R.string.tts_previous_paragraph, R.string.tts_pause, R.string.tts_next_paragraph, R.string.tts_stop)
                .map(application::getString),
            shownNotification().actions.map { it.title.toString() }
        )
        assertEquals(4, shownNotification().actions.map { it.getIcon().resId }.toSet().size)
        assertEquals(Notification.MediaStyle::class.java.name, shownNotification().extras.getString(Notification.EXTRA_TEMPLATE))
        assertNotNull(
            shownNotification().extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        )

        show(reading.copy(isPlaying = false, isPaused = true))
        assertEquals(application.getString(R.string.tts_resume), shownNotification().actions[1].title)
        shadowOf(shownNotification().actions[0].actionIntent).savedIntent.let(::deliver)
        verify { player.skipToPreviousParagraph() }
    }

    @Test
    fun `a pause during preparation is reported as paused`() {
        val state = articleTtsPlaybackState(application, reading.copy(isPreparing = true, isPaused = true))

        assertEquals(PlaybackState.STATE_PAUSED, state.state)
        assertTrue(state.actions and PlaybackState.ACTION_PLAY != 0L)
        assertEquals(CUSTOM_ACTION_STOP, state.customActions.single().action)
    }

    private val controller by lazy {
        Robolectric.buildService(ArticleTtsPlaybackService::class.java).create()
    }

    private fun startService() = controller.also {
        deliver(Intent(ArticleTtsPlaybackService.ACTION_START))
    }

    private fun deliver(intent: Intent) {
        controller.get().onStartCommand(intent, 0, 1)
        ShadowLooper.idleMainLooper()
    }

    private fun show(state: ArticleTtsState) {
        playerState.value = state
        ShadowLooper.idleMainLooper()
    }

    private fun shownNotification(): Notification =
        shadowOf(application.getSystemService(NotificationManager::class.java)).allNotifications.single()
}

internal class ArticleTtsPlaybackServiceTestApplication : Application()
