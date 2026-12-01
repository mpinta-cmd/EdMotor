package com.example.edmotor.online

import com.example.edmotor.model.OrderStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderTimelineTest {
    private fun states(timeline: OrderTimeline) = timeline.steps.map { it.state }

    @Test
    fun pickupPendingOrderIsBeingPrepared() {
        val timeline = orderTimeline(OrderStatus.PENDING, pickup = true)
        assertEquals(
            listOf(OrderStepState.DONE, OrderStepState.CURRENT, OrderStepState.UPCOMING),
            states(timeline)
        )
        assertEquals("En preparación", timeline.steps[1].label)
    }

    @Test
    fun confirmedPickupOrderIsReadyAndWaitsForDelivery() {
        val timeline = orderTimeline(OrderStatus.CONFIRMED, pickup = true)
        assertEquals(
            listOf(OrderStepState.DONE, OrderStepState.DONE, OrderStepState.CURRENT),
            states(timeline)
        )
        assertEquals("Listo para recoger", timeline.steps[1].label)
    }

    @Test
    fun completedOrderHasEveryStepDone() {
        assertEquals(
            listOf(OrderStepState.DONE, OrderStepState.DONE, OrderStepState.DONE),
            states(orderTimeline(OrderStatus.COMPLETED, pickup = true))
        )
    }

    @Test
    fun nonPickupOrdersUseConfirmationWording() {
        assertEquals("Por confirmar", orderTimeline(OrderStatus.PENDING, pickup = false).steps[1].label)
        assertEquals("Confirmado", orderTimeline(OrderStatus.CONFIRMED, pickup = false).steps[1].label)
    }

    @Test
    fun unknownStatusKeepsLaterStepsUpcoming() {
        assertEquals(
            listOf(OrderStepState.DONE, OrderStepState.UPCOMING, OrderStepState.UPCOMING),
            states(orderTimeline("SOMETHING_NEW", pickup = true))
        )
    }
}
