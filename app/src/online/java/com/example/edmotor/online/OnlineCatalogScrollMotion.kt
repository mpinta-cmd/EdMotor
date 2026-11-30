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
    fun drag(fraction: Float, consumedY: Float, availableY: Float, canHide: Boolean): Float {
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
