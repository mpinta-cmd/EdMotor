package com.example.edmotor.online

import android.speech.SpeechRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class ContinuingOnlineVoiceRecognizer(
    private val transport: OnlineVoiceRecognizer,
    private val scope: CoroutineScope
) : OnlineVoiceRecognizer {
    private class Segment {
        var partial = ""
    }

    private class Dictation(
        val onPartial: (String) -> Unit,
        val onResult: (String?) -> Unit,
        val onError: (Int) -> Unit,
        val onLevel: (Float) -> Unit,
        val onSpeechStarted: () -> Unit
    ) {
        var completed = ""
        var segment: Segment? = null
        var restart: Job? = null
        var inactivity: Job? = null
        var emptyRestarts = 0
        var stopping = false

        fun withSegment(words: String): String = when {
            completed.isEmpty() -> words
            words.isEmpty() -> completed
            else -> "$completed $words"
        }
    }

    private var dictation: Dictation? = null

    override val isAvailable get() = transport.isAvailable
    override val hasPermission get() = transport.hasPermission

    override fun start(
        onPartial: (String) -> Unit,
        onResult: (String?) -> Unit,
        onError: (Int) -> Unit,
        onLevel: (Float) -> Unit,
        onSpeechStarted: () -> Unit
    ): Boolean {
        if (dictation != null) return false
        val current = Dictation(onPartial, onResult, onError, onLevel, onSpeechStarted)
        dictation = current
        if (startSegment(current)) return true
        clear(current)
        return false
    }

    override fun stop() {
        val current = dictation ?: return
        if (current.stopping) return
        current.stopping = true
        current.restart?.cancel()
        current.inactivity?.cancel()
        if (current.segment != null) transport.stop()
        else finish(current)
    }

    override fun cancel() {
        val current = dictation ?: return
        clear(current)
        transport.cancel()
    }

    private fun startSegment(current: Dictation): Boolean {
        val segment = Segment()
        current.segment = segment
        val started = transport.start(
            onPartial = { text ->
                val words = text.trim()
                if (isActive(current, segment) && words.isNotEmpty() && words != segment.partial) {
                    segment.partial = words
                    refreshInactivity(current)
                    current.onPartial(current.withSegment(words))
                }
            },
            onResult = { text -> completeSegment(current, segment, text) },
            onError = { error -> completeSegment(current, segment, error = error) },
            onLevel = { level ->
                if (isActive(current, segment) && !current.stopping) current.onLevel(level)
            },
            onSpeechStarted = {
                if (isActive(current, segment) && !current.stopping) {
                    refreshInactivity(current)
                    current.onSpeechStarted()
                }
            }
        )
        if (started || !isActive(current, segment)) return true
        current.segment = null
        return false
    }

    private fun completeSegment(
        current: Dictation,
        segment: Segment,
        text: String? = null,
        error: Int? = null
    ) {
        if (!isActive(current, segment)) return
        val words = text?.trim().orEmpty().ifEmpty { segment.partial }
        current.completed = current.withSegment(words)
        current.segment = null

        val silence = error == null || error == SpeechRecognizer.ERROR_NO_MATCH ||
            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        when {
            current.stopping || !silence -> finish(current, error = error)
            words.isNotEmpty() -> {
                current.emptyRestarts = 0
                refreshInactivity(current)
                scheduleRestart(current, SEGMENT_RESTART_MILLIS)
                current.onLevel(0f)
                if (dictation === current) current.onPartial(current.completed)
            }
            current.completed.isNotEmpty() && current.emptyRestarts < MAX_EMPTY_RESTARTS -> {
                current.emptyRestarts++
                scheduleRestart(current, EMPTY_RESTART_MILLIS)
                current.onLevel(0f)
            }
            else -> finish(current, error = error)
        }
    }

    private fun isActive(current: Dictation, segment: Segment): Boolean =
        dictation === current && current.segment === segment

    private fun scheduleRestart(current: Dictation, delayMillis: Long) {
        current.restart = scope.launch {
            delay(delayMillis)
            if (dictation !== current || current.stopping) return@launch
            current.restart = null
            if (!startSegment(current)) finish(current)
        }
    }

    private fun refreshInactivity(current: Dictation) {
        if (current.stopping) return
        current.inactivity?.cancel()
        current.inactivity = scope.launch {
            delay(INACTIVITY_MILLIS)
            if (dictation === current) finish(current, cancelTransport = true)
        }
    }

    private fun finish(current: Dictation, error: Int? = null, cancelTransport: Boolean = false) {
        if (dictation !== current) return
        val transcript = current.withSegment(current.segment?.partial.orEmpty()).ifEmpty { null }
        clear(current)
        if (cancelTransport) transport.cancel()
        current.onLevel(0f)
        if (error != null && transcript == null) current.onError(error)
        else current.onResult(transcript)
    }

    private fun clear(current: Dictation) {
        dictation = null
        current.restart?.cancel()
        current.inactivity?.cancel()
    }

    private companion object {
        const val SEGMENT_RESTART_MILLIS = 120L
        const val EMPTY_RESTART_MILLIS = 350L
        const val INACTIVITY_MILLIS = 6_000L
        const val MAX_EMPTY_RESTARTS = 2
    }
}
