package com.omarchehab.topcase

import android.annotation.TargetApi
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.omarchehab.topcase.core.Utterance

/**
 * Speech-to-text for the mic button, via the phone's own [SpeechRecognizer]. Listens utterance after
 * utterance until stopped, through pauses to look or to click, or until nobody has spoken for long. Only the recognizer that works on the phone is used: the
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
    private val microphone = Microphone(context, ::lost)
    private val utterance = Utterance()
    private var heardMs = 0L
    private var recognizer: SpeechRecognizer? = null
    private var stopping = false
    private var again = false // asked to go on while the last words were still on their way
    private var then: (() -> Unit)? = null

    /** True while it takes in what is said. */
    var listening = false
        private set

    /** True from [start] until the last words have arrived. */
    val active: Boolean get() = recognizer != null

    fun start() {
        if (active) {
            if (stopping && !again) { again = true; listen(true) }
            return
        }
        onWords("", true) // whatever was cut short stays, and what is said now comes after it
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            onProblem("This phone can't dictate offline")
            return
        }
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        recognizer = r
        stopping = false
        heardMs = SystemClock.uptimeMillis()
        r.setRecognitionListener(Listener(r))
        microphone.take()
        listenWith(r)
        listen(true)
    }

    private fun listenWith(r: SpeechRecognizer) {
        utterance.end()
        microphone.expect()
        r.startListening(intent())
    }

    private fun listen(on: Boolean) {
        listening = on
        if (on) microphone.take() else microphone.release()
        onListening(on)
    }

    /** What is said from here on goes elsewhere. Listening goes on, so nothing is missed. */
    fun split() {
        hurry()
        if (!listening) return // the last words are still for where they were said
        onWords("", true)
        utterance.split()
    }

    /** Another app gets the sound. Better to say so than to seem to listen. */
    private fun lost() {
        if (!listening) return
        onWords("", true)
        cancel()
        onProblem(TAKEN)
    }

    /** Stop listening but still deliver the words already spoken. */
    fun stop() {
        if (!active) return
        if (stopping) { if (again) { again = false; listen(false) }; return }
        stopping = true
        recognizer?.stopListening()
        main.postDelayed(late, LATE_MS)
        listen(false)
    }

    /** Do [next] once the words said so far have arrived, and go on listening. */
    fun finish(next: () -> Unit) {
        hurry()
        if (!active) return next()
        then = next
        if (stopping) return
        stopping = true
        again = true
        recognizer?.stopListening()
        main.postDelayed(late, LATE_MS)
    }

    /** Something else is done already, so what waits for the last words waits no longer. */
    fun hurry() { if (then != null) late.run() }

    private val late = Runnable { onWords("", true); ended() }

    /** The last words are in. */
    private fun ended() {
        val more = again
        release()
        if (more) start() else listen(false)
    }

    /** Stop at once; words not yet delivered are dropped. */
    fun cancel() {
        if (!active) return
        release()
        listen(false)
    }

    private fun release() {
        val r = recognizer ?: return
        val next = then
        recognizer = null; again = false; then = null
        utterance.end()
        main.removeCallbacks(late)
        r.cancel()
        // destroy() from inside one of the recognizer's own callbacks is unsafe, so defer it.
        main.post { r.destroy() }
        next?.invoke()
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

        private fun tell(guess: String, final: Boolean) {
            if (guess.isNotBlank()) heardMs = SystemClock.uptimeMillis()
            onWords(utterance.rest(guess), final)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (current) tell(words(partialResults), false)
        }

        override fun onResults(results: Bundle?) {
            if (!current) return
            tell(words(results), true)
            if (!current) return
            if (stopping) ended() else listenWith(r)
        }

        override fun onError(error: Int) {
            if (!current) return
            Log.w(TAG, "speech error $error")
            onWords("", true) // end the utterance, keeping whatever was already written
            if (!current) return
            if (stopping) return ended()
            val silence = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            if (silence && !microphone.shared && SystemClock.uptimeMillis() - heardMs < QUIET_MS) {
                main.postDelayed({ if (current && !stopping) listenWith(r) }, AGAIN_MS)
                return
            }
            cancel()
            if (microphone.shared && (silence || error == SpeechRecognizer.ERROR_AUDIO || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY)) return onProblem(TAKEN)
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> onProblem("Stopped listening") // silence
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) download()
                    onProblem("Getting your language. Try in a minute")
                }
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> onProblem("Can't dictate your language offline")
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
        const val TAKEN = "Another app has the microphone"
        const val AGAIN_MS = 100L // so that a recognizer that only fails can't keep the phone busy
        const val QUIET_MS = 60_000L // longer than it takes to find the next field
        const val LATE_MS = 1500L // longer than the last words take
        const val DOWNLOAD_MS = 10_000L // to pass the request on; the download itself is Android's
    }
}
