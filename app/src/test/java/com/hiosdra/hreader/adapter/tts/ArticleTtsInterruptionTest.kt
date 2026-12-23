package com.hiosdra.hreader.adapter.tts

import android.app.Application
import android.content.Intent
import android.media.AudioManager
import com.hiosdra.hreader.core.application.port.out.ArticleTtsPlaybackServiceControl
import com.hiosdra.hreader.core.application.port.out.TtsModelGateway
import com.hiosdra.hreader.core.application.port.out.TtsPreferences
import com.hiosdra.hreader.core.application.tts.TtsModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
@Config(application = ArticleTtsInterruptionTestApplication::class, sdk = [35])
class ArticleTtsInterruptionTest {
    private val application = RuntimeEnvironment.getApplication()
    private val audioManager = shadowOf(application.getSystemService(AudioManager::class.java))
    private val voiceReady = CountDownLatch(1)
    private val service = mockk<ArticleTtsPlaybackServiceControl>(relaxed = true) {
        every { start() } returns true
    }
    private val preferences = mockk<TtsPreferences>(relaxed = true) {
        every { getTtsModel() } returns TtsModel.ANDROID
    }
    private val player = ArticleTtsController(
        application,
        preferences,
        mockk<TtsModelGateway>(relaxed = true) {
            every { statuses } answers {
                voiceReady.await()
                MutableStateFlow(emptyMap())
            }
        },
        mockk(relaxed = true),
        service
    )

    @Before
    fun startReading() {
        player.play(7L, "Title", "<p>${"A sentence that is long enough to read. ".repeat(10)}</p>", TtsModel.ANDROID, null)
        assertEquals(7L, player.state.value.articleId)
    }

    @After
    fun stopReading() {
        player.stop()
        voiceReady.countDown()
    }

    @Test
    fun `other apps are asked to stop playing`() {
        assertEquals(AudioManager.AUDIOFOCUS_GAIN, focusRequest().focusGain)
        assertTrue(focusRequest().willPauseWhenDucked())
    }

    @Test
    fun `reading resumes by itself after a call or a short sound`() {
        for (loss in listOf(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)) {
            changeFocus(loss)
            assertTrue(player.state.value.isPaused)
            assertNull(audioManager.lastAbandonedAudioFocusRequest)

            changeFocus(AudioManager.AUDIOFOCUS_GAIN)
            assertFalse(player.state.value.isPaused)
        }
    }

    @Test
    fun `disconnecting headphones pauses until the reader resumes`() {
        disconnectHeadphones()
        assertTrue(player.state.value.isPaused)
        assertSame(focusRequest(), audioManager.lastAbandonedAudioFocusRequest)
        changeFocus(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(player.state.value.isPaused)

        player.resume()
        assertFalse(player.state.value.isPaused)
        disconnectHeadphones()
        assertTrue(player.state.value.isPaused)
    }

    @Test
    fun `headphones disconnected or a pause during a call prevent reading aloud after it`() {
        for (stayPaused in listOf(::disconnectHeadphones, player::pause)) {
            changeFocus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            stayPaused()
            changeFocus(AudioManager.AUDIOFOCUS_GAIN)
            assertTrue(player.state.value.isPaused)
            player.resume()
        }
    }

    @Test
    fun `resuming during a call is refused and reading still returns after it`() {
        changeFocus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        audioManager.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        player.resume()
        assertTrue(player.state.value.isPaused)

        changeFocus(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(player.state.value.isPaused)
        assertNull(player.state.value.error)
    }

    @Test
    fun `stopping lets go of the headphones receiver`() {
        assertEquals(1, headphoneReceivers())
        player.stop()
        assertEquals(0, headphoneReceivers())
    }

    private fun focusRequest() = audioManager.lastAudioFocusRequest.audioFocusRequest

    private fun changeFocus(change: Int) {
        audioManager.lastAudioFocusRequest.listener.onAudioFocusChange(change)
        ShadowLooper.idleMainLooper()
    }

    private fun disconnectHeadphones() {
        application.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        ShadowLooper.idleMainLooper()
    }

    private fun headphoneReceivers() = shadowOf(application).registeredReceivers.count {
        it.intentFilter.hasAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
    }
}

internal class ArticleTtsInterruptionTestApplication : Application()
