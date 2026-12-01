package com.example.edmotor.online

import android.Manifest
import android.content.Context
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
import androidx.lifecycle.repeatOnLifecycle
import com.example.edmotor.mileage.GpsMileageTracker
import com.example.edmotor.mileage.MileageReminderNotifier
import com.example.edmotor.mileage.MileageServiceTarget
import com.example.edmotor.mileage.PreventiveService
import com.example.edmotor.model.AppointmentServiceType
import com.example.edmotor.model.UserRole

internal data class OnlinePreventiveChange(
    val service: PreventiveService,
    val report: OnlineMaintenance?,
    val nextMileageKm: Int?,
    val baseline: OnlineVehicleBaseline? = null
) {
    val lastMileageKm get() = baseline?.lastMileageKm ?: report?.mileageKm
    val target: MileageServiceTarget?
        get() {
            val last = lastMileageKm ?: return null
            val next = nextMileageKm?.takeIf { it > last } ?: return null
            val recordId = report?.id ?: -(baseline?.updatedAtMillis ?: return null)
            return MileageServiceTarget(service, recordId, last, next)
        }
}

internal fun latestPreventiveChanges(
    reports: List<OnlineMaintenance>, appointments: List<OnlineAppointment>,
    baselines: List<OnlineVehicleBaseline> = emptyList()
): Map<Long, List<OnlinePreventiveChange>> {
    val appointmentById = appointments.associateBy { it.id }
    fun performedAt(report: OnlineMaintenance) =
        report.performedAtMillis ?: report.appointmentId?.let(appointmentById::get)?.finishedAtMillis ?: report.createdAtMillis
    val reportsByVehicle = reports.groupBy { it.vehicleId }
    val baselinesByVehicle = baselines.groupBy { it.vehicleId }
    return (reportsByVehicle.keys + baselinesByVehicle.keys).associateWith { vehicleId ->
        val vehicleReports = reportsByVehicle[vehicleId].orEmpty()
        val vehicleBaselines = baselinesByVehicle[vehicleId].orEmpty()
        val newest = vehicleReports.sortedWith(
            compareByDescending(::performedAt)
                .thenByDescending { it.id }
        )
        PreventiveService.entries.mapNotNull { service ->
            val appointmentType = when (service) {
                PreventiveService.OIL -> AppointmentServiceType.OIL_CHANGE
                PreventiveService.TIMING_BELT -> AppointmentServiceType.TIMING_BELT_CHANGE
            }
            val workshop = newest.firstNotNullOfOrNull { report ->
                val next = when (service) {
                    PreventiveService.OIL -> report.nextOilChangeKm
                    PreventiveService.TIMING_BELT -> report.nextTimingBeltChangeKm
                }
                val serviceType = report.serviceType ?: report.appointmentId?.let(appointmentById::get)?.serviceType
                if (next != null || serviceType == appointmentType) {
                    OnlinePreventiveChange(service, report, next)
                } else null
            }
            val baseline = vehicleBaselines.firstOrNull { it.service == service.name } ?: return@mapNotNull workshop
            val workshopKm = workshop?.lastMileageKm
            val workshopTime = workshop?.report?.let(::performedAt)
            if (workshopKm != null && (workshopKm > baseline.lastMileageKm ||
                    workshopKm == baseline.lastMileageKm && workshopTime != null && workshopTime >= baseline.updatedAtMillis)) {
                workshop
            } else {
                OnlinePreventiveChange(service, null, baseline.nextMileageKm, baseline)
            }
        }
    }
}

internal fun OnlineVehicle.mileageKey(profile: String) = "$profile:vehicle:$id"
private val OnlineVehicle.mileageLabel get() = "$brand $model"

internal fun setOnlineMileageAlerts(context: Context, profile: String, vehicles: List<OnlineVehicle>, enabled: Boolean) {
    MileageReminderNotifier.setEnabled(context, profile, enabled)
    if (enabled) vehicles.forEach {
        val vehicleKey = it.mileageKey(profile)
        MileageReminderNotifier.check(context, vehicleKey, GpsMileageTracker.totalMeters(context, vehicleKey))
    }
}

@Composable
internal fun SynchronizeOnlineMileage(vm: OnlineViewModel, state: OnlineState) {
    val user = state.user?.takeIf { it.role == UserRole.CLIENT.name } ?: return
    val context = LocalContext.current.applicationContext
    val profile = vm.onlineProfileScope(user.id)
    val maintenanceLoaded = state.syncStatus(OnlineResource.MAINTENANCE).loaded &&
        state.syncStatus(OnlineResource.MAINTENANCE_BASELINES).loaded
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val automaticRevision by GpsMileageTracker.automaticChanges.collectAsStateWithLifecycle()
    val activeKey = remember(context, profile, automaticRevision) { GpsMileageTracker.automaticVehicleKey(context, profile) }
    val automaticVehicle = state.vehicles.firstOrNull {
        it.clientId == user.id && it.odometerKm != null && it.mileageKey(profile) == activeKey
    }
    LaunchedEffect(profile, state.vehicles, state.maintenance, state.appointments, state.maintenanceBaselines, maintenanceLoaded) {
        val changes = if (maintenanceLoaded) latestPreventiveChanges(
            state.maintenance, state.appointments, state.maintenanceBaselines
        ) else null
        state.vehicles.filter { it.clientId == user.id }.forEach { vehicle ->
            val kilometers = vehicle.odometerKm ?: return@forEach
            val key = vehicle.mileageKey(profile)
            MileageReminderNotifier.synchronize(
                context, profile, key, vehicle.mileageLabel, kilometers, vehicle.odometerUpdatedAtMillis,
                GpsMileageTracker.totalMeters(context, key), changes?.let { it[vehicle.id].orEmpty().mapNotNull { change -> change.target } }
            )
        }
    }
    LaunchedEffect(lifecycle, profile, automaticVehicle?.id) {
        if (automaticVehicle != null) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            GpsMileageTracker.resumeAutomatic(context, profile, automaticVehicle.mileageKey(profile))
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
    val automaticRevision by GpsMileageTracker.automaticChanges.collectAsStateWithLifecycle()
    val alertsRevision by MileageReminderNotifier.changes.collectAsStateWithLifecycle()
    var permissionRevision by remember { mutableIntStateOf(0) }
    var editing by rememberSaveable(key) { mutableStateOf(false) }
    var editingBaseline by rememberSaveable(key) { mutableStateOf<PreventiveService?>(null) }
    var permissionNote by rememberSaveable(key) { mutableStateOf<String?>(null) }
    val result = state.odometerResult?.takeIf { it.vehicleId == vehicle.id }
    val baselineResult = state.baselineSaveResult?.takeIf { it.vehicleId == vehicle.id && it.service == editingBaseline?.name }
    val confirmed = vehicle.odometerKm
    val totalMeters = if (canEdit) GpsMileageTracker.totalMeters(context, key) else 0L
    val estimated = if (canEdit) {
        MileageReminderNotifier.estimate(context, key, confirmed, vehicle.odometerUpdatedAtMillis, totalMeters)
    } else null
    val automaticKey = remember(context, profile, automaticRevision) { GpsMileageTracker.automaticVehicleKey(context, profile) }
    val tracking = when {
        automaticKey == key && gps.active && gps.vehicleKey == key -> OnlineMileageTrackingStatus.TRACKING
        automaticKey == key -> OnlineMileageTrackingStatus.PAUSED
        automaticKey != null -> OnlineMileageTrackingStatus.OTHER_VEHICLE
        else -> OnlineMileageTrackingStatus.INACTIVE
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
            lastMileageKm = change.lastMileageKm,
            nextMileageKm = change.target?.nextMileageKm,
            notice = if (useEstimate) estimatedNotice else confirmedNotice,
            remainingKm = reading?.let { km -> change.target?.let { (it.nextMileageKm - km).coerceAtLeast(0) } },
            estimatedNotice = useEstimate,
            selfReported = change.baseline != null
        )
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionRevision++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    fun startTracking(): Boolean {
        if (!canEdit || confirmed == null) return false
        permissionNote = null
        GpsMileageTracker.clearError(key)
        MileageReminderNotifier.synchronize(
            context, profile, key, vehicle.mileageLabel, confirmed, vehicle.odometerUpdatedAtMillis,
            GpsMileageTracker.totalMeters(context, key),
            changes.mapNotNull { it.target }.takeIf {
                state.syncStatus(OnlineResource.MAINTENANCE).loaded &&
                    state.syncStatus(OnlineResource.MAINTENANCE_BASELINES).loaded
            }
        )
        GpsMileageTracker.enableAutomatic(context, profile, key)
        return GpsMileageTracker.automaticVehicleKey(context, profile) == key
    }

    fun updateAlerts(enabled: Boolean) {
        setOnlineMileageAlerts(context, profile, state.vehicles.filter { it.clientId == vehicle.clientId }, enabled)
        permissionRevision++
    }

    val alertPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) updateAlerts(true)
        else permissionNote = "Puedes activar las notificaciones de EdMotor en los ajustes del teléfono."
    }
    fun enableAlerts() {
        when {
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
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (GpsMileageTracker.hasPrecisePermission(context)) {
            if (startTracking() && !alerts) enableAlerts()
        } else {
            permissionNote = "Autoriza la ubicación precisa en los ajustes de EdMotor para activar el seguimiento."
        }
    }
    LaunchedEffect(result, editing) {
        if (editing && result != null && result.error == null) {
            editing = false
            vm.clearOdometerResult(vehicle.id)
        }
    }
    LaunchedEffect(baselineResult) {
        if (baselineResult != null && baselineResult.error == null) {
            editingBaseline = null
            vm.clearBaselineSaveResult(vehicle.id)
        }
    }

    OnlineMileageCard(
        confirmedMileageKm = confirmed,
        estimatedMileageKm = estimated,
        tracking = tracking,
        activeVehicleLabel = state.vehicles.firstOrNull { it.mileageKey(profile) == automaticKey }?.mileageLabel,
        reminders = reminders,
        canEdit = canEdit,
        isBusy = state.busy,
        notificationsEnabled = alerts,
        onConfirmMileage = {
            vm.clearOdometerResult(vehicle.id)
            editing = true
        },
        onStartTracking = {
            if (GpsMileageTracker.hasPrecisePermission(context)) {
                if (startTracking() && !alerts) enableAlerts()
            } else {
                locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        },
        onStopTracking = { GpsMileageTracker.disableAutomatic(context, profile, key) },
        onEditBaseline = { service ->
            vm.clearBaselineSaveResult(vehicle.id)
            editingBaseline = service
        },
        onToggleNotifications = {
            permissionNote = null
            if (alerts) updateAlerts(false) else enableAlerts()
        },
        gpsNote = permissionNote ?: gps.error?.takeIf { gps.vehicleKey == key } ?:
            "Buscando una señal GPS precisa…".takeIf { tracking == OnlineMileageTrackingStatus.TRACKING && !gps.hasSignal },
        shouldShowReminders = state.syncStatus(OnlineResource.MAINTENANCE).loaded || reminders.isNotEmpty()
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
    editingBaseline?.takeIf { canEdit }?.let { service ->
        OnlineMileageBaselineSheet(
            service = service,
            baseline = state.maintenanceBaselines.firstOrNull { it.vehicleId == vehicle.id && it.service == service.name },
            confirmedMileageKm = confirmed,
            busy = state.busy,
            errorMessage = baselineResult?.error,
            onSave = { vm.saveMaintenanceBaseline(vehicle.id, service.name, it) },
            onDismiss = {
                vm.clearBaselineSaveResult(vehicle.id)
                editingBaseline = null
            }
        )
    }
}
