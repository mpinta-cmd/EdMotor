package com.example.edmotor.mileage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsTripDistanceTest {
    @Test
    fun ignoresStationaryDriftAndAddsPlausibleMovement() {
        val distance = GpsTripDistance()
        assertEquals(0.0, requireNotNull(distance.add(fix(0.0, 10_000L))), 0.0)
        assertEquals(0.0, requireNotNull(distance.add(fix(0.00004, 15_000L))), 0.0)
        assertEquals(16.7, requireNotNull(distance.add(fix(0.00015, 20_000L, speed = 2f))), 0.2)
    }

    @Test
    fun ignoresInaccurateAndOutOfOrderFixesAndDoesNotBridgeASignalGap() {
        val distance = GpsTripDistance()
        assertEquals(0.0, requireNotNull(distance.add(fix(0.0, 10_000L))), 0.0)
        assertNull(distance.add(fix(0.03, 15_000L, accuracy = 60f)))
        assertNull(distance.add(fix(0.00005, 9_000L)))
        assertEquals(0.0, requireNotNull(distance.add(fix(0.03, 45_000L))), 0.0)
        assertTrue(requireNotNull(distance.add(fix(0.0302, 50_000L))) > 20.0)
    }

    @Test
    fun rejectsGpsJumpsWithoutMovingTheAnchor() {
        val distance = GpsTripDistance()
        assertEquals(0.0, requireNotNull(distance.add(fix(0.0, 10_000L))), 0.0)
        assertNull(distance.add(fix(0.02, 15_000L)))
        assertEquals(22.2, requireNotNull(distance.add(fix(0.0002, 20_000L))), 0.2)
    }

    private fun fix(longitude: Double, elapsed: Long, accuracy: Float = 5f, speed: Float? = null) =
        GpsTripFix(0.0, longitude, accuracy, elapsed, speed)
}
