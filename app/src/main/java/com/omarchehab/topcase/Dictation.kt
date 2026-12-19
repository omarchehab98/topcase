package com.omarchehab.topcase

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/**
 * Speech-to-text for the mic button, via the phone's own [SpeechRecognizer]. Listens utterance after
 * utterance until stopped or until nobody speaks. Prefers the on-device recognizer; falls back to the
 * phone's default one (which may use the network) when on-device has no model for the language.
 *
 * Main thread only, as SpeechRecognizer requires.
 */
class Dictation(
    private val context: Context,
    private val onWords: (words: String, final: Boolean) -> Unit,
    private val onListening: (Boolean) -> Unit,
    private val onProblem: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var onDevice = false
    private var onDeviceUnusable = false
    private var stopping = false

    /** True from [start] until the last words have arrived. */
    val active: Boolean get() = recognizer != null

    fun start() {
        if (active) return
        onDevice = !onDeviceUnusable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        if (!onDevice && !SpeechRecognizer.isRecognitionAvailable(context)) {
            onProblem("No speech recognition service on this phone")
            return
        }
        val r = if (onDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        recognizer = r
        stopping = false
        r.setRecognitionListener(Listener(r))
        r.startListening(intent())
        onListening(true)
    }

    /** Stop listening but still deliver the words already spoken. */
    fun stop() {
        if (!active) return
        if (stopping) { cancel(); return }
        stopping = true
        recognizer?.stopListening()
        onListening(false)
    }

    /** Stop at once; words not yet delivered are dropped. */
    fun cancel() {
        val r = recognizer ?: return
        recognizer = null
        r.cancel()
        // destroy() from inside one of the recognizer's own callbacks is unsafe, so defer it.
        main.post { r.destroy() }
        onListening(false)
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
        }
    }

    private inner class Listener(private val r: SpeechRecognizer) : RecognitionListener {
        private val current get() = recognizer === r // ignore callbacks from a cancelled session

        private fun words(b: Bundle?) =
            b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

        override fun onPartialResults(partialResults: Bundle?) {
            if (current) onWords(words(partialResults), false)
        }

        override fun onResults(results: Bundle?) {
            if (!current) return
            onWords(words(results), true)
            if (!current) return
            if (stopping) cancel() else r.startListening(intent())
        }

        override fun onError(error: Int) {
            if (!current) return
            Log.w(TAG, "speech error $error, onDevice=$onDevice")
            onWords("", true) // end the utterance, keeping whatever was already written
            val wasStopping = stopping
            val wasOnDevice = onDevice
            cancel()
            if (wasStopping) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Unit // silence
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                    if (wasOnDevice) { onDeviceUnusable = true; start() }
                    else onProblem("Speech recognition doesn't support this language")
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> onProblem("Microphone permission is off")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    onProblem("Speech recognition needs a connection")
                else -> onProblem("Dictation stopped (error $error)")
            }
        }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private companion object { const val TAG = "TopcaseDictation" }
}
