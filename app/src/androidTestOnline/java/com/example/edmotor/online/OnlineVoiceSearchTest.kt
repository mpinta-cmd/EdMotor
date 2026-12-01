package com.example.edmotor.online

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class OnlineVoiceSearchTest {
    @get:Rule
    val compose = createComposeRule()

    private var catalogVisible by mutableStateOf(true)
    private var deliverResult: (() -> Unit)? = null
    private lateinit var searchState: OnlineVoiceSearchState

    @Test
    fun wavesExpandVisiblyWithSpeechAndDisappearWhenDictationEnds() {
        val recognizer = FakeVoiceRecognizer()
        showSearch(recognizer)
        val mic = compose.onNode(hasContentDescription("Buscar por voz") and hasClickAction())
        val inactive = mic.captureToImage()
        val activeMic = compose.onNode(hasContentDescription("Detener dictado") and hasClickAction())
        compose.mainClock.autoAdvance = false
        try {
            // Compare the waves without the button ripple or a change in the field text.
            compose.runOnIdle { searchState.toggleRecognition() }
            compose.mainClock.advanceTimeBy(96L)
            val quiet = activeMic.captureToImage()

            compose.runOnIdle { recognizer.level(1f) }
            compose.mainClock.advanceTimeBy(1000L)
            val speaking = activeMic.captureToImage()

            val quietRadius = feedbackRadius(inactive, quiet)
            val speakingRadius = feedbackRadius(inactive, speaking)
            assertTrue("The listening feedback is visible", quietRadius > 0)
            assertTrue(
                "The speech feedback expands (quiet=$quietRadius, speaking=$speakingRadius, width=${inactive.width})",
                speakingRadius > quietRadius
            )
            compose.runOnIdle {
                searchState.toggleRecognition()
                recognizer.result("radiador aveo")
                searchState.editQuery("")
            }
            compose.mainClock.advanceTimeBy(96L)
            assertEquals(0, feedbackRadius(inactive, mic.captureToImage()))
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun microphoneIconAppliesPartialAndFinalRecognitionDirectly() {
        val recognizer = FakeVoiceRecognizer()
        showSearch(recognizer)

        compose.onNodeWithText("Buscar por voz").assertDoesNotExist()
        compose.onNodeWithContentDescription("Buscar por voz").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertTrue(searchState.isListening)
            assertEquals(0f, searchState.inputLevel.value, 0f)
            recognizer.level(0.25f)
            assertEquals(0.25f, searchState.inputLevel.value, 0f)
            recognizer.partial("radiador")
            assertEquals("radiador", searchState.query)
            recognizer.level(0.75f)
            assertEquals(0.75f, searchState.inputLevel.value, 0f)
            recognizer.level(1.25f)
            assertEquals(1f, searchState.inputLevel.value, 0f)
        }
        compose.onNode(hasSetTextAction() and hasText("radiador")).assertIsDisplayed()
        compose.onNodeWithText("Revisa tu búsqueda").assertDoesNotExist()

        val staleLevel = compose.runOnIdle { recognizer.levelCallback }
        compose.onNodeWithContentDescription("Detener dictado").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, recognizer.stopCalls)
            assertEquals(0f, searchState.inputLevel.value, 0f)
            recognizer.level(0.9f)
            assertEquals(0f, searchState.inputLevel.value, 0f)
            recognizer.result("radiador aveo")
            assertFalse(searchState.isListening)
            assertEquals("radiador aveo", searchState.query)
            recognizer.level(0.4f)
            assertEquals(0f, searchState.inputLevel.value, 0f)
        }
        compose.onNode(hasSetTextAction() and hasText("radiador aveo")).assertIsDisplayed()
        compose.onNodeWithText("Revisa tu búsqueda").assertDoesNotExist()

        compose.onNodeWithContentDescription("Buscar por voz").assertIsDisplayed().performClick()
        compose.runOnIdle {
            recognizer.level(0.6f)
            staleLevel(0.2f)
            assertEquals(0.6f, searchState.inputLevel.value, 0f)
        }
        compose.onNode(hasSetTextAction() and hasText("radiador aveo")).performTextReplacement("filtro de aire")
        compose.runOnIdle {
            assertFalse(searchState.isListening)
            assertEquals(0f, searchState.inputLevel.value, 0f)
            recognizer.level(0.5f)
            assertEquals(0f, searchState.inputLevel.value, 0f)
            assertEquals("filtro de aire", searchState.query)
        }
    }

    @Test
    fun stoppingDictationWithNoWordsKeepsTheTypedSearch() {
        val recognizer = FakeVoiceRecognizer()
        showSearch(recognizer)
        compose.onNode(hasSetTextAction() and hasText("Buscar repuestos")).performTextReplacement("Bombillo")
        compose.onNodeWithContentDescription("Buscar por voz").performClick()

        compose.runOnIdle { recognizer.level(0.6f) }
        compose.onNodeWithContentDescription("Detener dictado").performClick()
        compose.runOnIdle {
            recognizer.result(null)
            assertFalse(searchState.isListening)
            assertEquals(0f, searchState.inputLevel.value, 0f)
            assertEquals("Bombillo", searchState.query)
        }
        compose.onNodeWithText("Revisa tu búsqueda").assertDoesNotExist()
    }

    @Test
    fun dictationContinuesAfterAOneSecondPauseAndCombinesBothPhrases() {
        val recognizer = FakeVoiceRecognizer()
        showSearch(recognizer)
        compose.onNodeWithContentDescription("Buscar por voz").performClick()

        val (firstResult, pausedAt) = compose.runOnIdle {
            recognizer.beginningOfSpeech()
            recognizer.partial("radiador")
            val firstResult = recognizer.resultCallback
            recognizer.result("radiador")
            assertEquals("radiador", searchState.query)
            assertTrue(searchState.isListening)
            firstResult to SystemClock.elapsedRealtime()
        }
        compose.waitUntil(timeoutMillis = 3_000) {
            recognizer.startCalls >= 2 && SystemClock.elapsedRealtime() - pausedAt >= 1_000
        }
        compose.onNodeWithContentDescription("Detener dictado").assertIsDisplayed()
        compose.runOnIdle {
            recognizer.beginningOfSpeech()
            recognizer.partial("ave")
            assertEquals("radiador ave", searchState.query)
            firstResult("respuesta atrasada")
            assertEquals("radiador ave", searchState.query)
            recognizer.partial("Aveo")
            assertEquals("radiador Aveo", searchState.query)
        }

        compose.onNodeWithContentDescription("Detener dictado").performClick()
        compose.runOnIdle {
            recognizer.result("Aveo")
            assertFalse(searchState.isListening)
            assertEquals(1, recognizer.stopCalls)
            assertEquals(2, recognizer.startCalls)
        }
        compose.onNode(hasSetTextAction() and hasText("radiador Aveo")).assertIsDisplayed()
    }

    @Test
    fun providerNoMatchKeepsRecognizedPartialAcrossThePause() {
        val recognizer = FakeVoiceRecognizer()
        showSearch(recognizer)
        compose.onNodeWithContentDescription("Buscar por voz").performClick()

        compose.runOnIdle {
            recognizer.beginningOfSpeech()
            recognizer.partial("filtro")
            recognizer.error(SpeechRecognizer.ERROR_NO_MATCH)
            assertEquals("filtro", searchState.query)
        }
        compose.waitUntil(timeoutMillis = 2_500) { recognizer.startCalls >= 2 }
        compose.runOnIdle {
            recognizer.beginningOfSpeech()
            recognizer.partial("de aceite")
            assertEquals("filtro de aceite", searchState.query)
        }
        compose.onNodeWithContentDescription("Detener dictado").performClick()
        compose.runOnIdle { recognizer.result("de aceite") }
        compose.onNode(hasSetTextAction() and hasText("filtro de aceite")).assertIsDisplayed()
    }

    @Test
    fun editingDuringAPauseCancelsTheScheduledRestart() {
        val recognizer = FakeVoiceRecognizer()
        showSearch(recognizer)
        compose.onNodeWithContentDescription("Buscar por voz").performClick()

        val editedAt = compose.runOnIdle {
            recognizer.beginningOfSpeech()
            recognizer.result("radiador")
            searchState.editQuery("filtro manual")
            assertFalse(searchState.isListening)
            SystemClock.elapsedRealtime()
        }
        compose.waitUntil(timeoutMillis = 2_000) { SystemClock.elapsedRealtime() - editedAt >= 350 }
        compose.runOnIdle { assertEquals(1, recognizer.startCalls) }
        compose.onNode(hasSetTextAction() and hasText("filtro manual")).assertIsDisplayed()
    }

    @Test
    fun fallbackRecognitionAppliesTheFirstNonBlankResultDirectly() {
        showSearch(FakeVoiceRecognizer(isAvailable = false)) {
            recognizedResult("", "filtro de aceite")
        }

        compose.onNodeWithContentDescription("Buscar por voz").performClick()

        compose.onNodeWithText("Revisa tu búsqueda").assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText("filtro de aceite")).assertIsDisplayed()
        compose.runOnIdle { assertEquals("filtro de aceite", searchState.query) }
    }

    @Test
    fun cancelingFallbackRecognitionKeepsTheCurrentSearch() {
        showSearch(FakeVoiceRecognizer(isAvailable = false)) { ActivityResult(Activity.RESULT_CANCELED, null) }
        compose.onNode(hasSetTextAction() and hasText("Buscar repuestos")).performTextReplacement("Bombillo")

        compose.onNodeWithContentDescription("Buscar por voz").performClick()

        compose.onNodeWithText("Revisa tu búsqueda").assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText("Bombillo")).assertIsDisplayed()
    }

    @Test
    fun missingRecognizerLeavesTypedSearchAvailable() {
        showSearch(FakeVoiceRecognizer(isAvailable = false)) { throw ActivityNotFoundException() }

        compose.onNodeWithContentDescription("Buscar por voz").performClick()
        compose.onNodeWithText("La búsqueda por voz no está disponible en este dispositivo. Puedes escribir el repuesto.")
            .assertIsDisplayed()
        compose.onNodeWithText("Entendido").performClick()

        compose.onNode(hasSetTextAction() and hasText("Buscar repuestos")).performTextReplacement("bujía")
        compose.runOnIdle { assertEquals("bujía", searchState.query) }
    }

    @Test
    fun fallbackRecognitionWaitsForInventoryUnlockThenAppliesWithoutAButton() {
        showSearch(FakeVoiceRecognizer(isAvailable = false), deferResult = true) {
            recognizedResult("filtro de aceite")
        }
        compose.onNode(hasSetTextAction() and hasText("Buscar repuestos")).performTextReplacement("Bombillo")
        compose.onNodeWithContentDescription("Buscar por voz").performClick()
        compose.runOnIdle { catalogVisible = false }
        compose.onNodeWithText("Inventario bloqueado").assertIsDisplayed()
        compose.onNodeWithContentDescription("Buscar por voz").assertDoesNotExist()

        compose.runOnIdle { requireNotNull(deliverResult).invoke() }
        compose.onNodeWithText("Revisa tu búsqueda").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals("Bombillo", searchState.query)
            catalogVisible = true
        }
        compose.onNodeWithText("Revisa tu búsqueda").assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText("filtro de aceite")).assertIsDisplayed()
        compose.runOnIdle { assertEquals("filtro de aceite", searchState.query) }
    }

    private fun recognizedResult(vararg alternatives: String): ActivityResult = ActivityResult(
        Activity.RESULT_OK,
        Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, ArrayList(alternatives.toList()))
    )

    private fun feedbackRadius(inactive: ImageBitmap, current: ImageBitmap): Int {
        assertEquals(inactive.width, current.width)
        assertEquals(inactive.height, current.height)
        val originalPixels = inactive.toPixelMap()
        val currentPixels = current.toPixelMap()
        val y = inactive.height / 2
        return (0 until inactive.width).maxOf { x ->
            val original = originalPixels[x, y]
            val sample = currentPixels[x, y]
            val colorChange = maxOf(
                abs(sample.red - original.red),
                abs(sample.green - original.green),
                abs(sample.blue - original.blue)
            )
            if (colorChange > 0.06f) abs(x - inactive.width / 2) else 0
        }
    }

    private fun showSearch(
        recognizer: OnlineVoiceRecognizer,
        deferResult: Boolean = false,
        response: () -> ActivityResult = { error("El dictado nativo no debería abrir otra pantalla.") }
    ) {
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?
                ) {
                    val intent = input as Intent
                    assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, intent.action)
                    assertEquals(
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                        intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL)
                    )
                    val dispatchRecognition: () -> Unit = {
                        val result = response()
                        dispatchResult(requestCode, result.resultCode, result.data)
                    }
                    if (deferResult) deliverResult = dispatchRecognition else dispatchRecognition()
                }
            }
        }

        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    val voiceSearch = rememberOnlineVoiceSearch(catalogAvailable = catalogVisible, nativeRecognizer = recognizer)
                    SideEffect { searchState = voiceSearch }
                    if (catalogVisible) {
                        OnlineVoiceSearchField(voiceSearch)
                        OnlineVoiceSearchDialogs(voiceSearch)
                    } else {
                        Text("Inventario bloqueado")
                    }
                }
            }
        }
    }

    private class FakeVoiceRecognizer(
        override val isAvailable: Boolean = true
    ) : OnlineVoiceRecognizer {
        override val hasPermission = true
        private lateinit var onPartial: (String) -> Unit
        private lateinit var onError: (Int) -> Unit
        private lateinit var onSpeechStarted: () -> Unit
        lateinit var resultCallback: (String?) -> Unit
            private set
        lateinit var levelCallback: (Float) -> Unit
            private set
        @Volatile
        var startCalls = 0
            private set
        var stopCalls = 0
            private set

        override fun start(
            onPartial: (String) -> Unit,
            onResult: (String?) -> Unit,
            onError: (Int) -> Unit,
            onLevel: (Float) -> Unit,
            onSpeechStarted: () -> Unit
        ): Boolean {
            this.onPartial = onPartial
            this.onError = onError
            this.onSpeechStarted = onSpeechStarted
            resultCallback = onResult
            levelCallback = onLevel
            startCalls++
            return true
        }

        override fun stop() {
            stopCalls++
        }

        override fun cancel() = Unit

        fun beginningOfSpeech() = onSpeechStarted()

        fun partial(transcript: String) = onPartial(transcript)

        fun result(transcript: String?) = resultCallback(transcript)

        fun error(code: Int) = onError(code)

        fun level(value: Float) = levelCallback(value)
    }
}
