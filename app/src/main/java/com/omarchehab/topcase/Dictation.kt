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
import com.omarchehab.topcase.core.Key
import com.omarchehab.topcase.core.Listening
import com.omarchehab.topcase.core.Listening.Ending
import com.omarchehab.topcase.core.Listening.Event
import com.omarchehab.topcase.core.Listening.Off
import com.omarchehab.topcase.core.Listening.On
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
    private val onKey: (Key.Press) -> Unit,
    private val onListening: (Boolean) -> Unit,
    private val onProblem: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val microphone = Microphone(context, ::lost)
    private val utterance = Utterance()
    private var heardMs = 0L
    private var recognizer: SpeechRecognizer? = null
    private var state: Listening = Off

    /** True while it takes in what is said. */
    val listening get() = state.hears

    /** True from [start] until the last words have arrived. */
    val active get() = state != Off

    fun start() = go(Event.Start)

    /** Stop listening but still deliver the words already spoken. */
    fun stop() = go(Event.Stop)

    /** Stop at once; words not yet delivered are dropped. */
    fun cancel() = go(Event.Cancel)

    /** Something else is done already, so what waits for the last words waits no longer. */
    fun hurry() = go(Event.Hurry, last = "")

    /** Press [key] once the words said so far have arrived, and go on listening. */
    fun press(key: Key.Press) {
        hurry()
        if (active) go(Event.Press(key)) else onKey(key)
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

    /**
     * The only way from one state to another; what there is to do follows from the two. [last] are the last words, written
     * before a key that waited for them is pressed. Writing them may lead back here, so [state] is read afresh after it.
     */
    private fun go(event: Event, last: String? = null) {
        val was = state
        state = was.on(event)
        if (state == was) return
        last?.let { onWords(it, true) }
        val ended = was is Ending && state !is Ending
        if (ended || state == Off) release()
        if (was == On && state is Ending) { recognizer?.stopListening(); main.postDelayed(late, LATE_MS) }
        if (ended) (was as Ending).key?.let(onKey)
        if (state == On && recognizer == null) open()
        if (listening) microphone.take() else microphone.release()
        if (listening != was.hears) onListening(listening)
    }

    private val late = Runnable { go(Event.Done, last = "") }

    private fun open() {
        onWords("", true) // whatever was cut short stays, and what is said now comes after it
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            cancel()
            onProblem("This phone can't dictate offline")
            return
        }
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        recognizer = r
        heardMs = SystemClock.uptimeMillis()
        r.setRecognitionListener(Listener(r))
        microphone.take()
        listenWith(r)
    }

    private fun listenWith(r: SpeechRecognizer) {
        utterance.end()
        microphone.expect()
        r.startListening(intent())
    }

    private fun release() {
        val r = recognizer ?: return
        recognizer = null
        utterance.end()
        main.removeCallbacks(late)
        r.cancel()
        // destroy() from inside one of the recognizer's own callbacks is unsafe, so defer it.
        main.post { r.destroy() }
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

        private fun heard(guess: String): String {
            if (guess.isNotBlank()) heardMs = SystemClock.uptimeMillis()
            return utterance.rest(guess)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (current) onWords(heard(words(partialResults)), false)
        }

        override fun onResults(results: Bundle?) {
            if (!current) return
            val said = heard(words(results))
            if (state is Ending) return go(Event.Done, said)
            onWords(said, true)
            if (current) listenWith(r)
        }

        override fun onError(error: Int) {
            if (!current) return
            Log.w(TAG, "speech error $error")
            if (state is Ending) return go(Event.Done, last = "")
            onWords("", true) // end the utterance, keeping whatever was already written
            if (!current) return
            val silence = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            if (silence && !microphone.shared && SystemClock.uptimeMillis() - heardMs < QUIET_MS) {
                main.postDelayed({ if (current && state == On) listenWith(r) }, AGAIN_MS)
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
