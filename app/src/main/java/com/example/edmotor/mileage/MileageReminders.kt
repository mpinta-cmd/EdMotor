package com.example.edmotor.mileage

internal enum class PreventiveService(val label: String, val maximumWarningKm: Int) {
    OIL("Cambio de aceite", 500),
    TIMING_BELT("Correa de distribución", 1_000)
}

internal enum class MileageNotice { ON_TRACK, PREPARE, DUE }

internal data class MileageServiceTarget(
    val service: PreventiveService,
    val maintenanceId: Long,
    val lastMileageKm: Int,
    val nextMileageKm: Int
) {
    fun noticeAt(mileageKm: Int?): MileageNotice? {
        if (mileageKm == null || nextMileageKm <= lastMileageKm) return null
        val warningKm = ((nextMileageKm - lastMileageKm) / 10).coerceIn(1, service.maximumWarningKm)
        return when {
            mileageKm >= nextMileageKm -> MileageNotice.DUE
            nextMileageKm - mileageKm <= warningKm -> MileageNotice.PREPARE
            else -> MileageNotice.ON_TRACK
        }
    }
}

internal fun estimatedMileageKm(confirmedKm: Int, anchorMeters: Long, totalMeters: Long): Int? {
    if (totalMeters <= anchorMeters) return null
    return (confirmedKm.toLong() + (totalMeters - anchorMeters) / 1_000)
        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}
