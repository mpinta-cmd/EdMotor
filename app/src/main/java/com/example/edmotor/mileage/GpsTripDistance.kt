package com.example.edmotor.mileage

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

internal data class GpsTripFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val elapsedMillis: Long,
    val speedMetersPerSecond: Float? = null,
    val speedAccuracyMetersPerSecond: Float? = null
)

internal class GpsTripDistance {
    private var anchor: GpsTripFix? = null
    private var lastFix: GpsTripFix? = null

    /** A null result means the fix was rejected. A valid stationary fix adds zero meters. */
    fun add(fix: GpsTripFix): Double? {
        if (fix.accuracyMeters !in 0f..MAX_ACCURACY_METERS || fix.accuracyMeters == 0f ||
            fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0 || fix.elapsedMillis <= 0L
        ) return null

        val previous = anchor
        val last = lastFix
        if (last != null && fix.elapsedMillis <= last.elapsedMillis) return null
        if (previous == null || last == null || fix.elapsedMillis - last.elapsedMillis > MAX_FIX_GAP_MILLIS) {
            anchor = fix
            lastFix = fix
            return 0.0
        }

        val seconds = (fix.elapsedMillis - last.elapsedMillis) / 1_000.0
        val stepAccuracy = (last.accuracyMeters + fix.accuracyMeters).toDouble()
        if (distanceBetween(last, fix) > MAX_SPEED_METERS_PER_SECOND * seconds + stepAccuracy) return null

        lastFix = fix
        // Break the segment at each stop or pedestrian-speed fix so a later drive cannot add it.
        if (!last.indicatesDriving || !fix.indicatesDriving) {
            anchor = fix
            return 0.0
        }
        val meters = distanceBetween(previous, fix)
        val accuracy = (previous.accuracyMeters + fix.accuracyMeters).toDouble()
        if (meters < max(MIN_MOVEMENT_METERS, accuracy * 0.85)) return 0.0

        anchor = fix
        return meters
    }

    private val GpsTripFix.indicatesDriving: Boolean
        get() {
            val speed = speedMetersPerSecond ?: return false
            val uncertainty = speedAccuracyMetersPerSecond ?: 0f
            return uncertainty >= 0f && speed <= MAX_SPEED_METERS_PER_SECOND &&
                speed - uncertainty >= MIN_DRIVING_SPEED_METERS_PER_SECOND
        }

    private fun distanceBetween(from: GpsTripFix, to: GpsTripFix): Double {
        val latitude = Math.toRadians(to.latitude - from.latitude) / 2
        val longitude = Math.toRadians(to.longitude - from.longitude) / 2
        val latitudeTerm = sin(latitude)
        val longitudeTerm = sin(longitude)
        val haversine = latitudeTerm * latitudeTerm + longitudeTerm * longitudeTerm *
            cos(Math.toRadians(from.latitude)) * cos(Math.toRadians(to.latitude))
        return 2 * EARTH_RADIUS_METERS * asin(sqrt(haversine.coerceIn(0.0, 1.0)))
    }

    private companion object {
        const val EARTH_RADIUS_METERS = 6_371_000.0
        const val MAX_ACCURACY_METERS = 25f
        const val MAX_FIX_GAP_MILLIS = 30_000L
        const val MAX_SPEED_METERS_PER_SECOND = 70.0
        const val MIN_MOVEMENT_METERS = 8.0
        const val MIN_DRIVING_SPEED_METERS_PER_SECOND = 4.5f
    }
}
