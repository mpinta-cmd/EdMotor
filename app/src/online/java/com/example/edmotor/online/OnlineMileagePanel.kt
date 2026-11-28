package com.example.edmotor.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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

internal enum class OnlineMileageTrackingStatus { INACTIVE, TRACKING, OTHER_VEHICLE }

internal data class OnlineMileageReminder(
    val kind: PreventiveService,
    val lastMileageKm: Int?,
    val nextMileageKm: Int?,
    val notice: MileageNotice? = null,
    val remainingKm: Int? = null,
    val estimatedNotice: Boolean = false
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
    gpsNote: String? = null,
    shouldShowReminders: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider()
        Text(
            "Kilometraje y próximos cambios",
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MileageReading("Odómetro confirmado", confirmedMileageKm, Modifier.weight(1f))
            if (canEdit) MileageReading("Estimación GPS", estimatedMileageKm, Modifier.weight(1f))
        }
        if (canEdit) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onConfirmMileage, enabled = !isBusy) {
                    Text("Confirmar kilometraje")
                }
                when (tracking) {
                    OnlineMileageTrackingStatus.INACTIVE -> OutlinedButton(
                        onClick = onStartTracking,
                        enabled = !isBusy && confirmedMileageKm != null
                    ) { Text("Iniciar recorrido GPS") }
                    OnlineMileageTrackingStatus.TRACKING -> OutlinedButton(onClick = onStopTracking) {
                        Text("Detener recorrido GPS")
                    }
                    OnlineMileageTrackingStatus.OTHER_VEHICLE -> Unit
                }
            }
            val trackingHint = when (tracking) {
                OnlineMileageTrackingStatus.TRACKING -> "Recorrido GPS activo. Detén el recorrido al salir de este vehículo."
                OnlineMileageTrackingStatus.OTHER_VEHICLE ->
                    activeVehicleLabel?.let { "Hay un recorrido activo en $it." } ?: "Hay un recorrido activo en otro vehículo."
                OnlineMileageTrackingStatus.INACTIVE ->
                    "Confirma el odómetro antes de iniciar el GPS.".takeIf { confirmedMileageKm == null }
            }
            trackingHint?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (!gpsNote.isNullOrBlank()) {
                Text(gpsNote, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        if (shouldShowReminders) {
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
            }
            if (canEdit && (notificationsEnabled || reminders.any { it.nextMileageKm != null })) {
                TextButton(onClick = onToggleNotifications) {
                    Text(if (notificationsEnabled) "Desactivar avisos del teléfono" else "Activar avisos del teléfono")
                }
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
        MileageNotice.PREPARE -> listOfNotNull("Prepara el próximo cambio.", distance).joinToString(" ")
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
    val mileageKm = mileage.toIntOrNull()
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
                    onValueChange = { input -> mileage = input.filter { it in '0'..'9' }.take(10) },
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
            }
        },
        confirmButton = {
            Button(onClick = { mileageKm?.let(onConfirm) }, enabled = mileageKm != null && !busy) {
                Text(if (busy) "Guardando…" else "Confirmar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") } }
    )
}

private fun formatMileage(kilometers: Int): String =
    "${NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CO")).format(kilometers)} km"

private val PreventiveService.label: String
    get() = when (this) {
        PreventiveService.OIL -> "Cambio de aceite"
        PreventiveService.TIMING_BELT -> "Correa de distribución"
    }
