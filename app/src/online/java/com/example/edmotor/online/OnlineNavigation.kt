package com.example.edmotor.online

import androidx.compose.runtime.saveable.listSaver
import com.example.edmotor.model.UserRole
import com.example.edmotor.navigation.Routes

internal const val CHECKOUT_ROUTE = "finalizarCompra"
internal const val PURCHASE_RECEIPT_ROUTE = "compraConfirmada"
private const val RETIRED_RATINGS_ROUTE = "Calificar"

internal enum class AccessEntry(val reason: String? = null) {
    PROFILE,
    PROFILE_REGISTER,
    CART("Crea tu perfil de cliente o inicia sesión para finalizar tu compra. Tu carrito se conserva."),
    APPOINTMENTS("Crea tu perfil de cliente o inicia sesión para solicitar una cita y consultar su estado."),
    GARAGE("Crea tu perfil de cliente para guardar tus vehículos y consultar su historial.")
}

internal data class OnlineNavigation(
    val route: String = Routes.HOME,
    val origins: List<String> = emptyList()
) {
    fun open(destination: String): OnlineNavigation {
        if (destination == route) return this
        val existing = origins.indexOf(destination)
        return OnlineNavigation(
            destination,
            if (existing >= 0) origins.take(existing) else origins + route
        )
    }

    fun back(): OnlineNavigation = when {
        route == PURCHASE_RECEIPT_ROUTE -> OnlineNavigation(Routes.ORDER_MANAGEMENT, listOf(Routes.PROFILE))
        origins.isNotEmpty() -> OnlineNavigation(origins.last(), origins.dropLast(1))
        route == CHECKOUT_ROUTE -> OnlineNavigation(Routes.CAR)
        route == Routes.ORDER_MANAGEMENT -> OnlineNavigation(Routes.PROFILE)
        else -> OnlineNavigation()
    }

    fun forSession(
        resolution: OnlineSessionResolution,
        role: String?,
        hasProduct: Boolean,
        accessEntry: AccessEntry? = null
    ): OnlineNavigation {
        val restored = when {
            route == RETIRED_RATINGS_ROUTE -> OnlineNavigation()
            RETIRED_RATINGS_ROUTE in origins -> copy(
                origins = origins.map { if (it == RETIRED_RATINGS_ROUTE) Routes.HOME else it }.distinct()
            )
            else -> this
        }
        if (resolution != OnlineSessionResolution.RESOLVED) return restored
        if (role != null && (accessEntry == AccessEntry.PROFILE || accessEntry == AccessEntry.PROFILE_REGISTER)) {
            return OnlineNavigation()
        }
        val destination = allowedRoute(restored.route, role, hasProduct)
        val history = restored.origins.filter { it != destination && allowedRoute(it, role, hasProduct) == it }
        return OnlineNavigation(destination, history)
    }

    companion object {
        val Saver = listSaver<OnlineNavigation, String>(
            save = { listOf(it.route) + it.origins },
            restore = { OnlineNavigation(it.first(), it.drop(1)) }
        )
    }
}

internal fun requiresVerifiedSession(route: String): Boolean = when (route) {
    Routes.ACCOUNT_PROFILE, Routes.ORDER_MANAGEMENT, Routes.STATISTICS, CHECKOUT_ROUTE, PURCHASE_RECEIPT_ROUTE -> true
    else -> false
}

private fun allowedRoute(route: String, role: String?, hasProduct: Boolean): String = when {
    route == Routes.PRODUCT_DETAIL && !hasProduct -> Routes.HOME
    route == Routes.STATISTICS && role != UserRole.WORKSHOP.name -> Routes.HOME
    role == UserRole.WORKSHOP.name &&
        (route == Routes.CAR || route == CHECKOUT_ROUTE || route == PURCHASE_RECEIPT_ROUTE) -> Routes.HOME
    role == null && route == CHECKOUT_ROUTE -> Routes.CAR
    role == null && (route == Routes.ORDER_MANAGEMENT || route == PURCHASE_RECEIPT_ROUTE) -> Routes.PROFILE
    else -> route
}
