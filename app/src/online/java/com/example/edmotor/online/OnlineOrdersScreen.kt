package com.example.edmotor.online

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.ShoppingCartCheckout
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.edmotor.model.OrderStatus
import com.example.edmotor.model.UserRole
import com.example.edmotor.ui.components.EdMotorBottomSheet
import com.example.edmotor.ui.components.EdMotorStatus
import com.example.edmotor.ui.components.EdMotorStatusTone
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun OnlineCartScreen(
    vm: OnlineViewModel,
    state: OnlineState,
    onQuantityChange: (Long, Int) -> Unit,
    onCheckout: () -> Unit,
    onBrowseCatalog: () -> Unit
) {
    val guest = state.user == null
    val workshop = state.user?.role == UserRole.WORKSHOP.name
    val pending = state.pendingOrder
    val cart = pending?.items ?: state.cart
    val productsById = remember(state.products) { state.products.associateBy { it.id } }
    val cartEntries = cart.entries.toList()
    val review = remember(cart, productsById) { reviewOnlineCart(cart, productsById) }
    val catalog = state.syncStatus(OnlineResource.CATALOG)
    val restriction = when {
        pending != null -> null
        catalog.unavailable -> "Actualiza el catálogo para verificar precios y existencias."
        !catalog.loaded -> "Estamos verificando las existencias."
        else -> review.restriction
    }

    val lineScroll = rememberLazyListState()
    val summaryScroll = rememberScrollState()
    val summary: @Composable () -> Unit = {
        CartTotal(
            review = review,
            restriction = restriction,
            pending = pending != null,
            busy = state.busy,
            guest = guest,
            onCheckout = onCheckout
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val split = !workshop && cart.isNotEmpty() && maxWidth >= 544.dp && maxWidth > maxHeight
        val lines: @Composable (Modifier) -> Unit = { modifier ->
            LazyColumn(
                state = lineScroll,
                modifier = modifier,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "title") { OnlineSectionTitle("Carrito de compras", Icons.Outlined.ShoppingCart) }
                if (workshop) {
                    item(key = "unavailable") { OnlineListNote("El carrito está disponible en el perfil de cliente.") }
                } else if (cart.isEmpty()) {
                    item(key = "empty") {
                        OrdersEmptyState(
                            title = "Tu carrito está vacío",
                            description = "Agrega los repuestos que necesitas desde el catálogo.",
                            icon = Icons.Outlined.ShoppingCart
                        ) {
                            Button(onClick = onBrowseCatalog) { Text("Explorar repuestos") }
                        }
                    }
                } else {
                    items(cartEntries, key = { it.key }) { (id, quantity) ->
                        OnlineCartLine(
                            vm = vm,
                            id = id,
                            product = productsById[id],
                            quantity = quantity,
                            catalogLoaded = catalog.loaded,
                            verifyingPurchase = pending != null,
                            enabled = !state.busy,
                            onChange = { onQuantityChange(id, it) }
                        )
                    }
                    if (!split) item(key = "total") { summary() }
                }
            }
        }
        if (split) {
            Row(Modifier.widthIn(max = 1080.dp).fillMaxSize()) {
                lines(Modifier.weight(0.6f).fillMaxHeight())
                Column(
                    Modifier.weight(0.4f).fillMaxHeight().verticalScroll(summaryScroll)
                        .padding(start = 4.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)
                ) { summary() }
            }
        } else {
            lines(Modifier.widthIn(max = 680.dp).fillMaxSize())
        }
    }
}

@Composable
private fun CartTotal(
    review: OnlineCartReview,
    restriction: String?,
    pending: Boolean,
    busy: Boolean,
    guest: Boolean,
    onCheckout: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (pending) {
                Text("Compra por verificar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            } else {
                Text("Total estimado", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                Text(
                    onlinePrice(review.total),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                when {
                    pending -> "Guardamos tus repuestos mientras verificamos la compra."
                    restriction != null -> restriction
                    guest -> "Inicia sesión o crea tu perfil para finalizar la compra."
                    else -> "Revisa tus repuestos y la forma de pago antes de confirmar."
                },
                color = if (!pending && restriction != null) colors.error else colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Button(
                onClick = onCheckout,
                enabled = !busy && (pending || restriction == null),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.ShoppingCartCheckout, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (pending) "Revisar compra" else "Ir a pagar")
            }
        }
    }
}

@Composable
private fun OnlineCartLine(
    vm: OnlineViewModel,
    id: Long,
    product: OnlineProduct?,
    quantity: Int,
    catalogLoaded: Boolean,
    verifyingPurchase: Boolean,
    enabled: Boolean,
    onChange: (Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val label = product?.name ?: "Repuesto #$id"
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OnlineProductPhoto(vm, product?.displayPhotoUrl, Modifier.size(68.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (verifyingPurchase) {
                        Text(
                            if (quantity == 1) "1 unidad en la compra" else "$quantity unidades en la compra",
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else if (product == null) {
                        Text(
                            if (catalogLoaded) "Ya no está disponible." else "Disponibilidad por verificar.",
                            color = if (catalogLoaded) colors.error else colors.onSurfaceVariant
                        )
                    } else {
                        Text(
                            onlinePrice(product.currentPriceCop),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.primary,
                            fontWeight = FontWeight.Bold
                        )
                        when {
                            product.stock == 0 -> EdMotorStatus("Agotado", EdMotorStatusTone.ERROR)
                            quantity > product.stock ->
                                EdMotorStatus("Solo hay ${product.stock} disponibles.", EdMotorStatusTone.WARNING)
                            quantity == product.stock ->
                                EdMotorStatus("Llegaste al máximo: ${product.stock} disponibles.", EdMotorStatusTone.INFO)
                            else -> Text(
                                if (product.stock == 1) "1 disponible" else "${product.stock} disponibles",
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
            if (!verifyingPurchase) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = colors.surfaceContainerHigh,
                        contentColor = colors.onSurface,
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(enabled = enabled && quantity > 0, onClick = { onChange(quantity - 1) }) {
                                Icon(Icons.Outlined.Remove, contentDescription = "Disminuir cantidad de $label")
                            }
                            Text(
                                quantity.toString(),
                                modifier = Modifier.weight(1f, fill = false).widthIn(min = 26.dp),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.titleSmall
                            )
                            IconButton(
                                enabled = enabled && product != null && quantity > 0 && quantity < product.stock,
                                onClick = { onChange(quantity + 1) }
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = "Aumentar cantidad de $label")
                            }
                        }
                    }
                    TextButton(enabled = enabled, onClick = { onChange(0) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Quitar del carrito")
                    }
                }
            }
        }
    }
}

@Composable
internal fun OnlineOrdersScreen(
    vm: OnlineViewModel,
    state: OnlineState,
    requestedOrderId: Long? = null,
    onOrderFocused: () -> Unit = {}
) {
    val workshop = state.user?.role == UserRole.WORKSHOP.name
    val ratingsByProduct = remember(state.eligibleRatings) { state.eligibleRatings.associateBy { it.productId } }
    var ratingProductId by rememberSaveable { mutableStateOf<Long?>(null) }
    var previousStars by rememberSaveable { mutableIntStateOf(0) }
    val orders = remember(state.orders, workshop) {
        state.orders.sortedWith(
            compareByDescending<OnlineOrder> { workshop && it.status == OrderStatus.PENDING }
                .thenByDescending { workshop && it.paysOnPickup && it.status == OrderStatus.CONFIRMED }
                .thenByDescending { it.createdAtMillis }
                .thenByDescending { it.id }
        )
    }
    val listState = rememberLazyListState()
    val requestedIndex = requestedOrderId?.let { id -> orders.indexOfFirst { it.id == id } } ?: -1
    LaunchedEffect(requestedOrderId, requestedIndex) {
        if (requestedIndex >= 0) {
            listState.scrollToItem(requestedIndex + 1)
            onOrderFocused()
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier.widthIn(max = 740.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "title") {
                OnlineSectionTitle(if (workshop) "Pedidos del taller" else "Mis pedidos", Icons.AutoMirrored.Outlined.ReceiptLong)
            }
            if (orders.isEmpty() && state.syncStatus(OnlineResource.ORDERS).waitingForFirstData) {
                item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
            if (state.syncStatus(OnlineResource.ORDERS).loaded && orders.isEmpty()) {
                item(key = "empty") {
                    OrdersEmptyState(
                        title = "Todavía no hay pedidos registrados",
                        description = null,
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong
                    )
                }
            }
            items(orders, key = { it.id }) { order ->
                OnlineOrderCard(
                    order = order,
                    workshop = workshop,
                    busy = state.busy,
                    ratingsByProduct = ratingsByProduct,
                    onOpenRating = { rating ->
                        previousStars = rating.myRating ?: 0
                        vm.clearRatingError(rating.productId)
                        ratingProductId = rating.productId
                    },
                    onAccept = { vm.decideOrder(order.id, OrderStatus.CONFIRMED) },
                    onReject = { vm.decideOrder(order.id, OrderStatus.REJECTED) },
                    onComplete = { vm.decideOrder(order.id, OrderStatus.COMPLETED) },
                    onCancelOwn = { vm.cancelOwnOrder(order.id) }
                )
            }
        }
    }

    val rating = ratingsByProduct[ratingProductId]
    if (rating != null) {
        if ((rating.myRating ?: 0) == previousStars) {
            key(rating.productId) {
                OnlineRatingPrompt(
                    rating = rating,
                    pendingCount = 1,
                    busy = state.busy,
                    errorMessage = state.ratingError?.takeIf { it.productId == rating.productId }?.text,
                    onDismiss = {
                        vm.clearRatingError(rating.productId)
                        ratingProductId = null
                    },
                    onRate = { stars -> vm.rateProduct(rating.productId, stars) }
                )
            }
        } else {
            LaunchedEffect(rating.productId, rating.myRating) { ratingProductId = null }
        }
    }
}

/** Texto del impacto de rechazar o cancelar: qué unidades vuelven al inventario. */
internal fun rejectionImpact(order: OnlineOrder): String =
    if (!order.paysOnPickup) {
        "El inventario no se había descontado, así que no hay unidades que devolver."
    } else {
        order.items.joinToString("\n") { item ->
            val units = if (item.quantity == 1) "1 unidad" else "${item.quantity} unidades"
            "Se devolverán $units de ${item.productName} al inventario."
        }
    }

@Composable
private fun OnlineOrderCard(
    order: OnlineOrder,
    workshop: Boolean,
    busy: Boolean,
    ratingsByProduct: Map<Long, OnlineRatingItem>,
    onOpenRating: (OnlineRatingItem) -> Unit,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onComplete: () -> Unit,
    onCancelOwn: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val date = remember(order.createdAtMillis) {
        SimpleDateFormat("dd/MM/yyyy · HH:mm", Locale("es", "CO")).format(Date(order.createdAtMillis))
    }
    val pickup = order.paysOnPickup
    val confirmHaptic = rememberConfirmHaptic()
    val rejectHaptic = rememberRejectHaptic()
    var confirmingCancellation by remember(order.id) { mutableStateOf(false) }
    var confirmingOwnCancellation by remember(order.id) { mutableStateOf(false) }
    val (status, statusTone) = when (order.status) {
        OrderStatus.PENDING -> (if (pickup) "Por preparar" else "Pendiente") to EdMotorStatusTone.WARNING
        OrderStatus.CONFIRMED -> (if (pickup) "Listo para recoger" else "Confirmado") to EdMotorStatusTone.INFO
        OrderStatus.REJECTED -> (if (pickup) "Cancelado" else "Rechazado") to EdMotorStatusTone.ERROR
        OrderStatus.COMPLETED -> "Pagado y entregado" to EdMotorStatusTone.SUCCESS
        else -> order.status to EdMotorStatusTone.NEUTRAL
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text("Pedido #${order.id}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                EdMotorStatus(status, statusTone)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AccessTime, contentDescription = null, modifier = Modifier.size(17.dp), tint = colors.primary)
                Text(date, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (workshop) Text("Cliente · ${order.clientName}", style = MaterialTheme.typography.bodyMedium)
            if (pickup && (order.status == OrderStatus.PENDING || order.status == OrderStatus.CONFIRMED)) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Storefront, contentDescription = null, modifier = Modifier.size(17.dp), tint = colors.primary)
                    Text("Pago al recoger en el taller", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            if (order.status == OrderStatus.REJECTED) {
                Text(
                    if (pickup) "Las unidades reservadas volvieron al inventario." else "El taller no pudo aceptar este pedido.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            } else {
                OnlineOrderTimeline(orderTimeline(order.status, pickup))
            }
            HorizontalDivider(color = colors.outlineVariant)
            order.items.forEach { item ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.productName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${item.quantity} × ${onlinePrice(item.unitPriceCop)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        if (!workshop && pickup && order.status == OrderStatus.COMPLETED) {
                            ratingsByProduct[item.productId]?.let { rating ->
                                TextButton(onClick = { onOpenRating(rating) }, enabled = !busy) {
                                    Text(if (rating.myRating == null) "Calificar repuesto" else "Editar calificación")
                                }
                            }
                        }
                    }
                    Text(
                        onlinePrice(item.unitPriceCop.toBigInteger() * item.quantity.toBigInteger()),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            Surface(
                shape = MaterialTheme.shapes.small,
                color = colors.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Total", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text(
                        onlinePrice(order.totalCop),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (workshop && order.status == OrderStatus.PENDING) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(onClick = { confirmHaptic(); onAccept() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (pickup) "Siguiente paso: listo para recoger" else "Aceptar pedido")
                    }
                    TextButton(
                        onClick = { confirmingCancellation = true },
                        enabled = !busy,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (pickup) "Cancelar compra" else "Rechazar pedido")
                    }
                }
            }
            if (workshop && pickup && order.status == OrderStatus.CONFIRMED) {
                Button(onClick = { confirmHaptic(); onComplete() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Siguiente paso: registrar pago y entrega")
                }
            }
            if (!workshop && pickup && order.status == OrderStatus.PENDING) {
                TextButton(
                    onClick = { confirmingOwnCancellation = true },
                    enabled = !busy,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Cancelar pedido")
                }
            }
        }
    }
    if (confirmingCancellation && order.status == OrderStatus.PENDING) {
        EdMotorBottomSheet(
            onDismissRequest = { confirmingCancellation = false },
            title = { Text(if (pickup) "Cancelar compra #${order.id}" else "Rechazar pedido #${order.id}") },
            text = { Text(rejectionImpact(order)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingCancellation = false
                        rejectHaptic()
                        onReject()
                    },
                    enabled = !busy
                ) { Text(if (pickup) "Confirmar cancelación" else "Confirmar rechazo") }
            },
            dismissButton = { TextButton(onClick = { confirmingCancellation = false }) { Text("Volver") } }
        )
    }
    if (confirmingOwnCancellation && order.status == OrderStatus.PENDING) {
        EdMotorBottomSheet(
            onDismissRequest = { confirmingOwnCancellation = false },
            title = { Text("Cancelar pedido #${order.id}") },
            text = { Text("Las unidades reservadas volverán al inventario y el pedido quedará cancelado.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingOwnCancellation = false
                        rejectHaptic()
                        onCancelOwn()
                    },
                    enabled = !busy
                ) { Text("Confirmar cancelación") }
            },
            dismissButton = { TextButton(onClick = { confirmingOwnCancellation = false }) { Text("Volver") } }
        )
    }
}

@Composable
private fun OrdersEmptyState(
    title: String,
    description: String?,
    icon: ImageVector,
    action: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.padding(12.dp).size(25.dp))
            }
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            action?.invoke()
        }
    }
}
