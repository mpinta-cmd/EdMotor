package com.example.edmotor.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.edmotor.model.AppointmentServiceType
import com.example.edmotor.ui.components.EdMotorBottomSheet

@Composable
internal fun OnlineMaintenanceReportDialog(
    vehicleLabel: String,
    initialServiceType: String?,
    saving: Boolean,
    message: String?,
    inventoryProducts: List<OnlineProduct>,
    onDismiss: () -> Unit,
    onSave: (
        serviceType: String,
        summary: String,
        mileageKm: Int?,
        nextOilChangeKm: Int?,
        nextTimingBeltChangeKm: Int?,
        billing: OnlineMaintenanceBillingDraft
    ) -> Unit
) {
    val isWalkIn = initialServiceType == null
    var serviceType by rememberSaveable(initialServiceType) {
        mutableStateOf(initialServiceType ?: "Mantenimiento preventivo")
    }
    var summary by rememberSaveable { mutableStateOf("") }
    var mileage by rememberSaveable { mutableStateOf("") }
    var oilChange by rememberSaveable(initialServiceType) {
        mutableStateOf(initialServiceType == AppointmentServiceType.OIL_CHANGE)
    }
    var timingBeltChange by rememberSaveable(initialServiceType) {
        mutableStateOf(initialServiceType == AppointmentServiceType.TIMING_BELT_CHANGE)
    }
    var nextOil by rememberSaveable { mutableStateOf("") }
    var nextTimingBelt by rememberSaveable { mutableStateOf("") }
    var billingForm by rememberSaveable { mutableStateOf(OnlineMaintenanceBillingForm()) }

    val needsOilPlan = isWalkIn && serviceType == AppointmentServiceType.OIL_CHANGE
    val needsTimingBeltPlan = isWalkIn && serviceType == AppointmentServiceType.TIMING_BELT_CHANGE
    val tracksOil = needsOilPlan || oilChange
    val tracksTimingBelt = needsTimingBeltPlan || timingBeltChange
    val kilometers = mileage.toIntOrNull()
    val nextOilKm = nextOil.toIntOrNull().takeIf { tracksOil }
    val nextTimingBeltKm = nextTimingBelt.toIntOrNull().takeIf { tracksTimingBelt }
    val oilValid = !tracksOil || (kilometers != null && nextOilKm != null && nextOilKm > kilometers)
    val beltValid = !tracksTimingBelt || (kilometers != null && nextTimingBeltKm != null && nextTimingBeltKm > kilometers)
    val inventory = remember(inventoryProducts) { inventoryProducts.filter { it.id > 0 }.associateBy { it.id } }
    val billing = billingForm.toDraft()
    val totals = billing?.totals()
    val hasInventoryParts = billingForm.parts.any { it.productId != null }
    val stockValid = (!billingForm.deductInventory || hasInventoryParts) && billingForm.parts.none { part ->
        part.inventoryError(part.productId?.let(inventory::get), billingForm.deductInventory) != null
    }

    EdMotorBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        dismissEnabled = !saving,
        errorMessage = message,
        title = { Text("Registrar mantenimiento") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(vehicleLabel)
                if (isWalkIn) {
                    MaintenanceServicePicker(serviceType, enabled = !saving, onSelect = { serviceType = it })
                }
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it.take(4_000) },
                    label = { Text("Informe del trabajo") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving,
                    minLines = 3
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = tracksOil,
                        onClick = { oilChange = !oilChange },
                        label = { Text("Cambio de aceite") },
                        enabled = !saving && !needsOilPlan
                    )
                    FilterChip(
                        selected = tracksTimingBelt,
                        onClick = { timingBeltChange = !timingBeltChange },
                        label = { Text("Correa de distribución") },
                        enabled = !saving && !needsTimingBeltPlan
                    )
                }
                MaintenanceMileageField(
                    value = mileage,
                    onValueChange = { mileage = it },
                    label = if (tracksOil || tracksTimingBelt) "Kilometraje actual" else "Kilometraje (opcional)",
                    enabled = !saving,
                    invalid = mileage.isNotBlank() && kilometers == null
                )
                if (tracksOil) {
                    MaintenanceMileageField(
                        value = nextOil,
                        onValueChange = { nextOil = it },
                        label = "Próximo cambio de aceite (km)",
                        enabled = !saving,
                        invalid = nextOil.isNotBlank() && !oilValid,
                        requirement = "Debe ser mayor que el kilometraje actual."
                    )
                }
                if (tracksTimingBelt) {
                    MaintenanceMileageField(
                        value = nextTimingBelt,
                        onValueChange = { nextTimingBelt = it },
                        label = "Próximo cambio de correa (km)",
                        enabled = !saving,
                        invalid = nextTimingBelt.isNotBlank() && !beltValid,
                        requirement = "Debe ser mayor que el kilometraje actual."
                    )
                }
                OnlineMaintenanceBillingFields(
                    form = billingForm,
                    catalog = inventory,
                    totals = totals,
                    totalOverflow = billing != null && totals == null,
                    enabled = !saving,
                    onChange = { billingForm = it }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    billing?.let { onSave(serviceType, summary.trim(), kilometers, nextOilKm, nextTimingBeltKm, it) }
                },
                enabled = !saving && summary.isNotBlank() && (mileage.isBlank() || kilometers != null) &&
                    oilValid && beltValid && totals != null && stockValid
            ) { Text(if (saving) "Guardando informe" else "Guardar informe") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Cerrar") } }
    )
}

@Composable
private fun MaintenanceServicePicker(serviceType: String, enabled: Boolean, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text("Tipo de servicio", style = MaterialTheme.typography.labelMedium)
        Box(Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text(serviceType)
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
                AppointmentServiceType.options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            onSelect(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MaintenanceMileageField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    invalid: Boolean,
    requirement: String = "Ingresa un kilometraje válido."
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.filter { digit -> digit in '0'..'9' }.take(10)) },
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        isError = invalid,
        supportingText = if (invalid) { { Text(requirement) } } else null,
        enabled = enabled
    )
}
