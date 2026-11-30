package com.example.edmotor.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.edmotor.data.local.AppointmentWorkEntity
import com.example.edmotor.data.local.AppointmentWorkWithMaintenance
import com.example.edmotor.data.local.MaintenanceRecordEntity
import com.example.edmotor.data.local.MaintenancePartEntity
import com.example.edmotor.data.local.MaintenanceWithParts
import com.example.edmotor.model.Appointment
import com.example.edmotor.model.AppointmentStatus
import com.example.edmotor.model.AppointmentSyncState
import com.example.edmotor.model.Vehicle
import com.example.edmotor.ui.components.EdMotorBottomSheet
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
    val profile by vm.accountProfile.collectAsStateWithLifecycle()
    var phoneDraft by rememberSaveable(user.id) { mutableStateOf<String?>(null) }
    var alternateDraft by rememberSaveable(user.id) { mutableStateOf<String?>(null) }
    val phone = phoneDraft ?: profile.data?.phone.orEmpty()
    val alternate = alternateDraft ?: profile.data?.alternatePhone.orEmpty()
    val contactPhone = normalizeContactPhone(phone)
    val alternateContactPhone = normalizeContactPhone(alternate)
    val phoneError = CONTACT_PHONE_HINT.takeIf { phone.isNotBlank() && contactPhone == null }
    val alternateError = when {
        alternate.isNotBlank() && alternateContactPhone == null -> CONTACT_PHONE_HINT
        contactPhone != null && alternateContactPhone != null &&
            contactPhoneInInternationalFormat(contactPhone) == contactPhoneInInternationalFormat(alternateContactPhone) ->
            "Usa un número distinto al principal."
        else -> null
    }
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
    var contactAppointmentId by rememberSaveable(user.id) { mutableStateOf<Long?>(null) }
    val contactAppointment = contactAppointmentId?.let(appointmentsById::get)?.takeIf { isWorkshop }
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
            vehiclesByKey[vehicle.id]?.let {
                vm.createAppointment(it.id, time, service, contactPhone, alternateContactPhone) {
                    phoneDraft = null
                    alternateDraft = null
                }
            }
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
        bookingContactFields = if (isWorkshop) null else ({
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Contacto para esta cita", style = MaterialTheme.typography.titleSmall)
                Text(
                    "El taller podrá usar estos números para coordinar la cita y la entrega de tu vehículo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppointmentPhoneField(
                    label = "Teléfono principal (opcional)",
                    value = phone,
                    onValueChange = { phoneDraft = it },
                    error = phoneError,
                    enabled = !state.busy
                )
                AppointmentPhoneField(
                    label = "Teléfono alternativo (opcional)",
                    value = alternate,
                    onValueChange = { alternateDraft = it },
                    error = alternateError,
                    enabled = !state.busy
                )
            }
        }),
        bookingContactValid = phoneError == null && alternateError == null,
        onOpenCustomerContact = if (isWorkshop) ({ appointment ->
            contactAppointmentId = resolveAppointment(appointment)?.id
        }) else null,
        onCalendarDayHandled = onCalendarDayHandled
    )

    if (contactAppointment != null) {
        key(contactAppointment.id) {
            AppointmentCustomerContact(contactAppointment, onClose = { contactAppointmentId = null })
        }
    }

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

private const val CONTACT_PHONE_HINT = "Escribe un celular colombiano de 10 dígitos o un número internacional con +."

@Composable
private fun AppointmentPhoneField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    enabled: Boolean
) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 40) onValueChange(it) },
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        isError = error != null,
        supportingText = if (error != null) ({ Text(error) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun AppointmentCustomerContact(appointment: OnlineAppointment, onClose: () -> Unit) {
    val context = LocalContext.current
    var launchError by remember { mutableStateOf<String?>(null) }
    val phones = listOfNotNull(
        appointment.contactPhone?.let { "Teléfono principal" to it },
        appointment.alternateContactPhone?.let { "Teléfono alternativo" to it }
    )

    fun contact(number: String, viaWhatsApp: Boolean) {
        launchError = if (openAppointmentContact(context, number, viaWhatsApp)) {
            null
        } else if (viaWhatsApp) {
            "No se pudo abrir WhatsApp para este número."
        } else {
            "No se pudo abrir la aplicación Teléfono."
        }
    }

    EdMotorBottomSheet(
        title = { Text("Contacto del cliente") },
        icon = { Icon(Icons.Outlined.Phone, contentDescription = null, modifier = Modifier.size(22.dp)) },
        onDismissRequest = onClose,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(appointment.clientName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text("${appointment.vehicleBrand} ${appointment.vehicleModel} · ${appointment.vehiclePlate}")
                }
                if (phones.isEmpty()) {
                    Text("El cliente no dejó un teléfono para esta cita.")
                }
                phones.forEach { (label, number) ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(label, style = MaterialTheme.typography.labelLarge)
                            Text(number, style = MaterialTheme.typography.titleMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { contact(number, viaWhatsApp = true) }) {
                                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text("Mandar mensaje de WhatsApp", modifier = Modifier.padding(start = 6.dp))
                                }
                                TextButton(onClick = { contact(number, viaWhatsApp = false) }) {
                                    Icon(Icons.Outlined.Phone, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text("Llamar", modifier = Modifier.padding(start = 6.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
        errorMessage = launchError
    )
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
