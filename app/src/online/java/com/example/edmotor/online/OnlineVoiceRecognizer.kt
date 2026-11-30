package com.example.edmotor.online

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

internal interface OnlineVoiceRecognizer {
    val isAvailable: Boolean
    val hasPermission: Boolean

    fun start(
        onPartial: (String) -> Unit,
        onResult: (String?) -> Unit,
        onError: (Int) -> Unit,
        onLevel: (Float) -> Unit,
        onSpeechStarted: () -> Unit = {}
    ): Boolean
    fun stop()
    fun cancel()
}

internal class AndroidOnlineVoiceRecognizer(context: Context) : OnlineVoiceRecognizer {
    private class Session(val recognizer: SpeechRecognizer, val onError: (Int) -> Unit)

    private val appContext = context.applicationContext
    private var session: Session? = null

    override val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    override val hasPermission: Boolean
        get() = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    override fun start(
        onPartial: (String) -> Unit,
        onResult: (String?) -> Unit,
        onError: (Int) -> Unit,
        onLevel: (Float) -> Unit,
        onSpeechStarted: () -> Unit
    ): Boolean {
        if (session != null || !hasPermission || !isAvailable) return false

        return try {
            val current = Session(SpeechRecognizer.createSpeechRecognizer(appContext), onError)
            session = current
            current.recognizer.setRecognitionListener(object : RecognitionListener {
                private var speechEnded = false

                override fun onPartialResults(results: Bundle?) {
                    if (session === current) results.recognizedVoiceQuery()?.let(onPartial)
                }

                override fun onResults(results: Bundle?) {
                    finish(current) { onResult(results.recognizedVoiceQuery()) }
                }

                override fun onError(error: Int) {
                    finish(current) { current.onError(error) }
                }

                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() {
                    if (session === current && !speechEnded) onSpeechStarted()
                }
                override fun onRmsChanged(rmsdB: Float) {
                    if (session === current && !speechEnded && rmsdB.isFinite()) {
                        // Approximate a visual range for Android recognizers with different scales.
                        val level = ((rmsdB + 2f) / 14f).coerceIn(0f, 1f)
                        onLevel(level * level * (3f - 2f * level))
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    speechEnded = true
                    if (session === current) onLevel(0f)
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            current.recognizer.startListening(voiceRecognitionIntent(partialResults = true))
            true
        } catch (_: SecurityException) {
            cancel()
            false
        } catch (_: IllegalStateException) {
            cancel()
            false
        } catch (_: UnsupportedOperationException) {
            cancel()
            false
        }
    }

    override fun stop() {
        val current = session ?: return
        try {
            current.recognizer.stopListening()
        } catch (_: SecurityException) {
            finish(current) { current.onError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) }
        } catch (_: IllegalStateException) {
            finish(current) { current.onError(SpeechRecognizer.ERROR_CLIENT) }
        }
    }

    override fun cancel() {
        val current = session ?: return
        session = null
        try {
            current.recognizer.cancel()
        } finally {
            current.recognizer.destroy()
        }
    }

    private fun finish(current: Session, onFinish: () -> Unit) {
        if (session !== current) return
        session = null
        current.recognizer.destroy()
        onFinish()
    }
}

internal fun voiceRecognitionIntent(partialResults: Boolean): Intent =
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CO")
        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Di el repuesto que buscas")
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partialResults)
        .apply {
            if (partialResults) {
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2_000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3_000L)
            }
        }

internal fun List<String>?.firstVoiceQuery(): String? =
    this?.firstNotNullOfOrNull { it.trim().takeIf(String::isNotEmpty) }

private fun Bundle?.recognizedVoiceQuery(): String? =
    this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).firstVoiceQuery()
