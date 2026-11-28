package com.example.edmotor.online

import com.example.edmotor.mileage.PreventiveService
import com.example.edmotor.model.AppointmentServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnlinePreventiveChangesTest {
    @Test
    fun directVisitStartsAnOilReminderWithoutAnAppointment() {
        val report = OnlineMaintenance(
            id = 1,
            appointmentId = null,
            vehicleId = 7,
            summary = "Cambio de aceite",
            mileageKm = 120_000,
            createdAtMillis = 2000,
            nextOilChangeKm = 125_000,
            serviceType = AppointmentServiceType.OIL_CHANGE
        )

        val change = latestPreventiveChanges(listOf(report), emptyList()).getValue(7).single()
        assertEquals(PreventiveService.OIL, change.service)
        assertEquals(125_000, change.target?.nextMileageKm)
    }

    @Test
    fun laterDirectVisitSupersedesOldOilTargetEvenIfOlderRecordWasEnteredLater() {
        val old = OnlineMaintenance(
            id = 1,
            appointmentId = 10,
            vehicleId = 7,
            summary = "Cambio anterior",
            mileageKm = 120_000,
            createdAtMillis = 5000,
            nextOilChangeKm = 125_000,
            serviceType = AppointmentServiceType.OIL_CHANGE,
            performedAtMillis = 1000
        )
        val recent = old.copy(
            id = 2, appointmentId = null, summary = "Cambio de visita directa", mileageKm = 125_000,
            nextOilChangeKm = null, createdAtMillis = 3000, performedAtMillis = 2000
        )

        val change = latestPreventiveChanges(listOf(old, recent), emptyList()).getValue(7).single()
        assertEquals(recent, change.report)
        assertNull(change.target)
    }

    @Test
    fun manualChangesRemainSeparateAndDoNotReplaceWorkshopServiceAtAHigherOdometer() {
        val report = OnlineMaintenance(
            id = 1, appointmentId = null, vehicleId = 7, summary = "Cambio de aceite", mileageKm = 120_000,
            createdAtMillis = 2_000, nextOilChangeKm = 125_000, serviceType = AppointmentServiceType.OIL_CHANGE
        )
        val olderOil = OnlineVehicleBaseline(7, "OIL", 110_000, 115_000, 3_000)
        val belt = OnlineVehicleBaseline(7, "TIMING_BELT", 100_000, 160_000, 3_100)
        val older = latestPreventiveChanges(listOf(report), emptyList(), listOf(olderOil, belt)).getValue(7)
        assertEquals(125_000, older.single { it.service == PreventiveService.OIL }.target?.nextMileageKm)
        assertEquals(160_000, older.single { it.service == PreventiveService.TIMING_BELT }.target?.nextMileageKm)

        val newerOil = olderOil.copy(lastMileageKm = 125_000, nextMileageKm = 130_000, updatedAtMillis = 4_000)
        val newer = latestPreventiveChanges(listOf(report), emptyList(), listOf(newerOil, belt)).getValue(7)
            .single { it.service == PreventiveService.OIL }
        assertEquals(newerOil, newer.baseline)
        assertEquals(-4_000L, newer.target?.maintenanceId)
        assertEquals(130_000, newer.target?.nextMileageKm)
    }
}
