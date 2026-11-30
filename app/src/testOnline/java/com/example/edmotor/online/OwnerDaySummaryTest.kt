package com.example.edmotor.online

import com.example.edmotor.model.AppointmentStatus
import com.example.edmotor.model.OrderStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class OwnerDaySummaryTest {
    private val zone = TimeZone.getTimeZone("America/Bogota")
    private val now = millis(2026, 11, 30, 10)

    private fun millis(year: Int, month: Int, day: Int, hour: Int): Long =
        Calendar.getInstance(zone).apply {
            set(year, month - 1, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun order(id: Long, status: String, paysOnPickup: Boolean = true) = OnlineOrder(
        id = id,
        status = status,
        clientName = "Ana",
        totalCop = 99_900L,
        createdAtMillis = now,
        items = listOf(OnlineOrderItem(1L, "Aceite Havoline 20W-50", 1, 99_900L)),
        paymentMethod = if (paysOnPickup) "PAY_ON_PICKUP" else null
    )

    private fun appointment(id: Long, status: String, at: Long) = OnlineAppointment(
        id = id,
        version = 1,
        vehicleId = 1,
        clientId = 1,
        clientName = "Ana",
        vehicleBrand = "Mazda",
        vehicleModel = "3",
        vehicleYear = 2015,
        vehiclePlate = "QAMZ15",
        serviceType = "Diagnóstico",
        scheduledAtMillis = at,
        status = status,
        createdAtMillis = now,
        updatedAtMillis = now,
        finishedAtMillis = null
    )

    @Test
    fun countsOrdersPendingPreparationAndReadyForPickup() {
        val summary = ownerDaySummary(
            orders = listOf(
                order(1, OrderStatus.PENDING),
                order(2, OrderStatus.PENDING),
                order(3, OrderStatus.CONFIRMED),
                order(4, OrderStatus.COMPLETED)
            ),
            appointments = emptyList(),
            zone = zone,
            nowMillis = now
        )
        assertEquals(2, summary.ordersToPrepare)
        assertEquals(1, summary.ordersReadyForPickup)
    }

    @Test
    fun countsOnlyActiveAppointmentsOfTheWorkshopDay() {
        val summary = ownerDaySummary(
            orders = emptyList(),
            appointments = listOf(
                appointment(1, AppointmentStatus.CONFIRMED, millis(2026, 11, 30, 8)),
                appointment(2, AppointmentStatus.PENDING, millis(2026, 11, 30, 16)),
                appointment(3, AppointmentStatus.CANCELLED, millis(2026, 11, 30, 9)),
                appointment(4, AppointmentStatus.PENDING, millis(2026, 12, 1, 9))
            ),
            zone = zone,
            nowMillis = now
        )
        assertEquals(2, summary.appointmentsToday)
        assertEquals(2, summary.appointmentsPending)
    }

    @Test
    fun usesTheWorkshopCalendarDayNotUtc() {
        val lateEvening = millis(2026, 11, 30, 23)
        val summary = ownerDaySummary(
            orders = emptyList(),
            appointments = listOf(appointment(1, AppointmentStatus.CONFIRMED, millis(2026, 11, 30, 8))),
            zone = zone,
            nowMillis = lateEvening
        )
        assertEquals(1, summary.appointmentsToday)
    }

    @Test
    fun rejectionImpactListsEachUnitThatReturnsToInventory() {
        val order = order(1, OrderStatus.PENDING).copy(
            items = listOf(
                OnlineOrderItem(1L, "Aceite Havoline 20W-50", 1, 99_900L),
                OnlineOrderItem(2L, "Filtro de aire", 3, 45_000L)
            )
        )
        assertEquals(
            "Se devolverán 1 unidad de Aceite Havoline 20W-50 al inventario.\n" +
                "Se devolverán 3 unidades de Filtro de aire al inventario.",
            rejectionImpact(order)
        )
    }

    @Test
    fun rejectionImpactForOrdersWithoutPickupSaysNoStockReturns() {
        assertEquals(
            "El inventario no se había descontado, así que no hay unidades que devolver.",
            rejectionImpact(order(2, OrderStatus.PENDING, paysOnPickup = false))
        )
    }
}
