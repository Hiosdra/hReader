package com.hiosdra.hreader.adapter.tts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.core.content.ContextCompat

internal class SpeechAudioFocus(
    private val context: Context,
    attributes: AudioAttributes,
    private val listener: Listener
) {
    interface Listener {
        fun onInterrupted()
        fun onInterruptionEnded()
        fun onHeadphonesDisconnected()
        fun onFocusLost()
    }

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var isHeld = false
    private var isInterrupted = false
    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(::onFocusChange)
        .build()
    private val headphonesReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (isHeld && intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                listener.onHeadphonesDisconnected()
            }
        }
    }

    fun acquire(): Boolean {
        if (audioManager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        isInterrupted = false
        if (isHeld) return true
        isHeld = true
        ContextCompat.registerReceiver(
            context,
            headphonesReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        return true
    }

    fun release() {
        if (!isHeld) return
        isHeld = false
        isInterrupted = false
        context.unregisterReceiver(headphonesReceiver)
        audioManager.abandonAudioFocusRequest(request)
    }

    private fun onFocusChange(change: Int) {
        if (!isHeld) return
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                isInterrupted = true
                listener.onInterrupted()
            }
            AudioManager.AUDIOFOCUS_GAIN -> if (isInterrupted) {
                isInterrupted = false
                listener.onInterruptionEnded()
            }
            AudioManager.AUDIOFOCUS_LOSS -> listener.onFocusLost()
        }
    }
}
