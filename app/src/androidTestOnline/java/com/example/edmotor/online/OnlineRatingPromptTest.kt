package com.example.edmotor.online

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnlineRatingPromptTest {
    @get:Rule
    val compose = createComposeRule()

    private val delivered = OnlineRatingItem(
        productId = 1,
        productName = "Filtro de aceite",
        imagePath = null,
        deliveredAtMillis = 1_740_000_000_000,
        myRating = null
    )

    @Test
    fun savingLocksTheActionsAndAnErrorKeepsTheCurrentStars() {
        var busy by mutableStateOf(false)
        var error by mutableStateOf<String?>(null)
        var submitted = 0
        compose.setContent {
            MaterialTheme {
                OnlineRatingPrompt(delivered, 1, busy, error, onDismiss = {}, onRate = { stars ->
                    submitted = stars
                    busy = true
                })
            }
        }

        compose.onNodeWithText("Califica este repuesto").assertIsDisplayed()
        compose.onNodeWithText("Guardar calificación").assertIsNotEnabled()
        compose.onNodeWithContentDescription("4 estrellas").performClick().assertIsSelected()
        compose.onNodeWithText("Guardar calificación").performClick()
        compose.onNodeWithText("Guardando…").assertIsNotEnabled()
        compose.onNodeWithText("Ahora no").assertIsNotEnabled()
        compose.onNodeWithContentDescription("4 estrellas").assertIsNotEnabled()

        compose.runOnIdle {
            assertEquals(4, submitted)
            busy = false
            error = "No pudimos guardar tu calificación."
        }

        compose.onNodeWithText("No pudimos guardar tu calificación.").assertIsDisplayed()
        compose.onNodeWithContentDescription("4 estrellas").assertIsSelected()
        compose.onNodeWithText("Guardar calificación").assertIsEnabled()
    }

    @Test
    fun eachProductStartsWithAnEmptySelectionAndCanBeDeferred() {
        var current by mutableStateOf(delivered)
        var pendingCount by mutableStateOf(2)
        var dismissed = false
        compose.setContent {
            MaterialTheme {
                OnlineRatingPrompt(
                    rating = current,
                    pendingCount = pendingCount,
                    busy = false,
                    errorMessage = null,
                    onDismiss = { dismissed = true },
                    onRate = {
                        current = delivered.copy(productId = 2, productName = "Bujía")
                        pendingCount = 1
                    }
                )
            }
        }

        compose.onNodeWithText("Te quedan 2 repuestos por calificar.").assertIsDisplayed()
        compose.onNodeWithContentDescription("5 estrellas").performClick()
        compose.onNodeWithText("Guardar calificación").performClick()
        compose.onNodeWithText("Bujía").assertIsDisplayed()
        compose.onNodeWithContentDescription("5 estrellas").assertIsNotSelected()
        compose.onNodeWithText("Guardar calificación").assertIsNotEnabled()
        compose.onNodeWithText("Ahora no").performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun editingStartsWithTheCurrentRatingAndRequiresAChange() {
        var submitted = 0
        compose.setContent {
            MaterialTheme {
                OnlineRatingPrompt(
                    rating = delivered.copy(myRating = 3),
                    pendingCount = 1,
                    busy = false,
                    errorMessage = null,
                    onDismiss = {},
                    onRate = { submitted = it }
                )
            }
        }

        compose.onNodeWithText("Editar calificación").assertIsDisplayed()
        compose.onNodeWithContentDescription("3 estrellas").assertIsSelected()
        compose.onNodeWithText("Guardar cambios").assertIsNotEnabled()
        compose.onNodeWithContentDescription("4 estrellas").performClick()
        compose.onNodeWithText("Guardar cambios").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(4, submitted) }
    }
}
