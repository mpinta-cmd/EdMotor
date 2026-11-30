package com.example.edmotor.online

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.edmotor.data.local.AppointmentWorkEntity
import com.example.edmotor.data.local.AppointmentWorkWithMaintenance
import com.example.edmotor.data.local.MaintenanceRecordEntity
import com.example.edmotor.data.local.MaintenancePartEntity
import com.example.edmotor.data.local.MaintenanceWithParts
import com.example.edmotor.model.Appointment
import com.example.edmotor.model.AppointmentStatus
import com.example.edmotor.model.AppointmentSyncState
import com.example.edmotor.model.Vehicle
import com.example.edmotor.ui.screens.AppointmentsScreen
import java.util.TimeZone

internal val onlineWorkshopTimeZone: TimeZone = TimeZone.getTimeZone("America/Bogota")

@Composable
internal fun OnlineAppointmentsScreen(
    vm: OnlineViewModel,
    state: OnlineState,
    requestedCalendarDay: Long? = null,
    onOpenGarage: (() -> Unit)? = null,
    onCalendarDayHandled: () -> Unit = {}
) {
    val user = state.user ?: return
    val isWorkshop = user.role == "WORKSHOP"
    val visibleAppointments = remember(state.appointments, user.id, isWorkshop) {
        state.appointments.filter { isWorkshop || it.clientId == user.id }
    }
    val visibleVehicles = remember(state.vehicles, user.id, isWorkshop) {
        state.vehicles.filter { isWorkshop || it.clientId == user.id }
    }
    val appointmentsById = remember(visibleAppointments) { visibleAppointments.associateBy { it.id } }
    val appointments = remember(visibleAppointments) { visibleAppointments.map(OnlineAppointment::toAppointment) }

    // The shared form uses an Int for its selected vehicle. Keep UI keys stable without narrowing online IDs.
    var knownVehicleIds by rememberSaveable(user.id) { mutableStateOf(longArrayOf()) }
    val vehicleIds = remember(knownVehicleIds, visibleVehicles) {
        (knownVehicleIds.asList() + visibleVehicles.map { it.id }).distinct()
    }
    SideEffect {
        if (vehicleIds.size != knownVehicleIds.size) knownVehicleIds = vehicleIds.toLongArray()
    }
    val vehicleKeys = remember(vehicleIds) { vehicleIds.mapIndexed { index, id -> id to (index + 1) }.toMap() }
    val vehiclesByKey = remember(visibleVehicles, vehicleKeys) {
        visibleVehicles.associateBy { vehicleKeys.getValue(it.id) }
    }
    val selectionVehicles = remember(vehiclesByKey, isWorkshop) {
        if (isWorkshop) emptyList() else vehiclesByKey.map { (key, vehicle) ->
            Vehicle(key, vehicle.brand, vehicle.model, vehicle.year, engine = "", plate = vehicle.plate)
        }
    }

    val appointmentWork = remember(state.maintenance, appointmentsById, vehicleKeys) {
        state.maintenance.mapIndexedNotNull { index, maintenance ->
            val appointment = maintenance.appointmentId?.let(appointmentsById::get)?.takeIf {
                it.status == AppointmentStatus.COMPLETED && it.vehicleId == maintenance.vehicleId
            } ?: return@mapIndexedNotNull null
            val vehicleKey = vehicleKeys[maintenance.vehicleId] ?: return@mapIndexedNotNull null
            val recordId = index + 1
            AppointmentWorkWithMaintenance(
                work = AppointmentWorkEntity(
                    clientAuthId = appointment.clientId.toString(),
                    appointmentId = appointment.id,
                    appointmentCreatedAtMillis = appointment.createdAtMillis,
                    vehicleId = vehicleKey,
                    finishedAtMillis = appointment.finishedAtMillis ?: appointment.updatedAtMillis,
                    maintenanceRecordId = recordId
                ),
                maintenance = MaintenanceWithParts(
                    record = MaintenanceRecordEntity(
                        id = recordId,
                        vehicleId = vehicleKey,
                        createdByUserId = 0,
                        serviceType = appointment.serviceType,
                        serviceDate = "",
                        mileageKm = maintenance.mileageKm ?: 0,
                        description = maintenance.summary,
                        laborCostCop = maintenance.laborCostCop,
                        createdAtMillis = maintenance.createdAtMillis
                    ),
                    parts = maintenance.parts.orEmpty().map { part ->
                        MaintenancePartEntity(
                            maintenanceRecordId = recordId,
                            name = part.name,
                            quantity = part.quantity.toDouble(),
                            unitPriceCop = part.unitPriceCop
                        )
                    }
                )
            )
        }
    }
    var reportAppointmentId by rememberSaveable(user.id) { mutableStateOf<Long?>(null) }
    val reportAlreadySaved = reportAppointmentId != null && state.maintenance.any { it.appointmentId == reportAppointmentId }
    val reportAppointment = reportAppointmentId?.let(appointmentsById::get)?.takeIf {
        isWorkshop && it.status == AppointmentStatus.COMPLETED && !reportAlreadySaved
    }
    LaunchedEffect(reportAlreadySaved) {
        if (reportAlreadySaved) reportAppointmentId = null
    }
    fun resolveAppointment(appointment: Appointment): OnlineAppointment? =
        appointmentsById[appointment.id]?.takeIf {
            it.clientId.toString() == appointment.clientAuthId && it.createdAtMillis == appointment.createdAtMillis
        }

    AppointmentsScreen(
        isWorkshop = isWorkshop,
        appointments = appointments,
        syncState = when {
            state.configurationError != null -> AppointmentSyncState.NOT_CONFIGURED
            state.syncStatus(OnlineResource.APPOINTMENTS).waitingForFirstData -> AppointmentSyncState.LOADING
            state.syncStatus(OnlineResource.APPOINTMENTS).unavailable -> AppointmentSyncState.UNAVAILABLE
            else -> AppointmentSyncState.UP_TO_DATE
        },
        vehicles = selectionVehicles,
        isProcessing = state.busy,
        message = state.message?.text,
        isError = state.message?.isError == true,
        onCreateAppointment = { vehicle, time, service ->
            vehiclesByKey[vehicle.id]?.let { vm.createAppointment(it.id, time, service) }
        },
        onAccept = { id -> appointmentsById[id]?.let { vm.changeAppointment(it, "CONFIRM") } },
        onReject = { id -> appointmentsById[id]?.let { vm.changeAppointment(it, "REJECT") } },
        onCancel = { appointment -> resolveAppointment(appointment)?.let(vm::cancelAppointment) },
        onReschedule = { id, time -> appointmentsById[id]?.let { vm.changeAppointment(it, "RESCHEDULE", time) } },
        onClearMessage = vm::clearMessage,
        onRefresh = vm::refresh,
        appointmentWork = appointmentWork,
        onFinish = { appointment ->
            resolveAppointment(appointment)?.let {
                reportAppointmentId = it.id
                vm.changeAppointment(it, "FINISH")
            }
        },
        onRegisterMaintenance = { appointment -> reportAppointmentId = resolveAppointment(appointment)?.id },
        requestedCalendarDay = requestedCalendarDay,
        timeZone = onlineWorkshopTimeZone,
        onOpenGarage = onOpenGarage,
        handleSystemBack = false,
        onCalendarDayHandled = onCalendarDayHandled
    )

    if (reportAppointment != null) {
        key(reportAppointment.id) {
            OnlineMaintenanceReportDialog(
                vehicleLabel = "${reportAppointment.vehicleBrand} ${reportAppointment.vehicleModel} · ${reportAppointment.vehicleYear}",
                initialServiceType = reportAppointment.serviceType,
                inventoryProducts = state.products,
                saving = state.busy,
                message = state.message?.takeIf { it.isError }?.text,
                onDismiss = { reportAppointmentId = null },
                onSave = { _, summary, mileageKm, nextOilChangeKm, nextTimingBeltChangeKm, billing ->
                    vm.clearMessage()
                    vm.recordMaintenance(reportAppointment.id, summary, mileageKm, nextOilChangeKm, nextTimingBeltChangeKm, billing) {
                        reportAppointmentId = null
                    }
                }
            )
        }
    }
}

private fun OnlineAppointment.toAppointment() = Appointment(
    id = id,
    clientAuthId = clientId.toString(),
    clientName = clientName,
    clientUsername = "",
    clientPhone = null,
    vehicleBrand = vehicleBrand,
    vehicleModel = vehicleModel,
    vehicleYear = vehicleYear,
    vehiclePlate = vehiclePlate,
    scheduledAtMillis = scheduledAtMillis,
    description = serviceType,
    status = status,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = finishedAtMillis ?: updatedAtMillis
)
