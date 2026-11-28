package com.example.edmotor.mileage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsTripDistanceTest {
    @Test
    fun ignoresStationaryDriftAndAddsPlausibleMovement() {
        val distance = GpsTripDistance()
        assertEquals(0.0, requireNotNull(distance.add(fix(0.0, 10_000L, speed = 0f))), 0.0)
        assertEquals(0.0, requireNotNull(distance.add(fix(0.00004, 15_000L, speed = 0f))), 0.0)
        assertEquals(0.0, requireNotNull(distance.add(fix(0.00025, 20_000L))), 0.0)
        assertEquals(33.4, requireNotNull(distance.add(fix(0.00055, 25_000L))), 0.2)
    }

    @Test
    fun excludesWalkingAndUncertainSpeedWhenDrivingResumes() {
        val distance = GpsTripDistance()
        assertEquals(0.0, requireNotNull(distance.add(fix(0.0, 10_000L, speed = 1.5f))), 0.0)
        assertEquals(0.0, requireNotNull(distance.add(fix(0.00010, 18_000L, speed = 1.5f))), 0.0)
        assertEquals(0.0, requireNotNull(distance.add(fix(0.00043, 26_000L, speedUncertainty = 3f))), 0.0)
        assertEquals(0.0, requireNotNull(distance.add(fix(0.00076, 34_000L, speedUncertainty = 1f))), 0.0)
        assertEquals(48.9, requireNotNull(distance.add(fix(0.00120, 42_000L, speedUncertainty = 1f))), 0.2)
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

    private fun fix(
        longitude: Double, elapsed: Long, accuracy: Float = 5f, speed: Float? = 6f,
        speedUncertainty: Float? = null
    ) = GpsTripFix(0.0, longitude, accuracy, elapsed, speed, speedUncertainty)
}
