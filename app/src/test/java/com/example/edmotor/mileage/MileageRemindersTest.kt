package com.example.edmotor.mileage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MileageRemindersTest {
    @Test
    fun warnsBeforeOilChangeAndMarksItDueAtTheRecordedMileage() {
        val target = MileageServiceTarget(PreventiveService.OIL, 1, 120_000, 125_000)
        assertNull(target.noticeAt(null))
        assertEquals(MileageNotice.ON_TRACK, target.noticeAt(124_499))
        assertEquals(MileageNotice.PREPARE, target.noticeAt(124_500))
        assertEquals(MileageNotice.DUE, target.noticeAt(125_000))
    }

    @Test
    fun beltAndShortIntervalsUseTheirOwnWarningDistances() {
        val belt = MileageServiceTarget(PreventiveService.TIMING_BELT, 1, 120_000, 180_000)
        assertEquals(MileageNotice.ON_TRACK, belt.noticeAt(178_999))
        assertEquals(MileageNotice.PREPARE, belt.noticeAt(179_000))
        val short = MileageServiceTarget(PreventiveService.OIL, 2, 1_000, 2_000)
        assertEquals(MileageNotice.ON_TRACK, short.noticeAt(1_899))
        assertEquals(MileageNotice.PREPARE, short.noticeAt(1_900))
    }

    @Test
    fun estimationOnlyAddsDistanceSinceTheCurrentConfirmation() {
        assertEquals(124_602, estimatedMileageKm(124_600, 4_000, 6_200))
        assertNull(estimatedMileageKm(124_600, 6_200, 6_200))
        assertNull(estimatedMileageKm(124_600, 6_200, 2_000))
    }
}
