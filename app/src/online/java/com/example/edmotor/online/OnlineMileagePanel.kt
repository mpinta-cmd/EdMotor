package com.example.edmotor.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.OilBarrel
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.edmotor.mileage.MileageNotice
import com.example.edmotor.mileage.PreventiveService
import com.example.edmotor.ui.components.EdMotorBottomSheet
import java.text.NumberFormat
import java.util.Locale

internal enum class OnlineMileageTrackingStatus { INACTIVE, TRACKING, PAUSED, OTHER_VEHICLE }

internal data class OnlineMileageReminder(
    val kind: PreventiveService,
    val lastMileageKm: Int?,
    val nextMileageKm: Int?,
    val notice: MileageNotice? = null,
    val remainingKm: Int? = null,
    val estimatedNotice: Boolean = false,
    val selfReported: Boolean = false
)

@Composable
internal fun OnlineMileageCard(
    confirmedMileageKm: Int?,
    estimatedMileageKm: Int?,
    tracking: OnlineMileageTrackingStatus,
    activeVehicleLabel: String?,
    reminders: List<OnlineMileageReminder>,
    canEdit: Boolean,
    isBusy: Boolean,
    notificationsEnabled: Boolean,
    onConfirmMileage: () -> Unit,
    onStartTracking: () -> Unit,
    onStopTracking: () -> Unit,
    onToggleNotifications: () -> Unit,
    onEditBaseline: (PreventiveService) -> Unit = {},
    gpsNote: String? = null,
    shouldShowReminders: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    var explainingGps by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider()
        Text(
            "Kilometraje y próximos cambios",
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall
        )
        if (explainingGps) {
            EdMotorBottomSheet(
                onDismissRequest = { explainingGps = false },
                title = { Text("Seguimiento GPS") },
                text = {
                    Text(
                        "EdMotor usa la ubicación del teléfono mientras conduces para estimar el kilometraje. " +
                            "Mientras esté activo, Android muestra una notificación fija y puede consumir más batería. " +
                            "Solo un vehículo puede tener el seguimiento activo a la vez, y puedes desactivarlo cuando quieras."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            explainingGps = false
                            onStartTracking()
                        },
                        enabled = !isBusy
                    ) { Text("Activar seguimiento") }
                },
                dismissButton = { TextButton(onClick = { explainingGps = false }) { Text("Ahora no") } }
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MileageReading("Odómetro confirmado", confirmedMileageKm, Modifier.weight(1f))
            if (canEdit) MileageReading("Estimación GPS", estimatedMileageKm, Modifier.weight(1f))
        }
        if (canEdit) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GarageActionButton(
                    text = "Confirmar kilometraje",
                    icon = Icons.Outlined.Speed,
                    onClick = onConfirmMileage,
                    enabled = !isBusy,
                    style = GarageButtonStyle.PRIMARY
                )
                when (tracking) {
                    OnlineMileageTrackingStatus.INACTIVE, OnlineMileageTrackingStatus.OTHER_VEHICLE -> GarageActionButton(
                        text = if (tracking == OnlineMileageTrackingStatus.OTHER_VEHICLE) "Usar GPS en este vehículo" else "Activar GPS automático",
                        icon = Icons.Outlined.MyLocation,
                        onClick = { explainingGps = true },
                        enabled = !isBusy && confirmedMileageKm != null
                    )
                    OnlineMileageTrackingStatus.TRACKING, OnlineMileageTrackingStatus.PAUSED -> GarageActionButton(
                        text = "Desactivar GPS automático",
                        icon = Icons.Outlined.LocationOff,
                        onClick = onStopTracking,
                        style = GarageButtonStyle.NEUTRAL
                    )
                }
            }
            val trackingHint = when (tracking) {
                OnlineMileageTrackingStatus.TRACKING -> "Seguimiento automático activo, incluso con la pantalla apagada."
                OnlineMileageTrackingStatus.PAUSED -> "Seguimiento pausado. Revisa la ubicación y el permiso de EdMotor."
                OnlineMileageTrackingStatus.OTHER_VEHICLE ->
                    activeVehicleLabel?.let { "Activar aquí moverá el seguimiento desde $it." } ?: "El GPS está asignado a otro vehículo."
                OnlineMileageTrackingStatus.INACTIVE ->
                    if (confirmedMileageKm == null) "Confirma el odómetro para activar el GPS."
                    else "Actívalo una vez para estimar los kilómetros de este vehículo, incluso con la pantalla apagada."
            }
            trackingHint?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (!gpsNote.isNullOrBlank()) {
                Text(gpsNote, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        if (shouldShowReminders || canEdit) {
            PreventiveService.entries.forEach { kind ->
                val reminder = reminders.firstOrNull { it.kind == kind }
                if (reminder != null) {
                    MileageReminderRow(reminder)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(kind.label, style = MaterialTheme.typography.labelLarge)
                        Text("Sin cambio registrado", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                if (canEdit) {
                    GarageActionButton(
                        text = when (kind) {
                            PreventiveService.OIL -> "Registrar último cambio de aceite"
                            PreventiveService.TIMING_BELT -> "Registrar último cambio de correa"
                        },
                        icon = when (kind) {
                            PreventiveService.OIL -> Icons.Outlined.OilBarrel
                            PreventiveService.TIMING_BELT -> Icons.Outlined.Settings
                        },
                        onClick = { onEditBaseline(kind) },
                        enabled = !isBusy
                    )
                }
            }
            if (canEdit && (notificationsEnabled || reminders.any { it.nextMileageKm != null })) {
                GarageActionButton(
                    text = if (notificationsEnabled) "Desactivar avisos del teléfono" else "Activar avisos del teléfono",
                    icon = if (notificationsEnabled) Icons.Outlined.NotificationsOff else Icons.Outlined.NotificationsActive,
                    onClick = onToggleNotifications,
                    style = if (notificationsEnabled) GarageButtonStyle.NEUTRAL else GarageButtonStyle.TONAL
                )
            }
        }
    }
}

@Composable
private fun MileageReading(label: String, mileageKm: Int?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier, shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            Text(mileageKm?.let(::formatMileage) ?: "Sin lectura", style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun MileageReminderRow(reminder: OnlineMileageReminder) {
    val colors = MaterialTheme.colorScheme
    val container = when (reminder.notice) {
        MileageNotice.DUE -> colors.errorContainer
        MileageNotice.PREPARE -> colors.tertiaryContainer
        else -> colors.surfaceContainerLow
    }
    val content = when (reminder.notice) {
        MileageNotice.DUE -> colors.onErrorContainer
        MileageNotice.PREPARE -> colors.onTertiaryContainer
        else -> colors.onSurface
    }
    Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = container, contentColor = content) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(reminder.kind.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (reminder.selfReported) Text("Registrado por ti", style = MaterialTheme.typography.labelSmall)
            Text(
                reminder.lastMileageKm?.let { "Último cambio a los ${formatMileage(it)}" }
                    ?: "Último cambio sin kilometraje registrado",
                style = MaterialTheme.typography.bodySmall
            )
            val nextMileageKm = reminder.nextMileageKm
            if (nextMileageKm == null) {
                Text("El taller aún no indicó el kilometraje del próximo cambio.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("Próximo cambio a los ${formatMileage(nextMileageKm)}", style = MaterialTheme.typography.bodySmall)
                reminderDescription(reminder)?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

private fun reminderDescription(reminder: OnlineMileageReminder): String? {
    val remaining = reminder.remainingKm?.let(::formatMileage)
    val distance = remaining?.let { if (reminder.estimatedNotice) "El GPS estima que faltan $it." else "Faltan $it." }
    return when (reminder.notice) {
        null -> "Confirma el odómetro para saber cuánto falta."
        MileageNotice.ON_TRACK -> distance
        MileageNotice.PREPARE -> listOfNotNull(
            "Prepara el próximo cambio.", distance, "Confirma el kilometraje del tablero.".takeIf { reminder.estimatedNotice }
        ).joinToString(" ")
        MileageNotice.DUE -> if (reminder.estimatedNotice) {
            "El GPS estima que alcanzaste el kilometraje del cambio. Confirma el odómetro."
        } else {
            "Alcanzaste el kilometraje del cambio."
        }
    }
}

@Composable
internal fun OnlineMileageConfirmationSheet(
    vehicleLabel: String,
    confirmedMileageKm: Int?,
    estimatedMileageKm: Int?,
    busy: Boolean,
    errorMessage: String?,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var mileage by rememberSaveable(vehicleLabel) { mutableStateOf(confirmedMileageKm?.toString().orEmpty()) }
    var lowerAcknowledged by rememberSaveable(vehicleLabel) { mutableStateOf(false) }
    val mileageKm = mileage.toIntOrNull()
    val lowerThanConfirmed = mileageKm != null && confirmedMileageKm != null && mileageKm < confirmedMileageKm
    val colors = MaterialTheme.colorScheme
    EdMotorBottomSheet(
        onDismissRequest = onDismiss,
        dismissEnabled = !busy,
        errorMessage = errorMessage,
        title = { Text("Confirmar kilometraje") },
        icon = { Icon(Icons.Outlined.Speed, contentDescription = null) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(vehicleLabel, style = MaterialTheme.typography.titleSmall)
                Text("Escribe el kilometraje que marca el tablero del vehículo.")
                if (estimatedMileageKm != null) {
                    Text("Estimación GPS: ${formatMileage(estimatedMileageKm)}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = mileage,
                    onValueChange = { input ->
                        mileage = input.filter { it in '0'..'9' }.take(10)
                        lowerAcknowledged = false
                    },
                    label = { Text("Kilometraje actual") },
                    suffix = { Text("km") },
                    supportingText = if (mileage.isNotEmpty() && mileageKm == null) {
                        { Text("Escribe un kilometraje válido.") }
                    } else null,
                    isError = mileage.isNotEmpty() && mileageKm == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = !busy,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (lowerThanConfirmed) {
                    Text(
                        "El kilometraje es menor al último confirmado (${formatMileage(confirmedMileageKm!!)}). " +
                            "Confirma solo si el tablero marca esa cifra.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (mileageKm == null) return@Button
                    if (lowerThanConfirmed && !lowerAcknowledged) lowerAcknowledged = true else onConfirm(mileageKm)
                },
                enabled = mileageKm != null && !busy
            ) {
                Text(
                    when {
                        busy -> "Guardando…"
                        lowerThanConfirmed && !lowerAcknowledged -> "Revisar"
                        lowerThanConfirmed -> "Sí, confirmar"
                        else -> "Confirmar"
                    }
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") } }
    )
}

@Composable
internal fun OnlineMileageBaselineSheet(
    service: PreventiveService,
    baseline: OnlineVehicleBaseline?,
    confirmedMileageKm: Int?,
    busy: Boolean,
    errorMessage: String?,
    onSave: (OnlineBaselineWrite) -> Unit,
    onDismiss: () -> Unit
) {
    var previous by rememberSaveable(service) { mutableStateOf(baseline?.lastMileageKm?.toString().orEmpty()) }
    var current by rememberSaveable(service) { mutableStateOf(confirmedMileageKm?.toString().orEmpty()) }
    var next by rememberSaveable(service) { mutableStateOf(baseline?.nextMileageKm?.toString().orEmpty()) }
    val previousKm = previous.toIntOrNull()
    val currentKm = current.toIntOrNull()
    val nextKm = next.toIntOrNull()
    val currentError = previousKm != null && currentKm != null && currentKm < previousKm
    val nextError = previousKm != null && nextKm != null && nextKm <= previousKm
    EdMotorBottomSheet(
        onDismissRequest = onDismiss,
        dismissEnabled = !busy,
        errorMessage = errorMessage,
        title = { Text(service.label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Usa el kilometraje del tablero y el próximo cambio recomendado para tu vehículo.")
                BaselineMileageField("Kilometraje del último cambio", previous, { previous = it }, busy)
                BaselineMileageField("Kilometraje actual", current, { current = it }, busy,
                    "Debe ser igual o mayor al del último cambio.".takeIf { currentError })
                BaselineMileageField("Kilometraje del próximo cambio", next, { next = it }, busy,
                    "Debe quedar después del último cambio.".takeIf { nextError })
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (previousKm != null && currentKm != null && nextKm != null) {
                        onSave(OnlineBaselineWrite(currentKm, previousKm, nextKm))
                    }
                },
                enabled = !busy && previousKm != null && currentKm != null && nextKm != null && !currentError && !nextError
            ) { Text(if (busy) "Guardando…" else "Guardar cambio") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") } }
    )
}

@Composable
private fun BaselineMileageField(label: String, value: String, change: (String) -> Unit, busy: Boolean, error: String? = null) {
    val message = error ?: "Escribe un kilometraje válido.".takeIf { value.isNotEmpty() && value.toIntOrNull() == null }
    OutlinedTextField(
        value = value,
        onValueChange = { valueEntered -> change(valueEntered.filter { it in '0'..'9' }.take(10)) },
        label = { Text(label) },
        suffix = { Text("km") },
        supportingText = message?.let { { Text(it) } },
        isError = message != null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        enabled = !busy,
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

private fun formatMileage(kilometers: Int): String =
    "${NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CO")).format(kilometers)} km"
