package com.example.edmotor.online

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.edmotor.model.AppointmentStatus
import com.example.edmotor.model.OrderStatus
import com.example.edmotor.ui.components.EdMotorBottomSheet
import com.example.edmotor.ui.screens.GarageEmptyState
import com.example.edmotor.ui.screens.GarageHeader
import com.example.edmotor.ui.screens.GarageIconTile
import com.example.edmotor.ui.screens.formatAppointmentDateTime
import java.util.Calendar
import java.util.Locale
import java.util.UUID

@Composable
internal fun OnlineGarageScreen(
    vm: OnlineViewModel,
    state: OnlineState,
    mileageRequest: String?,
    onMileageRequestHandled: () -> Unit,
    onOpenAppointment: (OnlineAppointment) -> Unit,
    onOpenOrders: () -> Unit,
    cartCount: Long = 0,
    onOpenCart: () -> Unit = {},
    onScheduleAppointment: () -> Unit = {}
) {
    val user = state.user ?: return
    val isWorkshop = user.role == "WORKSHOP"
    val colors = MaterialTheme.colorScheme
    val vehiclesSync = state.syncStatus(OnlineResource.VEHICLES)
    val preventiveChanges = remember(state.maintenance, state.appointments, state.maintenanceBaselines) {
        latestPreventiveChanges(state.maintenance, state.appointments, state.maintenanceBaselines)
    }
    val visibleVehicles = remember(state.vehicles, user.id, isWorkshop) {
        state.vehicles.filter { isWorkshop || it.clientId == user.id }
            .sortedWith(compareBy({ it.brand.lowercase(Locale.ROOT) }, { it.model.lowercase(Locale.ROOT) }, { it.id }))
    }
    val clientsAndVehicles = remember(visibleVehicles, isWorkshop) {
        if (isWorkshop) visibleVehicles.groupBy { it.clientId }.values
            .sortedBy { it.first().clientName.lowercase(Locale.ROOT) }
        else emptyList()
    }
    var showVehicleForm by rememberSaveable(user.id) { mutableStateOf(false) }
    var submittedVehicle by rememberSaveable(user.id) { mutableStateOf(false) }
    var historyVehicleId by rememberSaveable(user.id) { mutableStateOf<Long?>(null) }
    var confirmVehicleId by rememberSaveable(user.id) { mutableStateOf<Long?>(null) }
    var directVehicleId by rememberSaveable(user.id) { mutableStateOf<Long?>(null) }
    var directRequestId by rememberSaveable(user.id) { mutableStateOf<String?>(null) }
    var deletingVehicleId by rememberSaveable(user.id) { mutableStateOf<Long?>(null) }
    val historyVehicle = visibleVehicles.firstOrNull { it.id == historyVehicleId }
    val directVehicle = visibleVehicles.firstOrNull { isWorkshop && it.id == directVehicleId }
    val directResult = state.directMaintenanceResult?.takeIf { it.requestId == directRequestId }
    val confirmVehicle = visibleVehicles.firstOrNull { !isWorkshop && it.id == confirmVehicleId }
    val confirmationResult = state.odometerResult?.takeIf { it.vehicleId == confirmVehicleId }

    LaunchedEffect(mileageRequest, vehiclesSync.loaded, isWorkshop, user.id, visibleVehicles) {
        if (mileageRequest != null && (isWorkshop || vehiclesSync.loaded)) {
            val profile = vm.onlineProfileScope(user.id)
            confirmVehicleId = visibleVehicles.firstOrNull { !isWorkshop && it.mileageKey(profile) == mileageRequest }?.id
            confirmVehicleId?.let(vm::clearOdometerResult)
            onMileageRequestHandled()
        }
    }
    LaunchedEffect(confirmationResult) {
        if (confirmationResult != null && confirmationResult.error == null) {
            vm.clearOdometerResult(confirmationResult.vehicleId)
            confirmVehicleId = null
        }
    }

    fun finishDirectMaintenance() {
        directRequestId?.let(vm::clearDirectMaintenanceResult)
        directRequestId = null
        directVehicleId = null
    }

    LaunchedEffect(directResult) {
        if (directVehicle != null && directResult != null && directResult.error == null) {
            historyVehicleId = directVehicle.id
            finishDirectMaintenance()
        }
    }

    val context = LocalContext.current
    val noticePreferences = remember(context) {
        context.getSharedPreferences("online_appointment_notices", Context.MODE_PRIVATE)
    }
    val noticeKey = "pickup_${user.id}_${user.username}"
    var acknowledgedAt by remember(noticeKey) { mutableLongStateOf(noticePreferences.getLong(noticeKey, 0L)) }
    val pickup = remember(state.appointments, user.id, isWorkshop, acknowledgedAt) {
        if (isWorkshop) null else state.appointments
            .filter {
                it.clientId == user.id && it.status == AppointmentStatus.COMPLETED &&
                    (it.finishedAtMillis ?: 0L) > acknowledgedAt
            }
            .maxByOrNull { it.finishedAtMillis ?: 0L }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 1040.dp).fillMaxSize()) {
            if (isWorkshop) {
                OwnerWorkshopHeader(
                    title = "Taller ${user.displayName}".trim(),
                    subtitle = "Clientes, vehículos y mantenimientos en un solo lugar",
                    stats = listOf(
                        clientsAndVehicles.size.toString() to (if (clientsAndVehicles.size == 1) "Cliente" else "Clientes"),
                        visibleVehicles.size.toString() to (if (visibleVehicles.size == 1) "Vehículo" else "Vehículos"),
                        state.maintenance.size.toString() to (if (state.maintenance.size == 1) "Servicio" else "Servicios")
                    ),
                    icon = Icons.Outlined.Build
                )
            } else {
                GarageHeader(
                    profileName = user.displayName,
                    onLogout = { vm.logout() },
                    title = "Mi garaje"
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 280.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
                modifier = Modifier.weight(1f).fillMaxWidth().fadingScrollEdges(top = 14.dp, bottom = 20.dp),
                // Espacio extra abajo para que el botón "+" no tape el último vehículo.
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (vehiclesSync.waitingForFirstData) {
                    item(key = "loading", span = { GridItemSpan(maxLineSpan) }) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                }
                val message = state.message
                if (message != null) {
                    item(key = "message", span = { GridItemSpan(maxLineSpan) }) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (message.isError) colors.errorContainer else colors.primaryContainer,
                            contentColor = if (message.isError) colors.onErrorContainer else colors.onPrimaryContainer
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(message.text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = vm::clearMessage) { Text("Cerrar") }
                            }
                        }
                    }
                }
                if (pickup != null) {
                    item(key = "pickup", span = { GridItemSpan(maxLineSpan) }) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            color = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(24.dp))
                                    Text(
                                        "Listo para recoger",
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    "${pickup.vehicleBrand} ${pickup.vehicleModel} · ${pickup.vehicleYear}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                pickup.finishedAtMillis?.let {
                                    Text(
                                        "Terminada el ${formatAppointmentDateTime(it, onlineWorkshopTimeZone)}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onOpenAppointment(pickup) }) { Text("Ver cita") }
                                    TextButton(onClick = {
                                        val seenAt = pickup.finishedAtMillis ?: return@TextButton
                                        acknowledgedAt = seenAt
                                        noticePreferences.edit().putLong(noticeKey, seenAt).apply()
                                    }) { Text("Entendido") }
                                }
                            }
                        }
                    }
                }
                item(key = "heading", span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (isWorkshop) "Clientes y vehículos" else "Mis vehículos",
                            modifier = Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (!isWorkshop && visibleVehicles.isNotEmpty()) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = colors.surfaceContainerHigh,
                                contentColor = colors.onSurfaceVariant
                            ) {
                                Text(
                                    if (visibleVehicles.size == 1) "1 vehículo" else "${visibleVehicles.size} vehículos",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
                if (visibleVehicles.isEmpty() && vehiclesSync.loaded) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        GarageEmptyState(
                            Icons.Outlined.DirectionsCar,
                            if (isWorkshop) "Aún no hay vehículos de clientes" else "Tu garaje está vacío",
                            if (isWorkshop) "Los vehículos aparecen cuando un cliente los registra."
                            else "Registra tu vehículo para solicitar citas y consultar su historial.",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else if (isWorkshop) {
                    clientsAndVehicles.forEach { vehicles ->
                        val clientVehicle = vehicles.first()
                        item(key = "client_${clientVehicle.clientId}", span = { GridItemSpan(maxLineSpan) }) {
                            OwnerClientHeader(clientVehicle.clientName.ifBlank { "Cliente" }, vehicles.size)
                        }
                        items(vehicles, key = { it.id }) { vehicle ->
                            OnlineVehicleCard(
                                vehicle,
                                onOpenHistory = { historyVehicleId = vehicle.id },
                                registerEnabled = !state.busy,
                                onRegisterMaintenance = {
                                    directVehicleId = vehicle.id
                                    directRequestId = UUID.randomUUID().toString()
                                }
                            ) {
                                OnlineGarageMileage(vm, state, vehicle, preventiveChanges[vehicle.id].orEmpty(), canEdit = false)
                            }
                        }
                    }
                } else {
                    items(visibleVehicles, key = { it.id }) { vehicle ->
                        OnlineVehicleCard(
                            vehicle,
                            onOpenHistory = { historyVehicleId = vehicle.id },
                            onDelete = { deletingVehicleId = vehicle.id }
                        ) {
                            OnlineGarageMileage(vm, state, vehicle, preventiveChanges[vehicle.id].orEmpty(), canEdit = true)
                        }
                    }
                }
            }
        }
        if (isWorkshop) {
            val pendingOrders = state.orders.count { it.status == OrderStatus.PENDING }.toLong()
            val pendingAppointments = state.appointments.count { it.status == AppointmentStatus.PENDING }.toLong()
            GarageSpeedDial(
                actions = listOf(
                    GarageDialAction("Actualizar", Icons.Outlined.Refresh, enabled = !state.busy) { vm.refresh() },
                    GarageDialAction("Ver pedidos", Icons.Outlined.ShoppingBag, badge = pendingOrders, onClick = onOpenOrders),
                    GarageDialAction(
                        "Ver citas",
                        Icons.Outlined.EventAvailable,
                        badge = pendingAppointments,
                        highlighted = true,
                        onClick = onScheduleAppointment
                    )
                )
            )
        } else {
            GarageSpeedDial(
                actions = buildList {
                    add(GarageDialAction("Actualizar", Icons.Outlined.Refresh, enabled = !state.busy) { vm.refresh() })
                    if (cartCount > 0) {
                        add(GarageDialAction("Ver carrito", Icons.Outlined.ShoppingCart, badge = cartCount, onClick = onOpenCart))
                    }
                    add(GarageDialAction("Mis compras", Icons.Outlined.ShoppingBag, onClick = onOpenOrders))
                    add(GarageDialAction("Agendar cita", Icons.Outlined.EventAvailable, onClick = onScheduleAppointment))
                    add(
                        GarageDialAction(
                            "Registrar vehículo",
                            Icons.Outlined.DirectionsCar,
                            highlighted = true,
                            enabled = !state.busy
                        ) {
                            submittedVehicle = false
                            showVehicleForm = true
                        }
                    )
                }
            )
        }
    }

    if (!isWorkshop && showVehicleForm) {
        AddOnlineVehicleDialog(
            submitting = state.busy,
            message = state.message?.takeIf { submittedVehicle && it.isError }?.text,
            findModels = vm::findVehicleModels,
            onDismiss = { showVehicleForm = false },
            onAdd = { brand, model, year, plate ->
                vm.clearMessage()
                submittedVehicle = true
                vm.createVehicle(brand, model, year, plate) {
                    submittedVehicle = false
                    showVehicleForm = false
                }
            }
        )
    }
    val requestId = directRequestId
    if (directVehicle != null && requestId != null) {
        key(requestId) {
            OnlineMaintenanceReportDialog(
                vehicleLabel = listOf(
                    "${directVehicle.brand} ${directVehicle.model}", directVehicle.year.toString(), directVehicle.plate
                ).filter(String::isNotBlank).joinToString(" · "),
                initialServiceType = null,
                inventoryProducts = state.products,
                saving = state.busy,
                message = directResult?.error,
                onDismiss = ::finishDirectMaintenance,
                onSave = { serviceType, summary, mileageKm, nextOilChangeKm, nextTimingBeltChangeKm, billing ->
                    vm.recordDirectMaintenance(
                        directVehicle.id,
                        OnlineDirectMaintenanceWrite(
                            requestId, serviceType, summary.trim(), mileageKm, nextOilChangeKm, nextTimingBeltChangeKm,
                            billing.laborCostCop, billing.deductInventory, billing.partsForApi()
                        )
                    )
                }
            )
        }
    }
    val deletingVehicle = visibleVehicles.firstOrNull { it.id == deletingVehicleId }
    val rejectHaptic = rememberRejectHaptic()
    if (deletingVehicle != null) {
        EdMotorBottomSheet(
            onDismissRequest = { deletingVehicleId = null },
            title = { Text("Eliminar vehículo") },
            text = {
                Text(
                    "Se quitará ${deletingVehicle.brand} ${deletingVehicle.model} de tu garaje. " +
                        "Solo puedes eliminar vehículos que no tengan citas ni mantenimientos registrados."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingVehicleId = null
                        rejectHaptic()
                        vm.deleteVehicle(deletingVehicle.id)
                    },
                    enabled = !state.busy
                ) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { deletingVehicleId = null }) { Text("Conservar") } }
        )
    }
    if (historyVehicle != null) {
        val reports = state.maintenance.filter { it.vehicleId == historyVehicle.id }
            .sortedByDescending { it.performedAtMillis ?: it.createdAtMillis }
        VehicleHistoryDialog(historyVehicle, reports, onDismiss = { historyVehicleId = null })
    }
    if (confirmVehicle != null) {
        OnlineMileageConfirmationSheet(
            vehicleLabel = "${confirmVehicle.brand} ${confirmVehicle.model}",
            confirmedMileageKm = confirmVehicle.odometerKm,
            estimatedMileageKm = null,
            busy = state.busy,
            errorMessage = confirmationResult?.error,
            onConfirm = { vm.confirmOdometer(confirmVehicle.id, it) },
            onDismiss = {
                vm.clearOdometerResult(confirmVehicle.id)
                confirmVehicleId = null
            }
        )
    }
}

@Composable
private fun OnlineVehicleCard(
    vehicle: OnlineVehicle,
    onOpenHistory: () -> Unit,
    registerEnabled: Boolean = true,
    onRegisterMaintenance: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    mileage: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, colors.outlineVariant),
        color = colors.surface
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                GarageIconTile(Icons.Outlined.DirectionsCar)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "${vehicle.brand} ${vehicle.model}",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        listOf(vehicle.year.toString(), vehicle.plate).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
                if (onDelete != null) {
                    // Las acciones poco frecuentes o destructivas van en el menú de tres puntos.
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                Icons.Outlined.MoreVert,
                                contentDescription = "Más opciones de ${vehicle.brand} ${vehicle.model}"
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            shape = MaterialTheme.shapes.large,
                            containerColor = colors.surfaceContainerHigh
                        ) {
                            DropdownMenuItem(
                                text = { Text("Ver historial de mantenimiento") },
                                leadingIcon = { Icon(Icons.Outlined.History, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onOpenHistory()
                                }
                            )
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
                            DropdownMenuItem(
                                text = { Text("Eliminar vehículo", color = colors.error) },
                                leadingIcon = {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = colors.error)
                                },
                                onClick = {
                                    menuOpen = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onRegisterMaintenance != null) {
                    GarageActionButton(
                        text = "Registrar mantenimiento",
                        icon = Icons.Outlined.Build,
                        onClick = onRegisterMaintenance,
                        enabled = registerEnabled,
                        style = GarageButtonStyle.PRIMARY
                    )
                }
                GarageActionButton(
                    text = "Abrir historial de mantenimiento",
                    icon = Icons.Outlined.History,
                    onClick = onOpenHistory
                )
            }
            mileage()
        }
    }
}

@Composable
private fun AddOnlineVehicleDialog(
    submitting: Boolean,
    message: String?,
    findModels: suspend (String, Int) -> List<VehicleModelSuggestion>,
    onDismiss: () -> Unit,
    onAdd: (String, String, Int, String) -> Unit
) {
    var brand by rememberSaveable { mutableStateOf("") }
    var model by rememberSaveable { mutableStateOf("") }
    var year by rememberSaveable { mutableStateOf("") }
    var plate by rememberSaveable { mutableStateOf("") }
    var showModelLookup by rememberSaveable { mutableStateOf(false) }
    var sheetInstance by remember { mutableIntStateOf(0) }
    val maxYear = remember { Calendar.getInstance(onlineWorkshopTimeZone).get(Calendar.YEAR) + 1 }
    val vehicleYear = year.toIntOrNull()?.takeIf { it in 1886..maxYear }
    val lookupYear = vehicleYear?.takeIf { it >= 1996 }
    val searchYear = lookupYear?.takeIf { showModelLookup && brand.isNotBlank() }

    key(sheetInstance) {
        EdMotorBottomSheet(
            onDismissRequest = {
                if (searchYear != null) {
                    showModelLookup = false
                    // The modal has already slid away. Reopen the parent form with its saved fields.
                    sheetInstance++
                } else if (!submitting) {
                    onDismiss()
                }
            },
            dismissEnabled = searchYear != null || !submitting,
            scrollBody = searchYear == null,
            errorMessage = message.takeIf { searchYear == null },
            title = { Text(if (searchYear == null) "Registrar mi vehículo" else "Modelos de vehículo") },
            text = {
                if (searchYear != null) {
                    VehicleModelLookupContent(brand.trim(), searchYear, findModels, onSelect = { suggestion ->
                        brand = suggestion.make
                        model = suggestion.model
                        showModelLookup = false
                    })
                } else {
                    val focus = LocalFocusManager.current
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(brand, { brand = it.take(80) }, label = { Text("Marca") }, singleLine = true, enabled = !submitting)
                        OutlinedTextField(
                            year,
                            { year = it.filter { char -> char in '0'..'9' }.take(4) },
                            label = { Text("Año") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            isError = year.length == 4 && vehicleYear == null,
                            enabled = !submitting
                        )
                        OutlinedButton(
                            onClick = {
                                focus.clearFocus()
                                showModelLookup = true
                            },
                            enabled = !submitting && brand.isNotBlank() && lookupYear != null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Buscar modelos", modifier = Modifier.padding(start = 8.dp))
                        }
                        Text(
                            if (vehicleYear != null && lookupYear == null) {
                                "Para vehículos anteriores a 1996, escribe el modelo."
                            } else {
                                "Consulta NHTSA vPIC por marca y año o escribe el modelo."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(model, { model = it.take(80) }, label = { Text("Modelo") }, singleLine = true, enabled = !submitting)
                        OutlinedTextField(plate, { plate = it.take(20) }, label = { Text("Placa (opcional)") }, singleLine = true, enabled = !submitting)
                    }
                }
            },
            confirmButton = {
                if (searchYear != null) {
                    TextButton(onClick = { showModelLookup = false }) { Text("Volver al formulario") }
                } else {
                    Button(
                        onClick = { vehicleYear?.let { onAdd(brand.trim(), model.trim(), it, plate.trim().uppercase(Locale.ROOT)) } },
                        enabled = !submitting && brand.isNotBlank() && model.isNotBlank() && vehicleYear != null
                    ) { Text(if (submitting) "Guardando vehículo" else "Registrar vehículo") }
                }
            },
            dismissButton = {
                if (searchYear == null) {
                    TextButton(onClick = onDismiss, enabled = !submitting) { Text("Cerrar") }
                }
            }
        )
    }
}

@Composable
private fun VehicleHistoryDialog(
    vehicle: OnlineVehicle,
    reports: List<OnlineMaintenance>,
    onDismiss: () -> Unit
) {
    EdMotorBottomSheet(
        onDismissRequest = onDismiss,
        title = { Text("Historial de mantenimiento") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${vehicle.brand} ${vehicle.model} · ${vehicle.year}", fontWeight = FontWeight.Bold)
                if (reports.isEmpty()) {
                    Text("Aún no hay informes de mantenimiento.")
                } else {
                    reports.forEach { report ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    formatAppointmentDateTime(report.performedAtMillis ?: report.createdAtMillis, onlineWorkshopTimeZone),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                if (report.appointmentId == null) {
                                    Text("Visita directa", style = MaterialTheme.typography.labelMedium)
                                }
                                report.serviceType?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                Text(report.summary, style = MaterialTheme.typography.bodyMedium)
                                report.mileageKm?.let { Text("Kilometraje del servicio: $it km", style = MaterialTheme.typography.bodySmall) }
                                report.nextOilChangeKm?.let {
                                    Text("Próximo cambio de aceite: $it km", style = MaterialTheme.typography.bodySmall)
                                }
                                report.nextTimingBeltChangeKm?.let {
                                    Text("Próximo cambio de correa: $it km", style = MaterialTheme.typography.bodySmall)
                                }
                                val parts = report.parts.orEmpty()
                                if (parts.isNotEmpty() || report.laborCostCop > 0L) {
                                    HorizontalDivider()
                                    Text("Mano de obra · ${onlinePrice(report.laborCostCop)}")
                                    parts.forEach { part ->
                                        Text(
                                            "${part.quantity} × ${part.name} · ${onlinePrice(part.unitPriceCop)} por unidad",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    if (parts.isNotEmpty()) {
                                        Text("Repuestos · ${onlinePrice(report.partsCostCop)}", style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            if (report.deductInventory) "Existencias actualizadas" else "Existencias sin cambios",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                    Text("Total · ${onlinePrice(report.totalCostCop)}", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}
