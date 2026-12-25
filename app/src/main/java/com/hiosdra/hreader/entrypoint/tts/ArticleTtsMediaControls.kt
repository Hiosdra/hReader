package com.hiosdra.hreader.entrypoint.tts

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.media.session.MediaSession
import android.media.session.PlaybackState
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.port.out.ArticleTtsState
import com.hiosdra.hreader.entrypoint.notification.NotificationChannels

internal const val CUSTOM_ACTION_STOP = "com.hiosdra.hreader.action.TTS_STOP"

internal class ArticleTtsControlIntents(
    val open: PendingIntent,
    val pause: PendingIntent,
    val resume: PendingIntent,
    val previousParagraph: PendingIntent,
    val nextParagraph: PendingIntent,
    val stop: PendingIntent
)

internal fun ArticleTtsState.isReading(): Boolean = articleId != null && !isPaused && (isPreparing || isPlaying)

internal fun articleTtsPlaybackState(context: Context, state: ArticleTtsState): PlaybackState {
    val playback = when {
        state.isPaused -> PlaybackState.STATE_PAUSED
        state.isPreparing -> PlaybackState.STATE_BUFFERING
        state.isPlaying -> PlaybackState.STATE_PLAYING
        else -> PlaybackState.STATE_NONE
    }
    val playbackActions = PlaybackState.ACTION_STOP or PlaybackState.ACTION_PLAY_PAUSE or
        if (state.isPaused) PlaybackState.ACTION_PLAY else PlaybackState.ACTION_PAUSE
    val paragraphActions = if (state.canSkipParagraphs) {
        PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SKIP_TO_NEXT
    } else {
        0L
    }
    return PlaybackState.Builder()
        .setActions(playbackActions or paragraphActions)
        .addCustomAction(CUSTOM_ACTION_STOP, context.getString(R.string.tts_stop), R.drawable.ic_stop_24)
        .setState(playback, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
        .build()
}

internal fun articleTtsNotification(
    context: Context,
    state: ArticleTtsState,
    session: MediaSession.Token,
    intents: ArticleTtsControlIntents
): Notification {
    val actions = buildList {
        if (state.canSkipParagraphs) {
            add(context.action(R.drawable.ic_skip_previous_24, R.string.tts_previous_paragraph, intents.previousParagraph))
        }
        add(
            if (state.isPaused) {
                context.action(R.drawable.ic_play_arrow_24, R.string.tts_resume, intents.resume)
            } else {
                context.action(R.drawable.ic_pause_24, R.string.tts_pause, intents.pause)
            }
        )
        if (state.hasNextParagraph) {
            add(context.action(R.drawable.ic_skip_next_24, R.string.tts_next_paragraph, intents.nextParagraph))
        }
        add(context.action(R.drawable.ic_stop_24, R.string.tts_stop, intents.stop))
    }
    val compactActions = IntArray(minOf(actions.size, MAX_COMPACT_ACTIONS)) { it }
    return Notification.Builder(context, NotificationChannels.TTS)
        .setSmallIcon(R.drawable.ic_launcher_monochrome)
        .setContentTitle(state.title.ifBlank { context.getString(R.string.notification_tts_title) })
        .setContentText(context.statusText(state))
        .setContentIntent(intents.open)
        .setDeleteIntent(intents.stop)
        .setCategory(Notification.CATEGORY_TRANSPORT)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setStyle(
            Notification.MediaStyle()
                .setMediaSession(session)
                .setShowActionsInCompactView(*compactActions)
        )
        .apply { actions.forEach(::addAction) }
        .build()
}

private const val MAX_COMPACT_ACTIONS = 3

private fun Context.action(icon: Int, label: Int, intent: PendingIntent): Notification.Action =
    Notification.Action.Builder(Icon.createWithResource(this, icon), getString(label), intent).build()

internal fun Context.statusText(state: ArticleTtsState): String = when {
    state.error != null -> state.error
    state.isPaused -> getString(R.string.tts_paused)
    state.isPreparing -> getString(
        R.string.tts_preparing_voice,
        state.model?.let { getString(it.displayNameRes) } ?: getString(R.string.tts_voice_model_default)
    )
    state.totalChunks > 0 -> getString(R.string.tts_chunk_progress, state.currentChunk + 1, state.totalChunks)
    else -> getString(R.string.notification_tts_title)
}
