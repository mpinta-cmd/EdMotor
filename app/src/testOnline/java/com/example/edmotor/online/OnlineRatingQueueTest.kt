package com.example.edmotor.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnlineRatingQueueTest {
    private val first = OnlineRatingItem(1L, "Filtro", null, 100L, null)
    private val second = OnlineRatingItem(2L, "Aceite", null, 200L, null)

    @Test
    fun ratedAndPostponedProductsDoNotPromptButANewDeliveryDoes() {
        val newDelivery = first.copy(deliveredAtMillis = 300L)
        val pending = pendingRatingPrompts(listOf(newDelivery, second.copy(myRating = 4), first), listOf(first.ratingPromptKey))
        assertEquals(listOf(newDelivery), pending)
    }

    @Test
    fun aRefreshDoesNotReplaceTheDisplayedPromptAndTheNextWaitsForSaving() {
        val pending = listOf(second, first)
        assertEquals(first, pending.activeRatingPrompt(first.ratingPromptKey, busy = true))
        assertNull(listOf(second).activeRatingPrompt(first.ratingPromptKey, busy = true))
        assertEquals(second, listOf(second).activeRatingPrompt(first.ratingPromptKey, busy = false))
    }
}
