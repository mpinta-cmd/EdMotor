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

internal data class GpsMileageSession(val id: String, val profile: String, val vehicleKey: String)

internal object GpsMileageTracker {
    private const val PREFERENCES = "edmotor_gps_mileage"
    private const val ACTIVE_ID = "active-id"
    private const val ACTIVE_PROFILE = "active-profile"
    private const val ACTIVE_VEHICLE = "active-vehicle"
    private val mutableState = MutableStateFlow(GpsMileageState())
    private val automaticRevision = MutableStateFlow(0)
    private var activeSession: GpsMileageSession? = null

    val state = mutableState.asStateFlow()
    val automaticChanges = automaticRevision.asStateFlow()

    fun hasPrecisePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun totalMeters(context: Context, vehicleKey: String): Long =
        preferences(context).getLong(vehicleKey, 0L)

    fun automaticVehicleKey(context: Context, profile: String): String? =
        preferences(context).getString("automatic:$profile", null)

    @MainThread
    fun enableAutomatic(context: Context, profile: String, vehicleKey: String): Boolean {
        require(vehicleKey.startsWith("$profile:vehicle:"))
        if (!hasPrecisePermission(context)) {
            return startFailed(vehicleKey, "Activa la ubicación precisa para estimar el kilometraje.")
        }
        if (automaticVehicleKey(context, profile) != vehicleKey) {
            preferences(context).edit().putString("automatic:$profile", vehicleKey).apply()
            automaticRevision.value++
        }
        return resumeAutomatic(context, profile, vehicleKey)
    }

    @MainThread
    fun resumeAutomatic(context: Context, profile: String, vehicleKey: String): Boolean {
        if (automaticVehicleKey(context, profile) != vehicleKey) return false
        val current = mutableState.value
        if (current.active && current.vehicleKey == vehicleKey) return true
        stop(context)
        if (!hasPrecisePermission(context)) {
            return startFailed(vehicleKey, "Activa la ubicación precisa para estimar el kilometraje.")
        }
        val location = context.getSystemService(LocationManager::class.java)
        if (location?.isProviderEnabled(LocationManager.GPS_PROVIDER) != true) {
            return startFailed(vehicleKey, "Activa la ubicación del celular para reanudar el seguimiento.")
        }

        val session = GpsMileageSession(UUID.randomUUID().toString(), profile, vehicleKey)
        preferences(context).edit()
            .putString(ACTIVE_ID, session.id)
            .putString(ACTIVE_PROFILE, session.profile)
            .putString(ACTIVE_VEHICLE, session.vehicleKey)
            .apply()
        activeSession = session
        mutableState.value = GpsMileageState(vehicleKey = vehicleKey, active = true)
        val intent = Intent(context, GpsMileageService::class.java)
            .setAction(GpsMileageService.ACTION_START)
            .putExtra(GpsMileageService.EXTRA_SESSION, session.id)
        return try {
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (_: IllegalStateException) {
            finish(context, session.id, "Vuelve a abrir EdMotor para reanudar el seguimiento GPS.")
            false
        } catch (_: SecurityException) {
            finish(context, session.id, "Revisa el permiso de ubicación para reanudar el seguimiento GPS.")
            false
        }
    }

    @MainThread
    fun disableAutomatic(context: Context, profile: String, vehicleKey: String? = null) {
        val selected = automaticVehicleKey(context, profile) ?: return
        if (vehicleKey != null && vehicleKey != selected) return
        preferences(context).edit().remove("automatic:$profile").apply()
        automaticRevision.value++
        stop(context, selected)
        clearError(selected)
    }

    @MainThread
    fun stop(context: Context, vehicleKey: String? = null) {
        val session = activeSession ?: savedSession(context) ?: return
        if (vehicleKey != null && session.vehicleKey != vehicleKey) return
        clearSession(context)
        val current = mutableState.value
        mutableState.value = current.copy(active = false, hasSignal = false)
        context.stopService(Intent(context, GpsMileageService::class.java))
    }

    @MainThread
    fun keepAutomaticForProfile(context: Context, profile: String?) {
        val session = activeSession ?: savedSession(context) ?: return
        if (session.profile != profile) stop(context, session.vehicleKey)
    }

    @MainThread
    internal fun disableFromNotification(context: Context, requestedSession: String?): Boolean {
        val session = activeSession ?: savedSession(context) ?: return false
        if (session.id != requestedSession || automaticVehicleKey(context, session.profile) != session.vehicleKey) return false
        disableAutomatic(context, session.profile, session.vehicleKey)
        return true
    }

    @MainThread
    fun clearError(vehicleKey: String) {
        val current = mutableState.value
        if (current.vehicleKey == vehicleKey && current.error != null) {
            mutableState.value = current.copy(error = null)
        }
    }

    internal fun isActive(session: String): Boolean = session == activeSession?.id

    @MainThread
    internal fun sessionForStart(context: Context, requestedSession: String?): GpsMileageSession? {
        val session = activeSession ?: if (requestedSession == null) savedSession(context) else null
        if (session == null || (requestedSession != null && session.id != requestedSession) ||
            automaticVehicleKey(context, session.profile) != session.vehicleKey
        ) return null
        if (activeSession == null) {
            // Android supplies a null Intent when it recreates the ongoing foreground service.
            activeSession = session
            mutableState.value = GpsMileageState(vehicleKey = session.vehicleKey, active = true)
        }
        return session
    }

    @MainThread
    internal fun update(context: Context, session: String, tripMeters: Long, baseMeters: Long) {
        if (!isActive(session)) return
        val current = mutableState.value
        val key = current.vehicleKey ?: return
        val total = baseMeters + tripMeters
        if (tripMeters > current.tripMeters) {
            preferences(context).edit().putLong(key, total).apply()
            MileageReminderNotifier.check(context, key, total)
        }
        mutableState.value = current.copy(tripMeters = tripMeters, hasSignal = true, error = null)
    }

    @MainThread
    internal fun onSignalLost(session: String, error: String? = null) {
        if (isActive(session)) mutableState.value = mutableState.value.copy(hasSignal = false, error = error)
    }

    @MainThread
    internal fun finish(context: Context, session: String, error: String? = null) {
        if (!isActive(session)) return
        clearSession(context)
        mutableState.value = mutableState.value.copy(active = false, hasSignal = false, error = error)
    }

    private fun startFailed(vehicleKey: String, message: String): Boolean {
        if (!mutableState.value.active) mutableState.value = GpsMileageState(vehicleKey = vehicleKey, error = message)
        return false
    }

    private fun savedSession(context: Context): GpsMileageSession? {
        val saved = preferences(context)
        val id = saved.getString(ACTIVE_ID, null) ?: return null
        val profile = saved.getString(ACTIVE_PROFILE, null) ?: return null
        val vehicleKey = saved.getString(ACTIVE_VEHICLE, null) ?: return null
        return GpsMileageSession(id, profile, vehicleKey)
    }

    private fun clearSession(context: Context) {
        activeSession = null
        preferences(context).edit().remove(ACTIVE_ID).remove(ACTIVE_PROFILE).remove(ACTIVE_VEHICLE).apply()
    }

    private fun preferences(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
