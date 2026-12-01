package com.example.edmotor.model

object AppointmentStatus {
    const val PENDING = "PENDING"
    const val CONFIRMED = "CONFIRMED"
    const val REJECTED = "REJECTED"
    const val CANCELLED = "CANCELLED"
    const val COMPLETED = "COMPLETED"

    fun isActive(status: String): Boolean = status == PENDING || status == CONFIRMED
}

enum class AppointmentSyncState { NOT_CONFIGURED, LOADING, UP_TO_DATE, UNAVAILABLE }

object AppointmentServiceType {
    const val OIL_CHANGE = "Cambio de aceite"
    const val TIMING_BELT_CHANGE = "Cambio de correa de distribución"

    val options = listOf(
        "Revisión general",
        "Mantenimiento preventivo",
        "Diagnóstico",
        OIL_CHANGE,
        TIMING_BELT_CHANGE,
        "Frenos",
        "Neumáticos"
    )
}

data class Appointment(
    val id: Long,
    val clientAuthId: String,
    val clientName: String,
    val clientUsername: String,
    val clientPhone: String?,
    val vehicleBrand: String,
    val vehicleModel: String,
    val vehicleYear: Int,
    val vehiclePlate: String,
    val scheduledAtMillis: Long,
    val description: String,
    val status: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    val finishedAtMillis: Long?
        get() = updatedAtMillis.takeIf { status == AppointmentStatus.COMPLETED }
}

sealed interface AppointmentOperationResult {
    data class Success(val message: String, val workId: Long? = null) : AppointmentOperationResult
    data class Error(val message: String) : AppointmentOperationResult
}
