package com.example.edmotor.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineCatalogScrollMotionTest {
    private val motion = OnlineCatalogScrollMotion(travelPx = 100f, flingVelocityPx = 500f)

    @Test
    fun keepsBarsVisibleWhenTheLastRowWouldFitAfterExpandingTheGrid() {
        assertFalse(catalogHasSpaceToHideBars(1520, 1340, 0, 2, 250, 550))
        assertFalse(catalogHasSpaceToHideBars(1890, 1340, 0, 2, 250, 550))
    }

    @Test
    fun keepsBarsVisibleWhenOnlyAnIncompleteUnmeasuredRowRemains() {
        assertFalse(catalogHasSpaceToHideBars(1670, 1340, 1, 2, 250, 550))
    }

    @Test
    fun allowsBarsToHideWhenEnoughMeasuredOrFullUnmeasuredRowsRemain() {
        assertTrue(catalogHasSpaceToHideBars(1891, 1340, 0, 2, 250, 550))
        assertTrue(catalogHasSpaceToHideBars(1580, 1340, 6, 2, 250, 550))
    }

    @Test
    fun negativeConsumedScrollMovesBarsThroughIntermediatePositions() {
        val first = motion.drag(fraction = 0f, consumedY = -15f, availableY = 0f, canHide = true)
        val next = motion.drag(fraction = first, consumedY = -20f, availableY = 0f, canHide = true)

        assertEquals(0.15f, first, 0.0001f)
        assertEquals(0.35f, next, 0.0001f)
    }

    @Test
    fun pushingAgainstTheEndFreezesTheBarsToAvoidBouncing() {
        val atEnd = motion.drag(fraction = 0.3f, consumedY = -15f, availableY = -25f, canHide = true)
        assertEquals(0.45f, atEnd, 0.0001f)

        // Después de chocar con el final, los cambios de alto ya no mueven las barras.
        assertEquals(atEnd, motion.drag(atEnd, consumedY = -20f, availableY = 0f, canHide = true), 0f)
        assertEquals(atEnd, motion.drag(atEnd, consumedY = 10f, availableY = 0f, canHide = true), 0f)
        assertEquals(atEnd, motion.drag(atEnd, consumedY = -10f, availableY = -5f, canHide = true), 0f)
    }

    @Test
    fun scrollingClearlyBackUpReleasesTheEndLock() {
        val atEnd = motion.drag(fraction = 1f, consumedY = 0f, availableY = -30f, canHide = true)
        assertEquals(1f, motion.drag(atEnd, consumedY = 30f, availableY = 0f, canHide = true), 0f)
        assertEquals(0.6f, motion.drag(atEnd, consumedY = 40f, availableY = 0f, canHide = true), 0.0001f)
    }

    @Test
    fun resetClearsTheEndLock() {
        motion.drag(fraction = 0f, consumedY = 0f, availableY = -30f, canHide = true)
        motion.reset()
        assertEquals(0.2f, motion.drag(fraction = 0f, consumedY = -20f, availableY = 0f, canHide = true), 0.0001f)
    }

    @Test
    fun reversingRevealsFromTheCurrentPositionIncludingUnconsumedMovement() {
        val partiallyHidden = motion.drag(fraction = 0f, consumedY = -60f, availableY = 0f, canHide = true)
        val reversed = motion.drag(
            fraction = partiallyHidden,
            consumedY = 12f,
            availableY = 8f,
            canHide = false
        )

        assertEquals(0.4f, reversed, 0.0001f)
        assertEquals(0.3f, motion.drag(reversed, consumedY = 0f, availableY = 10f, canHide = false), 0.0001f)
    }

    @Test
    fun onlyEnabledGridMovementCanHideBars() {
        assertEquals(0f, motion.drag(fraction = 0f, consumedY = 0f, availableY = -80f, canHide = true), 0f)
        assertEquals(0f, motion.drag(fraction = 0f, consumedY = -80f, availableY = 0f, canHide = false), 0f)
    }

    @Test
    fun dragStaysWithinFullyShownAndFullyHiddenBounds() {
        assertEquals(0f, motion.drag(fraction = 0.4f, consumedY = 80f, availableY = 40f, canHide = true), 0f)
        assertEquals(1f, motion.drag(fraction = 0.4f, consumedY = -120f, availableY = 0f, canHide = true), 0f)
    }

    @Test
    fun slowGesturesSettleAtTheNearestEndpoint() {
        assertEquals(0f, motion.settle(fraction = 0.35f, velocityY = -499f), 0f)
        assertEquals(1f, motion.settle(fraction = 0.65f, velocityY = 499f), 0f)
    }

    @Test
    fun decisiveFlingsFollowTheirDirectionAfterEnoughTravel() {
        assertEquals(1f, motion.settle(fraction = 0.2f, velocityY = -500f), 0f)
        assertEquals(0f, motion.settle(fraction = 0.8f, velocityY = 500f), 0f)

        assertEquals(0f, motion.settle(fraction = 0.03f, velocityY = -800f), 0f)
        assertEquals(1f, motion.settle(fraction = 0.97f, velocityY = 800f), 0f)
        assertEquals(0f, motion.settle(fraction = 0f, velocityY = -800f), 0f)
        assertEquals(1f, motion.settle(fraction = 1f, velocityY = 800f), 0f)
    }
}
