package com.example.edmotor.online

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.edmotor.model.UserRole
import com.example.edmotor.ui.components.EdMotorBottomSheet
import com.example.edmotor.ui.theme.EdMotorPhotoMatte

@Composable
internal fun OnlineProductDetailScreen(
    vm: OnlineViewModel,
    state: OnlineState,
    productId: Long,
    onBack: () -> Unit,
    onOpenCart: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val workshop = state.user?.role == UserRole.WORKSHOP.name
    val quantity = state.cart[productId] ?: 0
    val cartCount = state.cart.values.sumOf { it.toLong() }
    val isReference = productId < 0L
    val product = state.products.firstOrNull { it.id == productId } ?: referenceCatalogProduct(productId)
    var editing by rememberSaveable(productId) { mutableStateOf(false) }
    var confirmingRemoval by rememberSaveable(productId) { mutableStateOf(false) }
    val detailScroll = rememberScrollState()

    Column(
        modifier = Modifier.fillMaxSize().background(colors.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(color = colors.surface, contentColor = colors.onSurface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                }
                Text(
                    "Detalle del repuesto",
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium
                )
                if (workshop || isReference) {
                    Spacer(Modifier.width(48.dp))
                } else {
                    IconButton(onClick = onOpenCart) {
                        BadgedBox(badge = {
                            if (cartCount > 0) {
                                Badge(containerColor = colors.primary, contentColor = colors.onPrimary) {
                                    Text(if (cartCount > 99) "99+" else cartCount.toString())
                                }
                            }
                        }) {
                            Icon(Icons.Outlined.ShoppingCart, contentDescription = "Abrir carrito")
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)

        if (product == null) {
            val sync = state.syncStatus(OnlineResource.CATALOG)
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
            ) {
                if (sync.waitingForFirstData) CircularProgressIndicator()
                Text(
                    when {
                        sync.waitingForFirstData -> "Cargando el repuesto…"
                        sync.unavailable -> "No pudimos consultar el repuesto."
                        else -> "Este repuesto ya no está disponible."
                    },
                    textAlign = TextAlign.Center
                )
                if (sync.unavailable) TextButton(onClick = vm::refresh) { Text("Reintentar") }
            }
            return@Column
        }

        val photo: @Composable (Modifier, Modifier) -> Unit = { frame, image ->
            Surface(
                modifier = frame,
                color = EdMotorPhotoMatte,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, colors.outlineVariant)
            ) {
                Box(image) {
                    OnlineProductPhoto(
                        vm,
                        product.displayPhotoUrl,
                        Modifier.matchParentSize().padding(8.dp)
                            .semantics { contentDescription = "Foto de ${product.name}" },
                        referenceDrawable = referenceCatalogImage(product.id)
                    )
                    if (!isReference && product.stock > 0 && product.currentPriceCop < product.priceCop) {
                        DetailStockBadge("Oferta", Modifier.align(Alignment.TopStart))
                    }
                    if (!workshop && !isReference) {
                        OnlineFavoriteButton(
                            product.name,
                            product.id in state.favoriteProductIds,
                            { vm.toggleFavorite(product.id) },
                            Modifier.align(Alignment.TopEnd).padding(6.dp)
                        )
                    }
                }
            }
        }
        val actions: @Composable () -> Unit = {
            if (!isReference) {
                ProductDetailFooter(
                    product = product,
                    state = state,
                    quantity = quantity,
                    workshop = workshop,
                    onAdd = { vm.addToCart(product.id) },
                    onRemove = { vm.removeFromCart(product.id) },
                    onEdit = { editing = true },
                    onDeactivate = { confirmingRemoval = true }
                )
            }
        }
        val details: @Composable (Boolean) -> Unit = { includePhoto ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    product.category,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary
                )
                Text(
                    product.name,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall
                )
                if (!isReference) OnlineProductRating(product, detailed = true)
            }

            DetailPricing(product, isReference)

            if (includePhoto) {
                photo(
                    Modifier,
                    Modifier.fillMaxWidth().heightIn(min = 150.dp, max = 208.dp).aspectRatio(1.9f)
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, colors.outlineVariant),
                color = colors.surface
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (product.description.isNotBlank()) {
                        Text("Descripción", style = MaterialTheme.typography.titleMedium)
                        Text(
                            product.description,
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    supplierProductPage(product.supplierPageUrl)?.let { supplierPage ->
                        TextButton(onClick = {
                            try {
                                uriHandler.openUri(supplierPage.toString())
                            } catch (_: IllegalArgumentException) {
                                vm.showExternalLinkError()
                            }
                        }) {
                            Text("Ver ficha y fotos del proveedor", Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                    if (!isReference) {
                        if (product.description.isNotBlank() || product.supplierPageUrl != null) {
                            HorizontalDivider(color = colors.outlineVariant)
                        }
                        DetailInformation("Referencia", "REF-${product.id}")
                    }
                }
            }
        }

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val split = maxWidth >= 600.dp && maxWidth > maxHeight
            val fixedActions = maxHeight >= 170.dp
            val content: @Composable (Modifier, Boolean) -> Unit = { modifier, includePhoto ->
                Column(modifier) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(detailScroll)
                            .padding(
                                horizontal = if (split) 0.dp else 16.dp,
                                vertical = if (split) 0.dp else 16.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        details(includePhoto)
                        if (!fixedActions) actions()
                    }
                    if (fixedActions) actions()
                }
            }
            if (split) {
                Row(
                    Modifier.widthIn(max = 1080.dp).fillMaxWidth().fillMaxHeight()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    photo(Modifier.weight(0.42f).fillMaxHeight(), Modifier.fillMaxSize())
                    content(Modifier.weight(0.58f).fillMaxHeight(), false)
                }
            } else {
                content(Modifier.widthIn(max = 680.dp).fillMaxWidth().fillMaxHeight(), true)
            }
        }

        if (workshop && editing) {
            OnlineProductEditor(vm, state, product, onDismiss = { editing = false })
        }
        if (workshop && confirmingRemoval) {
            EdMotorBottomSheet(
                onDismissRequest = { confirmingRemoval = false },
                title = { Text("Desactivar repuesto") },
                text = { Text("${product.name} dejará de estar disponible en el catálogo.") },
                confirmButton = {
                    Button(
                        onClick = {
                            confirmingRemoval = false
                            vm.deleteProduct(product, onDeleted = onBack)
                        },
                        enabled = !state.busy
                    ) { Text("Desactivar") }
                },
                dismissButton = { TextButton(onClick = { confirmingRemoval = false }) { Text("Volver") } }
            )
        }
    }
}

@Composable
private fun DetailPricing(product: OnlineProduct, isReference: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, colors.outlineVariant),
        color = colors.surface
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                Modifier.weight(1f).widthIn(min = 132.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    if (isReference || (product.supplierPageUrl != null && product.stock == 0)) {
                        "Precio de referencia"
                    } else "Precio",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant
                )
                OnlineProductPrice(product, prominent = true)
            }
            OnlineStockQuantity(
                stock = product.stock,
                isReference = isReference,
                modifier = Modifier.weight(1f).widthIn(min = 132.dp)
            )
        }
    }
}

@Composable
private fun ProductDetailFooter(
    product: OnlineProduct,
    state: OnlineState,
    quantity: Int,
    workshop: Boolean,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    onEdit: () -> Unit,
    onDeactivate: () -> Unit
) {
    if (!workshop && quantity == 0 && product.stock <= 0) return

    val colors = MaterialTheme.colorScheme
    val enabled = !state.busy && state.pendingOrder == null
    val canAdd = enabled && quantity < product.stock
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (workshop) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onEdit,
                            enabled = !state.busy,
                            modifier = Modifier.weight(1f).widthIn(min = 132.dp)
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Editar")
                        }
                        TextButton(
                            onClick = onDeactivate,
                            enabled = !state.busy,
                            modifier = Modifier.weight(1f).widthIn(min = 132.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.error)
                        ) {
                            Text("Desactivar")
                        }
                    }
                    return@Column
                }
                if (quantity > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("En tu carrito", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Box(Modifier.width(148.dp)) {
                            OnlineCatalogQuantityControls(
                                name = product.name,
                                quantity = quantity,
                                canAdd = canAdd,
                                canRemove = enabled && quantity > 0,
                                onAdd = onAdd,
                                onRemove = onRemove
                            )
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onAdd()
                        },
                        enabled = canAdd,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Agregar al carrito")
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailStockBadge(label: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.padding(12.dp),
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
        shape = MaterialTheme.shapes.extraSmall
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun DetailInformation(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}
