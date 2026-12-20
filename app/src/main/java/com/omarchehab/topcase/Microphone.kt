package com.omarchehab.topcase

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.Looper
import com.omarchehab.topcase.core.MicWatch

/**
 * What goes with listening, whoever records. Whatever plays is asked to pause for that long, as for a phone call, and
 * Android tells it when to go on: only what played before does. And if another app gets the sound, [onDeaf] is called.
 */
class Microphone(context: Context, private val onDeaf: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val watch = MicWatch()
    private var taken = false
    private val quiet = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener {} // it is the microphone that matters
        .build()
    private val changes = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) = look()
    }
    private val sure = Runnable { if (taken && watch.isDeaf(now())) onDeaf() }

    /** Another app is recording too. */
    val shared get() = watch.shared

    fun take() {
        if (taken) return
        taken = true
        audio.requestAudioFocus(quiet) // refused during a call, when nothing plays anyway
        audio.registerAudioRecordingCallback(changes, main)
    }

    /** The recognizer is about to record. */
    fun expect() = watch.expect(now())

    fun release() {
        if (!taken) return
        taken = false
        main.removeCallbacks(sure)
        audio.unregisterAudioRecordingCallback(changes)
        audio.abandonAudioFocusRequest(quiet)
    }

    private fun look() {
        main.removeCallbacks(sure)
        if (watch.isDeaf(now())) main.postDelayed(sure, SURE_MS) // two apps that change places are both silent for a moment
    }

    private fun now() = audio.activeRecordingConfigurations.map { MicWatch.Recording(it.clientAudioSessionId, it.isClientSilenced) }

    private companion object { const val SURE_MS = 400L }
}
