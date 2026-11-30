package com.example.edmotor.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnlineCatalogScrollThresholdTest {
    private val scroll = OnlineCatalogScrollThreshold(thresholdPx = 20f)

    @Test
    fun hidesOnlyAfterEnoughGridMovement() {
        assertNull(scroll.onScroll(visible = true, consumedY = 0f, availableY = -80f))
        assertNull(scroll.onScroll(visible = true, consumedY = -8f, availableY = -70f))
        assertNull(scroll.onScroll(visible = true, consumedY = 0f, availableY = -5f))
        assertEquals(false, scroll.onScroll(visible = true, consumedY = -12f, availableY = 0f))
    }

    @Test
    fun revealsEvenAtTheStartOfTheGrid() {
        assertNull(scroll.onScroll(visible = false, consumedY = 5f, availableY = 3f))
        assertEquals(true, scroll.onScroll(visible = false, consumedY = 0f, availableY = 12f))
    }

    @Test
    fun oppositeMovementCancelsThePendingChange() {
        assertNull(scroll.onScroll(visible = true, consumedY = -15f, availableY = 0f))
        assertNull(scroll.onScroll(visible = true, consumedY = 0f, availableY = 2f))
        assertNull(scroll.onScroll(visible = true, consumedY = -12f, availableY = 0f))

        assertNull(scroll.onScroll(visible = false, consumedY = 12f, availableY = 0f))
        assertNull(scroll.onScroll(visible = false, consumedY = 0f, availableY = -2f))
        assertNull(scroll.onScroll(visible = false, consumedY = 0f, availableY = 12f))
    }

    @Test
    fun externalVisibilityChangesAndResetDiscardTravel() {
        assertNull(scroll.onScroll(visible = false, consumedY = 18f, availableY = 0f))
        assertNull(scroll.onScroll(visible = true, consumedY = -17f, availableY = 0f))
        scroll.reset()
        assertNull(scroll.onScroll(visible = true, consumedY = -8f, availableY = 0f))
        assertEquals(false, scroll.onScroll(visible = true, consumedY = -12f, availableY = 0f))
    }
}
