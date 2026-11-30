package com.example.edmotor.online

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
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
import androidx.compose.ui.test.assertIsDisplayed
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

@RunWith(AndroidJUnit4::class)
class OnlineVoiceSearchTest {
    @get:Rule
    val compose = createComposeRule()

    private var catalogVisible by mutableStateOf(true)
    private var deliverResult: (() -> Unit)? = null
    private lateinit var searchState: OnlineVoiceSearchState

    @Test
    fun microphoneIconAppliesPartialAndFinalRecognitionDirectly() {
        val recognizer = FakeVoiceRecognizer()
        showSearch(recognizer)

        compose.onNodeWithText("Buscar por voz").assertDoesNotExist()
        compose.onNodeWithContentDescription("Buscar por voz").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertTrue(searchState.isListening)
            recognizer.partial("radiador")
            assertEquals("radiador", searchState.query)
        }
        compose.onNode(hasSetTextAction() and hasText("radiador")).assertIsDisplayed()
        compose.onNodeWithText("Revisa tu búsqueda").assertDoesNotExist()

        compose.onNodeWithContentDescription("Detener dictado").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, recognizer.stopCalls)
            recognizer.result("radiador aveo")
            assertFalse(searchState.isListening)
            assertEquals("radiador aveo", searchState.query)
        }
        compose.onNode(hasSetTextAction() and hasText("radiador aveo")).assertIsDisplayed()
        compose.onNodeWithText("Revisa tu búsqueda").assertDoesNotExist()

        compose.onNode(hasSetTextAction() and hasText("radiador aveo")).performTextReplacement("filtro de aire")
        compose.runOnIdle { assertEquals("filtro de aire", searchState.query) }
    }

    @Test
    fun speechWithNoWordsKeepsTheTypedSearch() {
        val recognizer = FakeVoiceRecognizer()
        showSearch(recognizer)
        compose.onNode(hasSetTextAction() and hasText("Buscar repuestos")).performTextReplacement("Bombillo")
        compose.onNodeWithContentDescription("Buscar por voz").performClick()

        compose.runOnIdle {
            recognizer.result(null)
            assertFalse(searchState.isListening)
            assertEquals("Bombillo", searchState.query)
        }
        compose.onNodeWithText("Revisa tu búsqueda").assertDoesNotExist()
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
        private lateinit var onResult: (String?) -> Unit
        var stopCalls = 0
            private set

        override fun start(
            onPartial: (String) -> Unit,
            onResult: (String?) -> Unit,
            onError: (Int) -> Unit
        ): Boolean {
            this.onPartial = onPartial
            this.onResult = onResult
            return true
        }

        override fun stop() {
            stopCalls++
        }

        override fun cancel() = Unit

        fun partial(transcript: String) = onPartial(transcript)

        fun result(transcript: String?) = onResult(transcript)
    }
}
