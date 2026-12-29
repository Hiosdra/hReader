package com.hiosdra.hreader.entrypoint.tts

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.hiosdra.hreader.MainActivity
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.port.out.ArticleTtsPlayer
import com.hiosdra.hreader.core.application.port.out.ArticleTtsState
import com.hiosdra.hreader.entrypoint.notification.NotificationChannels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class ArticleTtsPlaybackService : Service() {
    companion object {
        const val ACTION_START = "com.hiosdra.hreader.action.TTS_START"
        private const val ACTION_PAUSE = "com.hiosdra.hreader.action.TTS_PAUSE"
        private const val ACTION_RESUME = "com.hiosdra.hreader.action.TTS_RESUME"
        private const val ACTION_STOP = "com.hiosdra.hreader.action.TTS_STOP"
        private const val ACTION_NEXT_PARAGRAPH = "com.hiosdra.hreader.action.TTS_NEXT_PARAGRAPH"
        private const val ACTION_PREVIOUS_PARAGRAPH = "com.hiosdra.hreader.action.TTS_PREVIOUS_PARAGRAPH"
        private const val WAKE_LOCK_TAG = "hreader:tts"
        private const val WAKE_LOCK_TIMEOUT_MILLIS = 10 * 60 * 1_000L
        private const val NOTIFICATION_ID = 4201
        private const val REQUEST_CONTENT = 4202
        private const val REQUEST_PAUSE = 4203
        private const val REQUEST_RESUME = 4204
        private const val REQUEST_STOP = 4205
        private const val REQUEST_NEXT_PARAGRAPH = 4206
        private const val REQUEST_PREVIOUS_PARAGRAPH = 4207
    }

    private val player: ArticleTtsPlayer by inject()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var mediaSession: MediaSession
    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
            .apply { setReferenceCounted(false) }
    }
    private val controlIntents by lazy {
        ArticleTtsControlIntents(
            open = contentIntent(),
            pause = actionIntent(ACTION_PAUSE, REQUEST_PAUSE),
            resume = actionIntent(ACTION_RESUME, REQUEST_RESUME),
            previousParagraph = actionIntent(ACTION_PREVIOUS_PARAGRAPH, REQUEST_PREVIOUS_PARAGRAPH),
            nextParagraph = actionIntent(ACTION_NEXT_PARAGRAPH, REQUEST_NEXT_PARAGRAPH),
            stop = actionIntent(ACTION_STOP, REQUEST_STOP)
        )
    }
    private var stateJob: Job? = null
    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensure(this)
        mediaSession = MediaSession(this, getString(R.string.notification_tts_title)).apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = this@ArticleTtsPlaybackService.player.resume()

                override fun onPause() = this@ArticleTtsPlaybackService.player.pause()

                override fun onStop() = this@ArticleTtsPlaybackService.player.stop()

                override fun onSkipToNext() = this@ArticleTtsPlaybackService.player.skipToNextParagraph()

                override fun onSkipToPrevious() =
                    this@ArticleTtsPlaybackService.player.skipToPreviousParagraph()

                override fun onCustomAction(action: String, extras: Bundle?) {
                    if (action == CUSTOM_ACTION_STOP) onStop()
                }
            })
            setSessionActivity(contentIntent())
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startPlayback()
            ACTION_PAUSE -> player.pause()
            ACTION_RESUME -> player.resume()
            ACTION_NEXT_PARAGRAPH -> player.skipToNextParagraph()
            ACTION_PREVIOUS_PARAGRAPH -> player.skipToPreviousParagraph()
            ACTION_STOP -> {
                player.stop()
                stopSelfResult(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stateJob?.cancel()
        if (wakeLock.isHeld) wakeLock.release()
        mediaSession.isActive = false
        mediaSession.release()
        player.stopFromService()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startPlayback() {
        if (!foregroundStarted) {
            foregroundStarted = true
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification(player.state.value),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
            mediaSession.isActive = true
            observeState()
        }
        updateState(player.state.value)
    }

    private fun observeState() {
        stateJob = serviceScope.launch {
            player.state.distinctUntilChangedBy { it.copy(synthesis = null) }.collectLatest(::updateState)
        }
    }

    private fun updateState(state: ArticleTtsState) {
        if (!foregroundStarted) return
        keepAwakeWhileReading(state)
        if (state.articleId == null) {
            mediaSession.isActive = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        mediaSession.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, state.title)
                .build()
        )
        mediaSession.setPlaybackState(articleTtsPlaybackState(this, state))
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification(state))
    }

    private fun keepAwakeWhileReading(state: ArticleTtsState) {
        if (state.isReading()) {
            wakeLock.acquire(WAKE_LOCK_TIMEOUT_MILLIS)
        } else if (wakeLock.isHeld) {
            wakeLock.release()
        }
    }

    private fun notification(state: ArticleTtsState): Notification =
        articleTtsNotification(this, state, mediaSession.sessionToken, controlIntents)

    private fun contentIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        REQUEST_CONTENT,
        Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun actionIntent(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
        this,
        requestCode,
        Intent(this, ArticleTtsPlaybackService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}
