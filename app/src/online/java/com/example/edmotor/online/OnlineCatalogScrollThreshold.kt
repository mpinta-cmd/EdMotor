package com.example.edmotor.online

internal class OnlineCatalogScrollThreshold(private val thresholdPx: Float) {
    private var previousVisibility: Boolean? = null
    private var distancePx = 0f

    fun onScroll(visible: Boolean, consumedY: Float, availableY: Float): Boolean? {
        if (previousVisibility != visible) {
            previousVisibility = visible
            distancePx = 0f
        }

        val movementY = consumedY + availableY
        val changedDirection = if (visible) movementY > 0f else movementY < 0f
        if (changedDirection) {
            distancePx = 0f
            return null
        }

        // Leave controls visible when the grid has no more content to scroll.
        val distanceTowardToggle = if (visible) -consumedY else movementY
        if (distanceTowardToggle <= 0f) return null
        distancePx += distanceTowardToggle
        if (distancePx < thresholdPx) return null

        reset()
        return !visible
    }

    fun reset() {
        previousVisibility = null
        distancePx = 0f
    }
}
