package com.example.edmotor.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.edmotor.ui.components.EdMotorBottomSheet

@Composable
internal fun OnlineCatalogRefinementFilters(
    vehicles: List<CatalogVehicle>,
    years: List<Int>,
    selectedVehicle: CatalogVehicle?,
    selectedYear: Int?,
    availableOnly: Boolean,
    onSelectVehicle: (CatalogVehicle?) -> Unit,
    onSelectYear: (Int?) -> Unit,
    onAvailableOnlyChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var showVehicleFilters by rememberSaveable { mutableStateOf(false) }
    val vehicleSummary = listOfNotNull(selectedVehicle?.let(::catalogVehicleLabel), selectedYear?.toString())
        .joinToString(" · ")

    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val shareRow = maxWidth >= 284.dp && LocalDensity.current.fontScale <= 1.35f
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val chipWidth = if (shareRow) Modifier.weight(1f) else Modifier.fillMaxWidth()
                FilterChip(
                    modifier = chipWidth,
                    selected = vehicleSummary.isNotEmpty(),
                    onClick = { showVehicleFilters = true },
                    label = { Text("Vehículo y año", style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(Icons.Outlined.DirectionsCar, null, Modifier.size(FilterChipDefaults.IconSize))
                    }
                )
                FilterChip(
                    modifier = chipWidth,
                    selected = availableOnly,
                    onClick = { onAvailableOnlyChange(!availableOnly) },
                    label = { Text("Solo disponibles", style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(
                            if (availableOnly) Icons.Outlined.CheckCircle else Icons.Outlined.Inventory2,
                            null,
                            Modifier.size(FilterChipDefaults.IconSize)
                        )
                    }
                )
            }
        }
        if (vehicleSummary.isNotEmpty()) {
            Text(
                text = vehicleSummary,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }

    if (showVehicleFilters) {
        EdMotorBottomSheet(
            onDismissRequest = { showVehicleFilters = false },
            title = { Text("Vehículo y año") },
            icon = { Icon(Icons.Outlined.DirectionsCar, null) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CatalogFilterMenu(
                        title = "Vehículo",
                        allLabel = "Todos los vehículos",
                        selected = selectedVehicle,
                        options = vehicles,
                        labelFor = ::catalogVehicleLabel,
                        onSelect = onSelectVehicle
                    )
                    CatalogFilterMenu(
                        title = "Año",
                        allLabel = "Todos los años",
                        selected = selectedYear,
                        options = years,
                        labelFor = { it.toString() },
                        onSelect = onSelectYear
                    )
                    val yearNote = when {
                        years.isNotEmpty() -> "Al elegir un año, verás los repuestos que lo indican en su ficha."
                        selectedVehicle != null -> "Las fichas de este vehículo aún no indican años."
                        else -> "Las fichas del catálogo aún no indican años."
                    }
                    Text(yearNote, style = MaterialTheme.typography.bodySmall)
                }
            },
            dismissButton = {
                if (vehicleSummary.isNotEmpty()) {
                    TextButton(onClick = {
                        onSelectVehicle(null)
                        onSelectYear(null)
                    }) { Text("Quitar vehículo y año") }
                }
            },
            confirmButton = {
                Button(onClick = { showVehicleFilters = false }) { Text("Ver repuestos") }
            }
        )
    }
}

@Composable
private fun <T : Any> CatalogFilterMenu(
    title: String,
    allLabel: String,
    selected: T?,
    options: List<T>,
    labelFor: (T) -> String,
    onSelect: (T?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Box(Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { expanded = true },
                enabled = options.isNotEmpty() || selected != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(selected?.let(labelFor) ?: allLabel, Modifier.weight(1f))
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp))
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.heightIn(max = 320.dp)
            ) {
                DropdownMenuItem(text = { Text(allLabel) }, onClick = {
                    expanded = false
                    onSelect(null)
                })
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(labelFor(option)) }, onClick = {
                        expanded = false
                        onSelect(option)
                    })
                }
            }
        }
    }
}

private fun catalogVehicleLabel(vehicle: CatalogVehicle): String = "${vehicle.brand} ${vehicle.model}"
