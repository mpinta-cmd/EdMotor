package com.example.edmotor.online

internal fun catalogHasSpaceToHideBars(
    measuredBottomPx: Int,
    viewportEndPx: Int,
    unseenItems: Int,
    columns: Int,
    minimumRowHeightPx: Int,
    expansionPx: Int
): Boolean {
    // Ignore incomplete rows and spacing to keep this a lower bound on the content beyond the viewport.
    val unseenRows = unseenItems.coerceAtLeast(0) / columns.coerceAtLeast(1)
    val contentEnd = measuredBottomPx.toLong() + unseenRows.toLong() * minimumRowHeightPx
    return contentEnd > viewportEndPx.toLong() + expansionPx
}

internal class OnlineCatalogScrollMotion(
    private val travelPx: Float,
    private val flingVelocityPx: Float
) {
    // Al llegar al final del contenido, mover las barras cambia el alto visible:
    // la lista se reacomoda, vuelve a tener espacio y las barras se mueven otra vez.
    // Ese ciclo es el "rebote" o "vibración" al fondo de la pantalla. Por eso, cuando
    // el usuario empuja contra el final, las barras se congelan hasta que regrese
    // hacia arriba una distancia clara.
    private var endLocked = false
    private var reverseTravel = 0f
    private val unlockTravelPx = travelPx / 2f

    fun reset() {
        endLocked = false
        reverseTravel = 0f
    }

    fun drag(fraction: Float, consumedY: Float, availableY: Float, canHide: Boolean): Float {
        if (endLocked) {
            val towardTop = consumedY.coerceAtLeast(0f) + availableY.coerceAtLeast(0f)
            if (towardTop > 0f) reverseTravel += towardTop
            if (reverseTravel < unlockTravelPx) return fraction
            reset()
        }
        if (availableY < 0f) {
            // El contenido ya no puede bajar más: se aplica lo que sí se desplazó y se congela.
            endLocked = true
            reverseTravel = 0f
        }
        val movementY = consumedY + availableY
        val barMovementY = when {
            movementY > 0f -> movementY
            canHide && consumedY < 0f -> consumedY
            else -> 0f
        }
        return (fraction - barMovementY / travelPx).coerceIn(0f, 1f)
    }

    fun settle(fraction: Float, velocityY: Float = 0f): Float {
        if (fraction <= 0f) return 0f
        if (fraction >= 1f) return 1f

        return when {
            velocityY <= -flingVelocityPx && fraction >= MIN_FLING_TRAVEL -> 1f
            velocityY >= flingVelocityPx && 1f - fraction >= MIN_FLING_TRAVEL -> 0f
            fraction >= 0.5f -> 1f
            else -> 0f
        }
    }

    private companion object {
        const val MIN_FLING_TRAVEL = 0.07f
    }
}
