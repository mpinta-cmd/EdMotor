package com.example.edmotor.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.io.Serializable
import java.text.Normalizer
import java.util.Locale

private const val MAX_MAINTENANCE_PARTS = 50
private const val MAX_MAINTENANCE_QUANTITY = 10_000
private const val MAX_PART_NAME_LENGTH = 180
private const val MAX_COST_DIGITS = 19
private const val CATALOG_PAGE_SIZE = 6
private val maintenanceAccentMarks = Regex("\\p{M}+")

internal data class OnlineMaintenancePartDraft(
    val productId: Long?,
    val name: String,
    val quantity: Int,
    val unitPriceCop: Long
)

internal data class OnlineMaintenanceBillingDraft(
    val laborCostCop: Long,
    val deductInventory: Boolean,
    val parts: List<OnlineMaintenancePartDraft>
) {
    fun totals(): OnlineMaintenanceBillingTotals? = try {
        val partsCostCop = parts.fold(0L) { subtotal, part ->
            Math.addExact(subtotal, Math.multiplyExact(part.unitPriceCop, part.quantity.toLong()))
        }
        OnlineMaintenanceBillingTotals(partsCostCop, Math.addExact(laborCostCop, partsCostCop))
    } catch (_: ArithmeticException) {
        null
    }
}

internal data class OnlineMaintenanceBillingTotals(val partsCostCop: Long, val totalCostCop: Long)

internal data class OnlineMaintenanceBillingForm(
    val laborCost: String = "",
    val deductInventory: Boolean = false,
    val parts: List<OnlineMaintenancePartInput> = emptyList()
) : Serializable {
    fun toDraft(): OnlineMaintenanceBillingDraft? {
        val laborCostCop = if (laborCost.isBlank()) 0L else laborCost.toLongOrNull() ?: return null
        val draftParts = parts.map { it.toDraft() ?: return null }
        return OnlineMaintenanceBillingDraft(laborCostCop, deductInventory, draftParts)
    }

    fun addPart(product: OnlineProduct? = null): OnlineMaintenanceBillingForm {
        val id = (parts.maxOfOrNull { it.id } ?: 0) + 1
        val part = OnlineMaintenancePartInput(
            id = id,
            productId = product?.id,
            name = product?.name.orEmpty(),
            unitPrice = product?.currentPriceCop?.toString() ?: "0"
        )
        return copy(parts = listOf(part) + parts)
    }
}

internal data class OnlineMaintenancePartInput(
    val id: Int,
    val productId: Long?,
    val name: String,
    val quantity: String = "1",
    val unitPrice: String
) : Serializable {
    val validQuantity: Int? get() = quantity.toIntOrNull()?.takeIf { it in 1..MAX_MAINTENANCE_QUANTITY }

    fun toDraft(): OnlineMaintenancePartDraft? {
        val cleanName = name.trim().takeIf { it.isNotEmpty() } ?: return null
        val amount = validQuantity ?: return null
        val price = unitPrice.toLongOrNull() ?: return null
        return OnlineMaintenancePartDraft(productId, cleanName, amount, price)
    }

    fun inventoryError(product: OnlineProduct?, deductInventory: Boolean): String? = when {
        productId == null -> null
        product == null -> "Este repuesto ya no está en el catálogo."
        deductInventory && (validQuantity ?: 0) > product.stock -> "Disponibles en inventario: ${product.stock}."
        else -> null
    }
}

@Composable
internal fun OnlineMaintenanceBillingFields(
    form: OnlineMaintenanceBillingForm,
    catalog: Map<Long, OnlineProduct>,
    totals: OnlineMaintenanceBillingTotals?,
    totalOverflow: Boolean,
    enabled: Boolean,
    onChange: (OnlineMaintenanceBillingForm) -> Unit
) {
    var showCatalog by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var shownCount by rememberSaveable { mutableIntStateOf(CATALOG_PAGE_SIZE) }
    val focusManager = LocalFocusManager.current
    val selectedProducts = form.parts.mapNotNull { it.productId }.toSet()
    val canAddPart = enabled && form.parts.size < MAX_MAINTENANCE_PARTS
    val laborInvalid = form.laborCost.isNotBlank() && form.laborCost.toLongOrNull() == null

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text("Costos y repuestos", style = MaterialTheme.typography.titleMedium)
    MaintenanceAmountField(
        value = form.laborCost,
        onValueChange = { onChange(form.copy(laborCost = it)) },
        label = "Costo de mano de obra (COP)",
        enabled = enabled,
        error = "Ingresa un valor válido en pesos.".takeIf { laborInvalid },
        showZeroPlaceholder = true
    )
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .toggleable(form.deductInventory, enabled = enabled, role = Role.Switch) {
                    onChange(form.copy(deductInventory = it))
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Descontar del inventario", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (form.deductInventory) "Se descontarán solo los repuestos elegidos del catálogo."
                    else "Las existencias se mantienen al guardar el informe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = form.deductInventory, onCheckedChange = null, enabled = enabled)
        }
    }
    if (form.deductInventory && selectedProducts.isEmpty()) {
        Text(
            "Agrega un repuesto del catálogo para descontar inventario.",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = {
                if (showCatalog) focusManager.clearFocus()
                showCatalog = !showCatalog
            },
            enabled = canAddPart
        ) { Text(if (showCatalog) "Cerrar catálogo" else "Agregar del catálogo") }
        OutlinedButton(
            onClick = {
                focusManager.clearFocus()
                showCatalog = false
                onChange(form.addPart())
            },
            enabled = canAddPart
        ) { Text("Agregar repuesto externo") }
    }
    if (form.parts.size == MAX_MAINTENANCE_PARTS) {
        Text("Este informe tiene el máximo de repuestos.", style = MaterialTheme.typography.bodySmall)
    }
    if (showCatalog && canAddPart) {
        val results = remember(catalog, selectedProducts, search) {
            val query = maintenanceSearchTerm(search.trim())
            catalog.values.filter { product ->
                product.id !in selectedProducts && maintenanceSearchTerm(
                    "${product.name} ${product.category} ${product.description}"
                ).contains(query)
            }
        }
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    value = search,
                    onValueChange = {
                        search = it.take(MAX_PART_NAME_LENGTH)
                        shownCount = CATALOG_PAGE_SIZE
                    },
                    label = { Text("Buscar repuesto") },
                    singleLine = true
                )
                if (results.isEmpty()) {
                    Text(
                        if (catalog.isEmpty()) "El catálogo del taller no está disponible."
                        else "No hay repuestos disponibles para esta búsqueda.",
                        modifier = Modifier.padding(vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                results.take(shownCount).forEach { product ->
                    val canSelect = !form.deductInventory || product.stock > 0
                    TextButton(
                        onClick = {
                            focusManager.clearFocus()
                            onChange(form.addPart(product))
                            showCatalog = false
                            search = ""
                            shownCount = CATALOG_PAGE_SIZE
                        },
                        enabled = canSelect,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(product.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${onlinePrice(product.currentPriceCop)} COP · ${product.stock} en stock",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                if (results.size > shownCount) {
                    TextButton(onClick = { shownCount += CATALOG_PAGE_SIZE }) { Text("Ver más repuestos") }
                }
            }
        }
    }
    form.parts.forEach { part ->
        key(part.id) {
            MaintenancePartFields(
                part = part,
                product = part.productId?.let(catalog::get),
                deductInventory = form.deductInventory,
                enabled = enabled,
                onChange = { updated ->
                    onChange(form.copy(parts = form.parts.map { if (it.id == part.id) updated else it }))
                },
                onRemove = { onChange(form.copy(parts = form.parts.filterNot { it.id == part.id })) }
            )
        }
    }
    if (totals != null) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MaintenanceBillAmount("Subtotal de repuestos", totals.partsCostCop)
                MaintenanceBillAmount("Total del mantenimiento", totals.totalCostCop, emphasized = true)
            }
        }
    } else if (totalOverflow) {
        Text("El costo total supera el monto permitido.", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun MaintenancePartFields(
    part: OnlineMaintenancePartInput,
    product: OnlineProduct?,
    deductInventory: Boolean,
    enabled: Boolean,
    onChange: (OnlineMaintenancePartInput) -> Unit,
    onRemove: () -> Unit
) {
    val inventoryError = part.inventoryError(product, deductInventory)
    val quantityError = if (part.validQuantity == null) "Ingresa entre 1 y 10.000." else inventoryError
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (part.productId == null) "Repuesto externo" else part.name,
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (product != null) {
                        Text("${product.stock} en stock", style = MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton(onClick = onRemove, enabled = enabled) { Text("Quitar") }
            }
            if (part.productId == null) {
                OutlinedTextField(
                    value = part.name,
                    onValueChange = { onChange(part.copy(name = it.take(MAX_PART_NAME_LENGTH))) },
                    label = { Text("Nombre del repuesto") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    singleLine = true,
                    isError = part.name.isBlank(),
                    supportingText = if (part.name.isBlank()) { { Text("Ingresa el nombre del repuesto.") } } else null
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MaintenanceAmountField(
                    value = part.quantity,
                    onValueChange = { onChange(part.copy(quantity = it)) },
                    label = "Cantidad",
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    error = quantityError,
                    maxDigits = 5
                )
                MaintenanceAmountField(
                    value = part.unitPrice,
                    onValueChange = { onChange(part.copy(unitPrice = it)) },
                    label = "Precio unitario (COP)",
                    modifier = Modifier.weight(1.4f),
                    enabled = enabled,
                    error = "Ingresa un precio válido.".takeIf { part.unitPrice.toLongOrNull() == null }
                )
            }
            val lineCost = part.toDraft()?.let {
                try {
                    Math.multiplyExact(it.unitPriceCop, it.quantity.toLong())
                } catch (_: ArithmeticException) {
                    null
                }
            }
            if (lineCost != null) MaintenanceBillAmount("Importe", lineCost)
        }
    }
}

@Composable
private fun MaintenanceBillAmount(label: String, amount: Long, emphasized: Boolean = false) {
    val style = if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, modifier = Modifier.weight(1f), style = style)
        Text("${onlinePrice(amount)} COP", style = style)
    }
}

@Composable
private fun MaintenanceAmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    error: String?,
    modifier: Modifier = Modifier.fillMaxWidth(),
    maxDigits: Int = MAX_COST_DIGITS,
    showZeroPlaceholder: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.filter { char -> char in '0'..'9' }.take(maxDigits)) },
        label = { Text(label) },
        placeholder = if (showZeroPlaceholder) { { Text("0") } } else null,
        modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        enabled = enabled,
        isError = error != null,
        supportingText = if (error != null) { { Text(error) } } else null
    )
}

private fun maintenanceSearchTerm(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(maintenanceAccentMarks, "")
