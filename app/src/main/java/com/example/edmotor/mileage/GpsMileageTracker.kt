package com.example.edmotor.mileage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.annotation.MainThread
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

internal data class GpsMileageState(
    val vehicleKey: String? = null,
    val active: Boolean = false,
    val tripMeters: Long = 0L,
    val hasSignal: Boolean = false,
    val error: String? = null
)

internal object GpsMileageTracker {
    private const val PREFERENCES = "edmotor_gps_mileage"
    private val mutableState = MutableStateFlow(GpsMileageState())
    private var activeSession: String? = null

    val state = mutableState.asStateFlow()

    fun hasPrecisePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun totalMeters(context: Context, vehicleKey: String): Long =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getLong(vehicleKey, 0L)

    @MainThread
    fun start(context: Context, vehicleKey: String): Boolean {
        if (mutableState.value.active) return mutableState.value.vehicleKey == vehicleKey
        if (vehicleKey.isBlank()) return false
        if (!hasPrecisePermission(context)) {
            return startFailed(vehicleKey, "Activa la ubicación precisa para estimar el kilometraje.")
        }
        val location = context.getSystemService(LocationManager::class.java)
        if (location?.isProviderEnabled(LocationManager.GPS_PROVIDER) != true) {
            return startFailed(vehicleKey, "Activa el GPS del celular y vuelve a iniciar el viaje.")
        }

        val session = UUID.randomUUID().toString()
        activeSession = session
        mutableState.value = GpsMileageState(vehicleKey = vehicleKey, active = true)
        val intent = Intent(context, GpsMileageService::class.java)
            .setAction(GpsMileageService.ACTION_START)
            .putExtra(GpsMileageService.EXTRA_SESSION, session)
            .putExtra(GpsMileageService.EXTRA_VEHICLE, vehicleKey)
        return try {
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (_: IllegalStateException) {
            startFailed(vehicleKey, "Abre Mi Garaje para iniciar el viaje por GPS.")
        } catch (_: SecurityException) {
            startFailed(vehicleKey, "Revisa el permiso de ubicación para iniciar el viaje.")
        }
    }

    @MainThread
    fun stop(context: Context, vehicleKey: String? = null) {
        val current = mutableState.value
        if (!current.active || (vehicleKey != null && current.vehicleKey != vehicleKey)) return
        activeSession = null
        mutableState.value = current.copy(active = false, hasSignal = false)
        context.stopService(Intent(context, GpsMileageService::class.java))
    }

    @MainThread
    fun clearError(vehicleKey: String) {
        val current = mutableState.value
        if (current.vehicleKey == vehicleKey && current.error != null) {
            mutableState.value = current.copy(error = null)
        }
    }

    internal fun isActive(session: String): Boolean = session == activeSession

    @MainThread
    internal fun update(context: Context, session: String, tripMeters: Long, baseMeters: Long) {
        if (!isActive(session)) return
        val current = mutableState.value
        val key = current.vehicleKey ?: return
        val total = baseMeters + tripMeters
        if (tripMeters > current.tripMeters) {
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putLong(key, total).apply()
            MileageReminderNotifier.check(context, key, total)
        }
        mutableState.value = current.copy(tripMeters = tripMeters, hasSignal = true)
    }

    @MainThread
    internal fun onSignalLost(session: String) {
        if (isActive(session)) mutableState.value = mutableState.value.copy(hasSignal = false)
    }

    @MainThread
    internal fun finish(session: String, error: String? = null) {
        if (!isActive(session)) return
        activeSession = null
        mutableState.value = mutableState.value.copy(active = false, hasSignal = false, error = error)
    }

    private fun startFailed(vehicleKey: String, message: String): Boolean {
        activeSession = null
        mutableState.value = GpsMileageState(vehicleKey = vehicleKey, error = message)
        return false
    }
}
