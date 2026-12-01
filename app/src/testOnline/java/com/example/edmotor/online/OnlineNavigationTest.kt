package com.example.edmotor.online

import com.example.edmotor.model.UserRole
import com.example.edmotor.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineNavigationTest {
    @Test
    fun cartReturnsToTheTabItWasOpenedFrom() {
        val appointments = OnlineNavigation(Routes.APPOINTMENTS)
        assertEquals(appointments, appointments.open(Routes.CAR).back())
    }

    @Test
    fun tappingCartAgainDoesNotLoseTheProductDetailOrigin() {
        val detail = OnlineNavigation().open(Routes.PRODUCT_DETAIL)
        val cart = detail.open(Routes.CAR)
        assertEquals(detail, cart.open(Routes.CAR).back())
        assertEquals(cart, cart.open(CHECKOUT_ROUTE).back())
    }

    @Test
    fun legacyRatingsRouteAndItsOrderHistoryReturnToHome() {
        val ratings = OnlineNavigation("Calificar")
        assertEquals(OnlineNavigation(), ratings.forSession(OnlineSessionResolution.RESTORING, null, false))
        val orders = ratings.open(Routes.ORDER_MANAGEMENT)
            .forSession(OnlineSessionResolution.RESOLVED, UserRole.CLIENT.name, false)
        assertEquals(OnlineNavigation(), orders.back())
    }

    @Test
    fun returningToGarageFromItsAppointmentDoesNotCreateALoop() {
        val garage = OnlineNavigation(Routes.PROFILE)
        val appointment = garage.open(Routes.APPOINTMENTS)
        assertEquals(garage, appointment.back())
        assertEquals(garage, appointment.open(Routes.PROFILE))
    }

    @Test
    fun aRestoredClientDestinationWaitsForSessionVerification() {
        val checkout = OnlineNavigation().open(Routes.CAR).open(CHECKOUT_ROUTE)
        assertEquals(checkout, checkout.forSession(OnlineSessionResolution.RESTORING, null, hasProduct = false))
        assertEquals(checkout, checkout.forSession(OnlineSessionResolution.UNAVAILABLE, null, hasProduct = false))
        assertEquals(checkout, checkout.forSession(OnlineSessionResolution.RESOLVED, UserRole.CLIENT.name, hasProduct = false))
        assertEquals(Routes.CAR, checkout.forSession(OnlineSessionResolution.RESOLVED, null, hasProduct = false).route)
        assertEquals(Routes.HOME, checkout.forSession(OnlineSessionResolution.RESOLVED, UserRole.WORKSHOP.name, hasProduct = false).route)
    }

    @Test
    fun authenticatingFromProfileOpensHomeForAnyAccount() {
        val profile = OnlineNavigation().open(Routes.ACCOUNT_PROFILE)
        val resolved = OnlineSessionResolution.RESOLVED
        for (entry in listOf(AccessEntry.PROFILE, AccessEntry.PROFILE_REGISTER)) {
            assertEquals(profile, profile.forSession(resolved, null, hasProduct = false, accessEntry = entry))
            assertEquals(OnlineNavigation(), profile.forSession(resolved, UserRole.CLIENT.name, hasProduct = false, accessEntry = entry))
            assertEquals(OnlineNavigation(), profile.forSession(resolved, UserRole.WORKSHOP.name, hasProduct = false, accessEntry = entry))
        }
        assertEquals(profile, profile.forSession(resolved, UserRole.CLIENT.name, hasProduct = false))
    }

    @Test
    fun authenticatingForASpecificActionKeepsItsDestination() {
        val destinations = mapOf(
            AccessEntry.CART to OnlineNavigation().open(Routes.CAR).open(CHECKOUT_ROUTE),
            AccessEntry.APPOINTMENTS to OnlineNavigation(Routes.APPOINTMENTS),
            AccessEntry.GARAGE to OnlineNavigation(Routes.PROFILE)
        )
        for ((entry, destination) in destinations) {
            assertEquals(
                destination,
                destination.forSession(OnlineSessionResolution.RESOLVED, UserRole.CLIENT.name, hasProduct = false, accessEntry = entry)
            )
        }
    }

    @Test
    fun leavingTheReceiptDoesNotReopenTheCompletedCheckout() {
        val orders = OnlineNavigation(PURCHASE_RECEIPT_ROUTE).back()
        assertEquals(Routes.ORDER_MANAGEMENT, orders.route)
        assertEquals(Routes.PROFILE, orders.back().route)
    }

    @Test
    fun statisticsRequireAVerifiedOwnerAndAreRemovedFromClientHistory() {
        assertTrue(requiresVerifiedSession(Routes.STATISTICS))
        val statistics = OnlineNavigation().open(Routes.STATISTICS)
        val resolved = OnlineSessionResolution.RESOLVED
        assertEquals(statistics, statistics.forSession(resolved, UserRole.WORKSHOP.name, hasProduct = false))
        assertEquals(Routes.HOME, statistics.forSession(resolved, UserRole.CLIENT.name, hasProduct = false).route)
        assertEquals(Routes.HOME, statistics.forSession(resolved, null, hasProduct = false).route)

        val detail = statistics.open(Routes.PRODUCT_DETAIL)
        val clientDetail = detail.forSession(resolved, UserRole.CLIENT.name, hasProduct = true)
        assertEquals(Routes.HOME, clientDetail.back().route)
    }
}
