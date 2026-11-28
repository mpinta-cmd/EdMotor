package com.example.edmotor.online

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.text.NumberFormat
import java.util.Locale

private enum class StatisticsTab(val title: String, val icon: ImageVector) {
    SALES("Ventas", Icons.AutoMirrored.Outlined.ShowChart),
    INVENTORY("Inventario", Icons.Outlined.Inventory2)
}

private enum class InventoryFilter(val label: String) {
    ALL("Todos"), AVAILABLE("Con stock"), LOW("Stock bajo"), OUT("Agotados");

    fun includes(stock: Int, lowLimit: Int): Boolean = when (this) {
        ALL -> true
        AVAILABLE -> stock > 0
        LOW -> stock in 1..lowLimit
        OUT -> stock <= 0
    }
}

@Composable
internal fun OnlineStatisticsScreen(
    state: OnlineStatisticsState,
    onDaysChange: (Int) -> Unit,
    onRetry: () -> Unit,
    onOpenProduct: (Long) -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(StatisticsTab.SALES) }
    var inventoryFilter by rememberSaveable { mutableStateOf(InventoryFilter.ALL) }
    var inventorySearch by rememberSaveable { mutableStateOf("") }
    val salesListState = rememberLazyListState()
    val inventoryListState = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    val data = state.data
    val inventory = data?.inventory
    val search = remember(inventorySearch) { statisticsSearchTerm(inventorySearch.trim()) }
    val inventoryRows = remember(inventory, search, inventoryFilter) {
        inventory?.let { snapshot ->
            snapshot.items.filter { entry ->
                inventoryFilter.includes(entry.stock, snapshot.lowStockLimit) &&
                    (search.isEmpty() || statisticsSearchTerm("${entry.name} ${entry.category}").contains(search))
            }
        }.orEmpty()
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, shape = MaterialTheme.shapes.medium) {
                Icon(Icons.Outlined.BarChart, contentDescription = null, modifier = Modifier.padding(10.dp).size(26.dp))
            }
            Text(
                "Estadísticas",
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }
        StatisticsTabs(tab, onSelect = { tab = it }, modifier = Modifier.padding(horizontal = 16.dp))
        if (state.loading && data != null) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, end = 16.dp)
                    .semantics { contentDescription = "Actualizando estadísticas" }
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            state = if (tab == StatisticsTab.SALES) salesListState else inventoryListState,
            contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (tab == StatisticsTab.SALES) {
                item("sales-period") { SalesPeriod(state.days, onDaysChange) }
            }
            if (state.error != null) {
                item("statistics-error") { StatisticsError(state.error, onRetry) }
            }
            if (data == null) {
                if (state.error == null) {
                    item("statistics-loading") {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.semantics { contentDescription = "Cargando estadísticas" })
                        }
                    }
                }
            } else if (tab == StatisticsTab.SALES) {
                item("sales-summary") { SalesSummary(data.sales) }
                item("sales-chart-${state.days}") { SalesChart(data.sales.series, state.days) }
                item("top-title") { StatisticsHeading("Repuestos más vendidos") }
                if (data.sales.topProducts.isEmpty()) {
                    item("top-empty") { StatisticsEmpty("Aún no hay repuestos vendidos en este período.") }
                } else {
                    items(data.sales.topProducts, key = { "top-${it.productId}" }) { product ->
                        SoldProductRow(
                            product,
                            onOpen = { onOpenProduct(product.productId) }.takeIf {
                                data.inventory.items.any { entry -> entry.id == product.productId }
                            }
                        )
                    }
                }
            } else {
                item("inventory-summary") { InventorySummary(data.inventory) }
                item("inventory-search") {
                    InventorySearch(
                        search = inventorySearch,
                        onSearch = { inventorySearch = it },
                        selected = inventoryFilter,
                        onSelect = { inventoryFilter = it }
                    )
                }
                if (inventoryRows.isEmpty()) {
                    item("inventory-empty") {
                        StatisticsEmpty(
                            if (data.inventory.items.isEmpty()) "Aún no hay repuestos en el inventario."
                            else "No hay repuestos que coincidan con la búsqueda y el filtro."
                        )
                    }
                } else {
                    items(inventoryRows, key = { "inventory-${it.id}" }) { item ->
                        InventoryProductRow(item, data.inventory.lowStockLimit) { onOpenProduct(item.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatisticsTabs(selected: StatisticsTab, onSelect: (StatisticsTab) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh
    ) {
        Row(
            Modifier.selectableGroup().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            StatisticsTab.entries.forEach { tab ->
                val active = selected == tab
                Surface(
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        .selectable(selected = active, onClick = { onSelect(tab) }, role = Role.Tab),
                    shape = MaterialTheme.shapes.medium,
                    color = if (active) colors.primaryContainer else Color.Transparent,
                    contentColor = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant
                ) {
                    Row(
                        Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(tab.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(tab.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SalesPeriod(days: Int, onDaysChange: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Período", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1 to "Hoy", 7 to "7 días", 30 to "30 días").forEach { (range, label) ->
                FilterChip(selected = days == range, onClick = { onDaysChange(range) }, label = { Text(label) })
            }
        }
    }
}

@Composable
private fun SalesSummary(sales: OnlineSalesStatistics) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(colors.primaryContainer, colors.primaryContainer.copy(alpha = .88f))))
                    .padding(17.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Ingresos cobrados", style = MaterialTheme.typography.titleSmall)
                Text(money(sales.totalCop), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                HorizontalDivider(color = colors.onPrimaryContainer.copy(alpha = .22f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Ticket promedio", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(money(sales.averageTicketCop), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatisticsMetric(
                "Pedidos pagados", number(sales.orderCount), Icons.AutoMirrored.Outlined.ReceiptLong, Modifier.weight(1f),
                colors.secondaryContainer, colors.onSecondaryContainer
            )
            StatisticsMetric(
                "Unidades vendidas", number(sales.unitsSold), Icons.Outlined.ShoppingBag, Modifier.weight(1f),
                colors.tertiaryContainer, colors.onTertiaryContainer
            )
        }
    }
}

@Composable
private fun SalesChart(points: List<OnlineSalesPoint>, days: Int) {
    val colors = MaterialTheme.colorScheme
    val amounts = remember(points) { points.map { it.totalCop.toBigDecimalOrNull()?.coerceAtLeast(BigDecimal.ZERO) ?: BigDecimal.ZERO } }
    val maximum = remember(amounts) { amounts.maxOrNull() ?: BigDecimal.ZERO }
    val fractions = remember(amounts, maximum) {
        if (maximum.signum() == 0) amounts.map { 0f }
        else amounts.map { it.divide(maximum, 6, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f) }
    }
    val initialIndex = remember(amounts) { amounts.indexOfLast { it.signum() > 0 }.takeIf { it >= 0 } ?: amounts.lastIndex }
    var selected by rememberSaveable(days, initialIndex) { mutableIntStateOf(initialIndex) }

    Surface(
        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow, border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StatisticsHeading("Ingresos por período")
            if (points.isEmpty()) {
                Text("Aún no hay datos para graficar.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            } else {
                val index = selected.coerceIn(points.indices)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            pointLabel(points, index, days),
                            style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant
                        )
                        Text(money(points[index].totalCop), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    if (points.size > 1) {
                        IconButton(onClick = { selected = index - 1 }, enabled = index > 0) {
                            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Punto anterior")
                        }
                        IconButton(onClick = { selected = index + 1 }, enabled = index < points.lastIndex) {
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "Punto siguiente")
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val axisSize = Modifier.width(54.dp).height(126.dp)
                    if (maximum.signum() == 0) {
                        Box(axisSize, contentAlignment = Alignment.BottomEnd) {
                            Text(onlinePrice(BigDecimal.ZERO), style = MaterialTheme.typography.labelSmall)
                        }
                    } else {
                        Column(
                            axisSize, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(axisMoney(maximum), style = MaterialTheme.typography.labelSmall)
                            Text(axisMoney(maximum.divide(BigDecimal.valueOf(2))), style = MaterialTheme.typography.labelSmall)
                            Text(onlinePrice(BigDecimal.ZERO), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        SalesBars(fractions, index, onSelect = { selected = it })
                        if (points.size > 1) {
                            val labels = if (points.size > 3) listOf(0, points.lastIndex / 2, points.lastIndex)
                            else points.indices.toList()
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                labels.forEach { tick ->
                                    Text(dateLabel(points[tick].label, short = true), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SalesBars(fractions: List<Float>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Canvas(
        Modifier.fillMaxWidth().height(126.dp)
            .semantics { contentDescription = "Gráfica de ingresos. Usa Punto anterior y Punto siguiente para ver cada valor." }
            .pointerInput(fractions.size) {
                detectTapGestures { tap ->
                    onSelect((tap.x / size.width * fractions.size).toInt().coerceIn(fractions.indices))
                }
            }
    ) {
        val step = size.width / fractions.size
        val grid = colors.outlineVariant
        drawLine(grid, Offset(0f, 1.dp.toPx()), Offset(size.width, 1.dp.toPx()))
        drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
        drawLine(grid, Offset(0f, size.height - 1.dp.toPx()), Offset(size.width, size.height - 1.dp.toPx()))
        val barWidth = (step * .68f).coerceAtMost(28.dp.toPx())
        val radius = CornerRadius((barWidth / 3).coerceAtMost(5.dp.toPx()))
        fractions.forEachIndexed { index, fraction ->
            val height = (size.height - 2.dp.toPx()) * fraction
            if (height > 0f || index == selected) {
                val visibleHeight = height.coerceAtLeast(if (index == selected) 2.dp.toPx() else 1.dp.toPx())
                drawRoundRect(
                    color = if (index == selected) colors.secondary else colors.primary.copy(alpha = .78f),
                    topLeft = Offset(index * step + (step - barWidth) / 2, size.height - visibleHeight),
                    size = Size(barWidth, visibleHeight),
                    cornerRadius = radius
                )
            }
        }
    }
}

@Composable
private fun SoldProductRow(product: OnlineTopSoldProduct, onOpen: (() -> Unit)?) {
    val content: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().padding(13.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(product.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    unitsLabel(product.quantity, "vendida", "vendidas"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(money(product.totalCop), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (onOpen != null) Icon(Icons.Outlined.ChevronRight, contentDescription = null, modifier = Modifier.size(19.dp))
        }
    }
    if (onOpen == null) {
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, content = content)
    } else {
        Surface(onClick = onOpen, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, content = content)
    }
}

@Composable
private fun InventorySummary(inventory: OnlineInventoryStatistics) {
    val colors = MaterialTheme.colorScheme
    val availableColors = availableStockColors()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StatisticsHeading("Estado del inventario")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatisticsMetric(
                "Referencias", number(inventory.productCount), Icons.Outlined.Inventory2, Modifier.weight(1f),
                colors.primaryContainer, colors.onPrimaryContainer
            )
            StatisticsMetric(
                "Unidades en stock", number(inventory.totalUnits), Icons.Outlined.ShoppingBag, Modifier.weight(1f),
                colors.tertiaryContainer, colors.onTertiaryContainer
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            StockSummaryTile(
                "Stock normal", inventory.availableCount - inventory.lowStockCount, availableColors, Modifier.weight(1f)
            )
            StockSummaryTile("Stock bajo", inventory.lowStockCount, colors.secondaryContainer to colors.onSecondaryContainer, Modifier.weight(1f))
            StockSummaryTile("Agotados", inventory.outOfStockCount, colors.errorContainer to colors.onErrorContainer, Modifier.weight(1f))
        }
        if (inventory.lowStockLimit > 0) {
            Text(
                "Stock bajo incluye referencias con ${unitsLabel(inventory.lowStockLimit.toLong(), "disponible", "disponibles", "hasta ")}.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatisticsMetric(
    title: String, value: String, icon: ImageVector, modifier: Modifier,
    containerColor: Color, contentColor: Color
) {
    Surface(
        modifier, shape = MaterialTheme.shapes.large, color = containerColor, contentColor = contentColor
    ) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            Text(title, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun StockSummaryTile(label: String, count: Int, colors: Pair<Color, Color>, modifier: Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = colors.first, contentColor = colors.second) {
        Column(Modifier.padding(horizontal = 9.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(number(count), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun InventorySearch(
    search: String, onSearch: (String) -> Unit, selected: InventoryFilter, onSelect: (InventoryFilter) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        OutlinedTextField(
            value = search,
            onValueChange = onSearch,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Buscar repuesto") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = if (search.isNotEmpty()) {
                { IconButton(onClick = { onSearch("") }) { Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda") } }
            } else null,
            shape = MaterialTheme.shapes.large,
            singleLine = true
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            InventoryFilter.entries.forEach { filter ->
                FilterChip(
                    selected = filter == selected, onClick = { onSelect(filter) }, label = { Text(filter.label) }
                )
            }
        }
    }
}

@Composable
private fun InventoryProductRow(item: OnlineInventoryStatisticItem, lowLimit: Int, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val low = item.stock in 1..lowLimit
    val stockColors = when {
        item.stock <= 0 -> colors.errorContainer to colors.onErrorContainer
        low -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> availableStockColors()
    }
    Surface(onClick = onOpen, shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().padding(13.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(item.category, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Surface(shape = MaterialTheme.shapes.small, color = stockColors.first, contentColor = stockColors.second) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(6.dp).background(stockColors.second, CircleShape))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            if (item.stock <= 0) "Agotado" else unitsLabel(item.stock.toLong()),
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold
                        )
                        if (low) Text("Stock bajo", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun availableStockColors(): Pair<Color, Color> =
    if (MaterialTheme.colorScheme.surface.luminance() < .35f) Color(0xFF12453B) to Color(0xFFAAEBD8)
    else Color(0xFFD7F4E9) to Color(0xFF095748)

@Composable
private fun StatisticsHeading(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun StatisticsError(message: String, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.errorContainer,
        contentColor = colors.onErrorContainer
    ) {
        Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onRetry) { Text("Reintentar", color = colors.onErrorContainer) }
        }
    }
}

@Composable
private fun StatisticsEmpty(message: String) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Text(
            message, Modifier.padding(15.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private val colombianStatisticsLocale = Locale.forLanguageTag("es-CO")
private val isoStatisticsDate = Regex("""(\d{4})-(\d{2})-(\d{2})""")
private val timeStatisticsLabel = Regex("""\d{2}:\d{2}""")
private val statisticsAccents = Regex("\\p{M}+")
private val thousand = BigDecimal.valueOf(1_000)
private val million = BigDecimal.valueOf(1_000_000)
private val billion = BigDecimal.valueOf(1_000_000_000)

private fun money(value: String): String = value.toBigDecimalOrNull()?.let(::onlinePrice) ?: "—"

private fun number(value: Number): String = NumberFormat.getIntegerInstance(colombianStatisticsLocale).format(value)

private fun unitsLabel(quantity: Long, singularSuffix: String = "", pluralSuffix: String = "", prefix: String = ""): String {
    val suffix = if (quantity == 1L) "unidad $singularSuffix" else "unidades $pluralSuffix"
    return "$prefix${number(quantity)} ${suffix.trimEnd()}"
}

private fun axisMoney(value: BigDecimal): String {
    val (unit, suffix) = when {
        value >= billion -> billion to " mil M"
        value >= million -> million to " M"
        value >= thousand -> thousand to " mil"
        else -> return onlinePrice(value)
    }
    val amount = value.divide(unit, 1, RoundingMode.HALF_UP)
    val format = NumberFormat.getNumberInstance(colombianStatisticsLocale).apply { maximumFractionDigits = 1 }
    return "\$" + format.format(amount) + suffix
}

private fun pointLabel(points: List<OnlineSalesPoint>, index: Int, days: Int): String {
    val label = points[index].label
    if (days != 1 || !timeStatisticsLabel.matches(label)) return dateLabel(label)
    val nextHour = points.getOrNull(index + 1)?.label?.substringBefore(':')?.toIntOrNull() ?: 24
    return "$label–${(nextHour - 1).toString().padStart(2, '0')}:59"
}

private fun dateLabel(value: String, short: Boolean = false): String =
    isoStatisticsDate.matchEntire(value)?.destructured?.let { (year, month, day) ->
        if (short) "$day/$month" else "$day/$month/$year"
    } ?: value

private fun statisticsSearchTerm(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(statisticsAccents, "")
