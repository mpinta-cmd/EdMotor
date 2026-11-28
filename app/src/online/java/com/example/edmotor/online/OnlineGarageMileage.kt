package com.example.edmotor.online

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.edmotor.mileage.GpsMileageTracker
import com.example.edmotor.mileage.MileageReminderNotifier
import com.example.edmotor.mileage.MileageServiceTarget
import com.example.edmotor.mileage.PreventiveService
import com.example.edmotor.model.AppointmentServiceType
import com.example.edmotor.model.UserRole

internal data class OnlinePreventiveChange(
    val service: PreventiveService,
    val report: OnlineMaintenance,
    val nextMileageKm: Int?
) {
    val target: MileageServiceTarget?
        get() {
            val last = report.mileageKm ?: return null
            val next = nextMileageKm?.takeIf { it > last } ?: return null
            return MileageServiceTarget(service, report.id, last, next)
        }
}

internal fun latestPreventiveChanges(
    reports: List<OnlineMaintenance>, appointments: List<OnlineAppointment>
): Map<Long, List<OnlinePreventiveChange>> {
    val appointmentById = appointments.associateBy { it.id }
    return reports.groupBy { it.vehicleId }.mapValues { (_, vehicleReports) ->
        val newest = vehicleReports.sortedWith(
            compareByDescending<OnlineMaintenance> {
                it.performedAtMillis ?: it.appointmentId?.let(appointmentById::get)?.finishedAtMillis ?: it.createdAtMillis
            }
                .thenByDescending { it.id }
        )
        PreventiveService.entries.mapNotNull { service ->
            val appointmentType = when (service) {
                PreventiveService.OIL -> AppointmentServiceType.OIL_CHANGE
                PreventiveService.TIMING_BELT -> AppointmentServiceType.TIMING_BELT_CHANGE
            }
            newest.firstNotNullOfOrNull { report ->
                val next = when (service) {
                    PreventiveService.OIL -> report.nextOilChangeKm
                    PreventiveService.TIMING_BELT -> report.nextTimingBeltChangeKm
                }
                val serviceType = report.serviceType ?: report.appointmentId?.let(appointmentById::get)?.serviceType
                if (next != null || serviceType == appointmentType) {
                    OnlinePreventiveChange(service, report, next)
                } else null
            }
        }
    }
}

private fun OnlineVehicle.mileageKey(profile: String) = "$profile:vehicle:$id"
private val OnlineVehicle.mileageLabel get() = "$brand $model"

@Composable
internal fun SynchronizeOnlineMileage(vm: OnlineViewModel, state: OnlineState) {
    val user = state.user?.takeIf { it.role == UserRole.CLIENT.name } ?: return
    val context = LocalContext.current.applicationContext
    val profile = vm.onlineProfileScope(user.id)
    val maintenanceLoaded = state.syncStatus(OnlineResource.MAINTENANCE).loaded
    LaunchedEffect(profile, state.vehicles, state.maintenance, state.appointments, maintenanceLoaded) {
        val changes = if (maintenanceLoaded) latestPreventiveChanges(state.maintenance, state.appointments) else null
        state.vehicles.filter { it.clientId == user.id }.forEach { vehicle ->
            val kilometers = vehicle.odometerKm ?: return@forEach
            val key = vehicle.mileageKey(profile)
            MileageReminderNotifier.synchronize(
                context, profile, key, vehicle.mileageLabel, kilometers, vehicle.odometerUpdatedAtMillis,
                GpsMileageTracker.totalMeters(context, key), changes?.get(vehicle.id).orEmpty().mapNotNull { it.target }
                    .takeIf { maintenanceLoaded }
            )
        }
    }
}

@Composable
internal fun OnlineGarageMileage(
    vm: OnlineViewModel,
    state: OnlineState,
    vehicle: OnlineVehicle,
    changes: List<OnlinePreventiveChange>,
    canEdit: Boolean
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val profile = vm.onlineProfileScope(state.user?.id)
    val key = vehicle.mileageKey(profile)
    val gps by GpsMileageTracker.state.collectAsStateWithLifecycle()
    val alertsRevision by MileageReminderNotifier.changes.collectAsStateWithLifecycle()
    var permissionRevision by remember { mutableIntStateOf(0) }
    var editing by rememberSaveable(key) { mutableStateOf(false) }
    var permissionNote by rememberSaveable(key) { mutableStateOf<String?>(null) }
    val result = state.odometerResult?.takeIf { it.vehicleId == vehicle.id }
    val confirmed = vehicle.odometerKm
    val totalMeters = if (canEdit) GpsMileageTracker.totalMeters(context, key) else 0L
    val estimated = if (canEdit) {
        MileageReminderNotifier.estimate(context, key, confirmed, vehicle.odometerUpdatedAtMillis, totalMeters)
    } else null
    val tracking = when {
        !gps.active -> OnlineMileageTrackingStatus.INACTIVE
        gps.vehicleKey == key -> OnlineMileageTrackingStatus.TRACKING
        else -> OnlineMileageTrackingStatus.OTHER_VEHICLE
    }
    val alerts = remember(context, profile, alertsRevision, permissionRevision) {
        MileageReminderNotifier.enabled(context, profile)
    }
    val reminders = changes.map { change ->
        val confirmedNotice = change.target?.noticeAt(confirmed)
        val estimatedNotice = change.target?.noticeAt(estimated)
        val useEstimate = estimatedNotice != null && (confirmedNotice == null || estimatedNotice > confirmedNotice)
        val reading = if (useEstimate) estimated else confirmed
        OnlineMileageReminder(
            kind = change.service,
            lastMileageKm = change.report.mileageKm,
            nextMileageKm = change.target?.nextMileageKm,
            notice = if (useEstimate) estimatedNotice else confirmedNotice,
            remainingKm = reading?.let { km -> change.target?.let { (it.nextMileageKm - km).coerceAtLeast(0) } },
            estimatedNotice = useEstimate
        )
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionRevision++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    fun startTracking() {
        if (!canEdit || confirmed == null) return
        permissionNote = null
        GpsMileageTracker.clearError(key)
        MileageReminderNotifier.synchronize(
            context, profile, key, vehicle.mileageLabel, confirmed, vehicle.odometerUpdatedAtMillis,
            GpsMileageTracker.totalMeters(context, key), changes.mapNotNull { it.target }
        )
        GpsMileageTracker.start(context, key)
    }

    fun updateAlerts(enabled: Boolean) {
        MileageReminderNotifier.setEnabled(context, profile, enabled)
        permissionRevision++
        if (enabled) {
            state.vehicles.filter { it.clientId == vehicle.clientId }.forEach {
                val vehicleKey = it.mileageKey(profile)
                MileageReminderNotifier.check(context, vehicleKey, GpsMileageTracker.totalMeters(context, vehicleKey))
            }
        }
    }

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (GpsMileageTracker.hasPrecisePermission(context)) startTracking()
        else permissionNote = "Autoriza la ubicación precisa de EdMotor para iniciar el recorrido GPS."
    }
    val alertPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) updateAlerts(true)
        else permissionNote = "Puedes activar las notificaciones de EdMotor en los ajustes del teléfono."
    }
    LaunchedEffect(result, editing) {
        if (editing && result != null && result.error == null) {
            editing = false
            vm.clearOdometerResult(vehicle.id)
        }
    }

    OnlineMileageCard(
        confirmedMileageKm = confirmed,
        estimatedMileageKm = estimated,
        tracking = tracking,
        activeVehicleLabel = state.vehicles.firstOrNull { it.mileageKey(profile) == gps.vehicleKey }?.mileageLabel,
        reminders = reminders,
        canEdit = canEdit,
        isBusy = state.busy,
        notificationsEnabled = alerts,
        onConfirmMileage = {
            vm.clearOdometerResult(vehicle.id)
            editing = true
        },
        onStartTracking = {
            if (GpsMileageTracker.hasPrecisePermission(context)) startTracking()
            else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        },
        onStopTracking = { GpsMileageTracker.stop(context, key) },
        onToggleNotifications = {
            permissionNote = null
            when {
                alerts -> updateAlerts(false)
                MileageReminderNotifier.hasPermission(context) -> updateAlerts(true)
                Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED -> alertPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> {
                    MileageReminderNotifier.setEnabled(context, profile, true)
                    val settings = if (Build.VERSION.SDK_INT >= 26) {
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    } else {
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    }
                    context.startActivity(settings)
                }
            }
        },
        gpsNote = permissionNote ?: gps.error?.takeIf { gps.vehicleKey == key } ?:
            "Buscando una señal GPS precisa…".takeIf { tracking == OnlineMileageTrackingStatus.TRACKING && !gps.hasSignal },
        shouldShowReminders = state.syncStatus(OnlineResource.MAINTENANCE).loaded
    )
    if (editing && canEdit) {
        OnlineMileageConfirmationSheet(
            vehicleLabel = vehicle.mileageLabel,
            confirmedMileageKm = confirmed,
            estimatedMileageKm = estimated,
            busy = state.busy,
            errorMessage = result?.error,
            onConfirm = { vm.confirmOdometer(vehicle.id, it) },
            onDismiss = {
                vm.clearOdometerResult(vehicle.id)
                editing = false
            }
        )
    }
}
