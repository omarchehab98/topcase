package com.omarchehab.topcase

import android.annotation.TargetApi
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
 * utterance until stopped or until nobody speaks. Only the recognizer that works on the phone is used: the
 * usual one may send what was said over the network.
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
    private var stopping = false

    /** True from [start] until the last words have arrived. */
    val active: Boolean get() = recognizer != null

    fun start() {
        if (active) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            onProblem("This phone can't dictate without the internet")
            return
        }
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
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

    /** Asks the phone for its language's speech model, which Android gets by itself. */
    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private fun download() {
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        r.triggerModelDownload(intent())
        main.postDelayed({ r.destroy() }, DOWNLOAD_MS)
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
            Log.w(TAG, "speech error $error")
            onWords("", true) // end the utterance, keeping whatever was already written
            val wasStopping = stopping
            cancel()
            if (wasStopping) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Unit // silence
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) download()
                    onProblem("Getting your language ready. Try again in a minute")
                }
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> onProblem("This phone can't dictate your language without the internet")
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> onProblem("Microphone permission is off")
                else -> onProblem("Dictation stopped")
            }
        }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private companion object {
        const val TAG = "TopcaseDictation"
        const val DOWNLOAD_MS = 10_000L // to pass the request on; the download itself is Android's
    }
}
