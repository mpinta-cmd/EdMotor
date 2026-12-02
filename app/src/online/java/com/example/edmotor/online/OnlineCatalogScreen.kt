package com.example.edmotor.online

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity
import com.example.edmotor.data.FAVORITES_FILTER_KEY
import com.example.edmotor.data.catalogCategoryFilterKey
import com.example.edmotor.data.categoryList
import com.example.edmotor.data.productList
import com.example.edmotor.model.Category
import com.example.edmotor.model.UserRole
import com.example.edmotor.ui.components.CategoryBadge
import com.example.edmotor.ui.components.EdMotorBottomSheet
import com.example.edmotor.ui.components.EdMotorStatusTone
import com.example.edmotor.ui.components.isEdMotorWideWindow
import com.example.edmotor.ui.components.ProductImage
import com.example.edmotor.ui.components.ProductImageChoice
import com.example.edmotor.ui.components.ProductImagePicker
import com.example.edmotor.ui.components.StockAdjustmentDialog
import com.example.edmotor.ui.components.edMotorStatusColors
import com.example.edmotor.ui.screens.CatalogCover
import com.example.edmotor.ui.theme.EdMotorPhotoMatte
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.RoundingMode
import java.text.Collator
import java.text.NumberFormat
import java.util.Locale

private val localeColombia = Locale("es", "CO")
private val catalogCardPadding = 12.dp
private val customerCatalogPhotoHeight = 104.dp

internal val OnlineProduct.currentPriceCop: Long
    get() = promotionPriceCop?.takeIf { it in 1 until priceCop } ?: priceCop

internal fun onlinePrice(price: Number): String =
    "\$" + NumberFormat.getIntegerInstance(localeColombia).format(price)

@Composable
internal fun OnlineCatalogScreen(
    vm: OnlineViewModel,
    state: OnlineState,
    onAddToCart: (Long) -> Unit,
    onRemoveFromCart: (Long) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    voiceSearch: OnlineVoiceSearchState,
    barsTarget: MutableFloatState,
    barsProgress: State<Float>,
    bottomBarHeight: IntState,
    onReviewOrder: () -> Unit,
    onOpenProduct: (Long) -> Unit,
    onOpenOrders: () -> Unit = {},
    onOpenAppointments: () -> Unit = {}
) {
    val workshop = state.user?.role == UserRole.WORKSHOP.name
    val cart = state.cart
    val pending = state.pendingOrder != null
    val query = voiceSearch.query.trim()
    val gridState = rememberLazyGridState()
    val categoryRowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var chosenCategory by rememberSaveable { mutableStateOf<String?>(null) }
    val hasFavorites = remember(state.products, state.favoriteProductIds) {
        state.products.any { it.id in state.favoriteProductIds }
    }
    var previouslyHadFavorites by rememberSaveable { mutableStateOf(hasFavorites) }
    val selectedCategory = chosenCategory.takeUnless { it == FAVORITES_FILTER_KEY && !hasFavorites }
    var selectedVehicleBrand by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedVehicleModel by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedYear by rememberSaveable { mutableStateOf<Int?>(null) }
    var availableOnly by rememberSaveable { mutableStateOf(false) }
    val selectedVehicle = selectedVehicleBrand?.let { brand ->
        selectedVehicleModel?.let { model -> CatalogVehicle(brand, model) }
    }
    val filters = arrayListOf(
        query, selectedCategory.orEmpty(), selectedVehicleBrand.orEmpty(), selectedVehicleModel.orEmpty(),
        selectedYear?.toString().orEmpty(), availableOnly.toString()
    )
    var appliedFilters by rememberSaveable { mutableStateOf(filters) }
    var showingEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<OnlineProduct?>(null) }
    var stockAdjustmentId by rememberSaveable { mutableStateOf<Long?>(null) }
    var increasingStock by rememberSaveable { mutableStateOf(true) }
    val hasFilters = query.isNotEmpty() || selectedCategory != null || selectedVehicle != null ||
        selectedYear != null || availableOnly
    val categories = remember(state.products) {
        (categoryList + state.products.map { Category(emoji = "", nombre = it.category) })
            .distinctBy { catalogCategoryFilterKey(it.nombre) }
    }
    val indexedProducts = remember(state.products) { indexCatalogProducts(state.products) }
    val vehicles = remember(indexedProducts) {
        indexedProducts.flatMap { it.vehicles }.distinct()
            .sortedWith(compareBy<CatalogVehicle> { it.brand }.thenBy { it.model })
    }
    val years = remember(indexedProducts, selectedVehicle) {
        indexedProducts.flatMap { it.yearsFor(selectedVehicle) }.distinct().sortedDescending()
    }
    val products = remember(filters, indexedProducts, state.favoriteProductIds) {
        val terms = catalogSearchTerms(query)
        val alphabet = Collator.getInstance(localeColombia).apply { strength = Collator.PRIMARY }
        indexedProducts.filter { entry ->
            val product = entry.product
            val matchesCategory = when (selectedCategory) {
                null -> true
                FAVORITES_FILTER_KEY -> product.id in state.favoriteProductIds
                else -> catalogCategoryFilterKey(product.category) == selectedCategory
            }
            matchesCategory && entry.matchesWords(terms) && entry.matchesVehicle(selectedVehicle, selectedYear) &&
                (!availableOnly || (product.id > 0 && product.stock > 0))
        }.map { it.product }.sortedWith(
            compareByDescending<OnlineProduct> { it.currentPriceCop < it.priceCop }
                .thenComparator { first, second -> alphabet.compare(first.name, second.name) }
                .thenBy { it.id }
        )
    }
    val selectedCategoryName = categories.firstOrNull { catalogCategoryFilterKey(it.nombre) == selectedCategory }?.nombre
    val catalogTitle = when {
        selectedCategory == FAVORITES_FILTER_KEY -> "Favoritos"
        selectedCategoryName != null -> selectedCategoryName
        hasFilters -> "Resultados"
        workshop -> "Inventario de repuestos"
        else -> "Catálogo de repuestos"
    }

    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val wideWindow = isEdMotorWideWindow()
    val shortLandscape = wideWindow && configuration.screenHeightDp < 480
    val keyboardVisible = WindowInsets.ime.getBottom(density) > 0
    val keepSearchVisible = keyboardVisible || voiceSearch.isListening
    val atCatalogStart by remember(gridState) { derivedStateOf { !gridState.canScrollBackward } }
    val categoriesAtStart by remember(categoryRowState) { derivedStateOf { !categoryRowState.canScrollBackward } }
    val latestKeepSearchVisible by rememberUpdatedState(keepSearchVisible)
    val canHideBars by rememberUpdatedState(products.size > 2)
    val motion = remember(density) {
        with(density) { OnlineCatalogScrollMotion(travelPx = 108.dp.toPx(), flingVelocityPx = 360.dp.toPx()) }
    }
    val topBarHeight = remember { mutableIntStateOf(0) }
    val minimumRowHeightPx = with(density) {
        (if (workshop) catalogCardPadding * 2 else customerCatalogPhotoHeight).roundToPx()
    }
    val marginPx = with(density) { 16.dp.roundToPx() }
    val catalogScroll = remember(gridState, motion, barsTarget, bottomBarHeight, minimumRowHeightPx, marginPx, wideWindow) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && !latestKeepSearchVisible) {
                    val fraction = barsTarget.floatValue
                    val navigationHeight = if (wideWindow) 0 else bottomBarHeight.intValue
                    val canBeginHiding = consumed.y < 0f && gridState.canScrollForward &&
                        topBarHeight.intValue > 0 && (wideWindow || navigationHeight > 0) &&
                        gridState.layoutInfo.hasRoomToHideBars(
                            minimumRowHeightPx,
                            topBarHeight.intValue + navigationHeight + marginPx
                        )
                    barsTarget.floatValue = motion.drag(
                        fraction = fraction,
                        consumedY = consumed.y,
                        availableY = available.y,
                        canHide = canHideBars && (fraction > 0f || canBeginHiding)
                    )
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!latestKeepSearchVisible) {
                    barsTarget.floatValue = motion.settle(barsTarget.floatValue, available.y)
                }
                return Velocity.Zero
            }
        }
    }
    LaunchedEffect(chosenCategory, hasFavorites) {
        if (hasFavorites && !previouslyHadFavorites) categoryRowState.scrollToItem(0)
        previouslyHadFavorites = hasFavorites
        if (!hasFavorites && chosenCategory == FAVORITES_FILTER_KEY) chosenCategory = null
    }
    LaunchedEffect(atCatalogStart, keepSearchVisible, products.size <= 2, wideWindow) {
        if (atCatalogStart || keepSearchVisible || products.size <= 2) {
            barsTarget.floatValue = 0f
            motion.reset()
        }
    }
    val scrolling = gridState.isScrollInProgress
    LaunchedEffect(scrolling) {
        if (!scrolling) barsTarget.floatValue = motion.settle(barsTarget.floatValue)
    }
    LaunchedEffect(filters) {
        if (filters != appliedFilters) {
            barsTarget.floatValue = 0f
            motion.reset()
            gridState.scrollToItem(0)
            appliedFilters = filters
        }
    }

    fun resetCatalog() {
        voiceSearch.editQuery("")
        chosenCategory = null
        selectedVehicleBrand = null
        selectedVehicleModel = null
        selectedYear = null
        availableOnly = false
        barsTarget.floatValue = 0f
        motion.reset()
        scope.launch {
            if (!hasFilters) gridState.scrollToItem(0)
            categoryRowState.scrollToItem(0)
        }
    }
    BackHandler(
        enabled = !keyboardVisible &&
            (hasFilters || voiceSearch.query.isNotEmpty() || voiceSearch.isListening || !atCatalogStart || !categoriesAtStart),
        onBack = ::resetCatalog
    )

    val refinements: @Composable (Modifier) -> Unit = { modifier ->
        OnlineCatalogRefinementFilters(
            vehicles = vehicles,
            years = years,
            selectedVehicle = selectedVehicle,
            selectedYear = selectedYear,
            availableOnly = availableOnly,
            onSelectVehicle = { vehicle ->
                selectedVehicleBrand = vehicle?.brand
                selectedVehicleModel = vehicle?.model
                if (selectedYear != null && indexedProducts.none { it.matchesVehicle(vehicle, selectedYear) }) {
                    selectedYear = null
                }
            },
            onSelectYear = { selectedYear = it },
            onAvailableOnlyChange = { availableOnly = it },
            modifier = modifier
        )
    }
    val largeText = density.fontScale > 1.4f
    val ownerFabExpanded by remember { derivedStateOf { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset < 120 } }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        OnlineCatalogSlidingBar(
            barsProgress,
            atTop = true,
            onExpandedHeightChanged = { topBarHeight.intValue = it }
        ) {
            Column(
                Modifier.widthIn(max = 1240.dp).fillMaxWidth().padding(top = if (shortLandscape) 2.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (workshop || shortLandscape) 6.dp else 9.dp)
            ) {
                if (shortLandscape) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val filtersWidth = minOf(360.dp, maxWidth * 0.54f)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.weight(1f).padding(
                                    start = 16.dp,
                                    end = if (workshop || keyboardVisible) 16.dp else 0.dp
                                )
                            ) { OnlineVoiceSearchField(voiceSearch) }
                            if (!workshop && !keyboardVisible) {
                                refinements(Modifier.width(filtersWidth))
                            }
                        }
                    }
                } else {
                    Box(Modifier.padding(horizontal = 16.dp)) { OnlineVoiceSearchField(voiceSearch) }
                }
                if (shortLandscape && !keyboardVisible) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        OnlineCatalogCategoryFilters(
                            categories, selectedCategory, hasFavorites, categoryRowState, Modifier.weight(1f)
                        ) { chosenCategory = it }
                        OnlineCatalogResultCount(
                            products.size,
                            Modifier.padding(start = 12.dp, end = 16.dp).semantics { heading() }
                        )
                    }
                } else if (!shortLandscape) {
                    OnlineCatalogCategoryFilters(categories, selectedCategory, hasFavorites, categoryRowState) { chosenCategory = it }
                }
                if (!workshop && !shortLandscape) refinements(Modifier)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(
                when {
                    shortLandscape && largeText -> 360.dp
                    shortLandscape -> 264.dp
                    wideWindow && largeText -> 270.dp
                    wideWindow -> 190.dp
                    largeText -> 230.dp
                    else -> 155.dp
                }
            ),
            state = gridState,
            modifier = Modifier.weight(1f).widthIn(max = 1240.dp).fillMaxWidth().nestedScroll(catalogScroll),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = if (workshop || shortLandscape) 8.dp else 14.dp,
                bottom = if (workshop) 96.dp else 16.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (workshop && !hasFilters) {
                item(key = "owner-day-summary", span = { GridItemSpan(maxLineSpan) }) {
                    OnlineOwnerDaySummaryCard(
                        summary = ownerDaySummary(
                            orders = state.orders,
                            appointments = state.appointments,
                            zone = onlineWorkshopTimeZone,
                            nowMillis = System.currentTimeMillis()
                        ),
                        onOpenOrders = onOpenOrders,
                        onOpenAppointments = onOpenAppointments
                    )
                }
            }
            if (!hasFilters && workshop && !shortLandscape) {
                item(key = "catalog-cover", span = { GridItemSpan(maxLineSpan) }) {
                    CatalogCover(isWorkshop = true) {
                        scope.launch { gridState.animateScrollToItem(1) }
                    }
                }
            }
            // El taller agrega repuestos desde el botón flotante de la esquina inferior derecha.
            if (!workshop && pending) {
                item(key = "catalog-pending", span = { GridItemSpan(maxLineSpan) }) {
                    OutlinedButton(onClick = onReviewOrder, modifier = Modifier.fillMaxWidth()) {
                        Text("Revisar envío pendiente")
                    }
                }
            }
            if (!shortLandscape) {
                item(key = "catalog-count", span = { GridItemSpan(maxLineSpan) }) {
                    OnlineCatalogResults(catalogTitle, products.size)
                }
            }
            if (products.isEmpty() && (state.products.isNotEmpty() || state.syncStatus(OnlineResource.CATALOG).loaded)) {
                item(key = "catalog-empty", span = { GridItemSpan(maxLineSpan) }) {
                    val message = when {
                        availableOnly && state.hasReferenceCatalog -> "Conéctate para verificar las existencias del taller."
                        hasFilters -> "No encontramos repuestos con esos filtros."
                        else -> "Todavía no hay repuestos en el catálogo."
                    }
                    CatalogEmptyState(message, if (hasFilters) ::resetCatalog else null)
                }
            }
            val showRatingLine = products.any { it.id > 0 && it.ratingCount > 0 }
            gridItems(products, key = { it.id }) { product ->
                OnlineProductCard(
                    vm = vm,
                    product = product,
                    workshop = workshop,
                    horizontal = shortLandscape,
                    showRatingLine = showRatingLine,
                    quantity = cart[product.id] ?: 0,
                    busy = state.busy || pending,
                    isFavorite = product.id in state.favoriteProductIds,
                    onOpen = { onOpenProduct(product.id) },
                    onAdd = { onAddToCart(product.id) },
                    onRemove = { onRemoveFromCart(product.id) },
                    onToggleFavorite = { onToggleFavorite(product.id) },
                    onEdit = { editing = product; showingEditor = true },
                    onAdjustStock = { increase ->
                        stockAdjustmentId = product.id
                        increasingStock = increase
                    }
                )
            }
        }
    }
    if (workshop && !state.hasReferenceCatalog) {
        OwnerAddProductFab(
            visible = !keyboardVisible && !showingEditor,
            expanded = ownerFabExpanded,
            enabled = !state.busy,
            onClick = { editing = null; showingEditor = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp)
        )
    }
    }

    OnlineVoiceSearchDialogs(voiceSearch)

    if (workshop && showingEditor) {
        OnlineProductEditor(
            vm = vm,
            state = state,
            product = editing,
            onDismiss = { showingEditor = false }
        )
    }

    val adjusting = state.products.firstOrNull { it.id == stockAdjustmentId }
    if (workshop && adjusting != null) {
        StockAdjustmentDialog(
            productName = adjusting.name,
            currentStock = adjusting.stock,
            increase = increasingStock,
            onDismiss = { stockAdjustmentId = null },
            onConfirm = { amount ->
                vm.adjustInventoryStock(adjusting.id, if (increasingStock) amount else -amount)
                stockAdjustmentId = null
            }
        )
    }

}

private fun LazyGridLayoutInfo.hasRoomToHideBars(minimumRowHeightPx: Int, expansionPx: Int): Boolean {
    val lastMeasuredIndex = visibleItemsInfo.maxOfOrNull { it.index } ?: return false
    return catalogHasSpaceToHideBars(
        measuredBottomPx = visibleItemsInfo.maxOf { it.offset.y + it.size.height },
        viewportEndPx = viewportEndOffset,
        unseenItems = totalItemsCount - lastMeasuredIndex - 1,
        columns = maxSpan,
        minimumRowHeightPx = minimumRowHeightPx,
        expansionPx = expansionPx
    )
}

@Composable
private fun OnlineCatalogCategoryFilters(
    categories: List<Category>,
    selection: String?,
    hasFavorites: Boolean,
    state: LazyListState,
    modifier: Modifier = Modifier,
    onSelect: (String?) -> Unit
) {
    LazyRow(
        state = state,
        modifier = modifier.fillMaxWidth().selectableGroup(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        item(key = "filters:all") {
            CategoryBadge(Category("", "Todos"), selection == null, { onSelect(null) }, Icons.Outlined.GridView)
        }
        if (hasFavorites) {
            item(key = FAVORITES_FILTER_KEY) {
                CategoryBadge(
                    Category("", "Favoritos"),
                    selection == FAVORITES_FILTER_KEY,
                    { onSelect(FAVORITES_FILTER_KEY) },
                    Icons.Outlined.FavoriteBorder
                )
            }
        }
        items(categories, key = { catalogCategoryFilterKey(it.nombre) }) { category ->
            val key = catalogCategoryFilterKey(category.nombre)
            CategoryBadge(category.copy(emoji = ""), selection == key, { onSelect(key) })
        }
    }
}

@Composable
private fun OnlineCatalogResults(title: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        OnlineCatalogResultCount(count)
    }
}

@Composable
private fun OnlineCatalogResultCount(count: Int, modifier: Modifier = Modifier) {
    Text(
        if (count == 1) "1 repuesto" else "$count repuestos",
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End
    )
}

@Composable
private fun CatalogEmptyState(message: String, reset: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.primary)
            Text(message, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            if (reset != null) TextButton(onClick = reset) { Text("Ver todos los repuestos") }
        }
    }
}

@Composable
internal fun OnlineFavoriteButton(
    name: String,
    isFavorite: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    IconButton(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggle()
        },
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier.size(34.dp),
            color = colors.surface,
            contentColor = if (isFavorite) colors.primary else colors.onSurface,
            shape = CircleShape,
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Icon(
                if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = if (isFavorite) "Quitar $name de favoritos" else "Agregar $name a favoritos",
                modifier = Modifier.padding(8.dp)
            )
        }
    }
}

@Composable
private fun OnlineProductCard(
    vm: OnlineViewModel,
    product: OnlineProduct,
    workshop: Boolean,
    horizontal: Boolean,
    showRatingLine: Boolean,
    quantity: Int,
    busy: Boolean,
    isFavorite: Boolean,
    onOpen: () -> Unit,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onAdjustStock: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isReference = product.id < 0L
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        val photo: @Composable (Modifier) -> Unit = { modifier ->
            Box(Modifier.padding(start = 6.dp, end = if (horizontal) 0.dp else 6.dp, top = 6.dp)) {
                OnlineProductPhoto(
                    vm,
                    product.displayPhotoUrl,
                    modifier,
                    referenceDrawable = referenceCatalogImage(product.id)
                )
                if (!isReference) {
                    OnlineFavoriteButton(product.name, isFavorite, onToggleFavorite, Modifier.align(Alignment.TopEnd))
                }
                if (workshop && !isReference) {
                    OwnerStockBadge(product.stock, Modifier.align(Alignment.TopStart).padding(6.dp))
                }
                if (!isReference && product.currentPriceCop < product.priceCop) {
                    Surface(
                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                        shape = MaterialTheme.shapes.small,
                        color = colors.secondaryContainer,
                        contentColor = colors.onSecondaryContainer
                    ) {
                        Text("Oferta", Modifier.padding(horizontal = 7.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        val details: @Composable (Modifier) -> Unit = { modifier ->
            Column(
                modifier.padding(start = catalogCardPadding, end = catalogCardPadding, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (horizontal) 3.dp else 5.dp)
            ) {
                Text(
                    product.name,
                    style = MaterialTheme.typography.titleSmall,
                    minLines = if (horizontal) 1 else 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (workshop) {
                    Text(product.category, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
                OnlineProductPrice(product)
                if (!workshop || isReference) CatalogAvailability(product.stock, isReference)
                if (!isReference && showRatingLine) {
                    val labelLineHeight = MaterialTheme.typography.labelMedium.lineHeight
                    val ratingLineHeight = maxOf(16.dp, with(LocalDensity.current) { labelLineHeight.toDp() })
                    Box(Modifier.heightIn(min = ratingLineHeight)) {
                        OnlineProductRating(product)
                    }
                }
                if (workshop && product.description.isNotBlank()) {
                    Text(
                        product.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isReference) {
                    if (workshop) {
                        OwnerInventoryStepper(
                            name = product.name,
                            stock = product.stock,
                            canAdd = !busy && product.stock < Int.MAX_VALUE,
                            canRemove = !busy && product.stock > 0,
                            onAdd = { onAdjustStock(true) },
                            onRemove = { onAdjustStock(false) }
                        )
                        FilledTonalButton(
                            onClick = onEdit,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.surfaceContainerHighest,
                                contentColor = colors.primary
                            ),
                            border = BorderStroke(1.dp, colors.primary.copy(alpha = .35f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Editar", fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        OnlineCatalogCartControls(product, quantity, enabled = !busy, onAdd = onAdd, onRemove = onRemove)
                    }
                }
            }
        }
        if (horizontal) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                photo(Modifier.size(width = 86.dp, height = 96.dp))
                details(Modifier.weight(1f))
            }
        } else {
            Column {
                photo(
                    Modifier.fillMaxWidth().then(
                        if (workshop) Modifier.aspectRatio(4f / 3f) else Modifier.height(customerCatalogPhotoHeight)
                    )
                )
                details(Modifier)
            }
        }
    }
}

@Composable
private fun CatalogAvailability(stock: Int, isReference: Boolean) {
    val colors = MaterialTheme.colorScheme
    val statusColor = when {
        isReference -> colors.onSurfaceVariant
        stock <= 0 -> colors.error
        else -> edMotorStatusColors(EdMotorStatusTone.SUCCESS).second
    }
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        if (isReference) {
            Text("Cantidad de referencia", style = MaterialTheme.typography.labelSmall, color = statusColor)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(statusColor, CircleShape))
            Text(stockQuantityText(stock), style = MaterialTheme.typography.labelMedium, color = statusColor)
        }
    }
}

@Composable
private fun OnlineCatalogCartControls(
    product: OnlineProduct,
    quantity: Int,
    enabled: Boolean,
    onAdd: () -> Unit,
    onRemove: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val canAdd = enabled && quantity < product.stock
    if (quantity == 0) {
        Button(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onAdd()
            },
            enabled = canAdd,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = MaterialTheme.shapes.medium,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Icon(Icons.Outlined.AddShoppingCart, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(4.dp))
            Text("Agregar")
        }
        return
    }

    OnlineCatalogQuantityControls(
        name = product.name,
        quantity = quantity,
        canAdd = canAdd,
        canRemove = enabled,
        onAdd = onAdd,
        onRemove = onRemove
    )
}

@Composable
internal fun OnlineCatalogQuantityControls(
    name: String,
    quantity: Int,
    canAdd: Boolean,
    canRemove: Boolean,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    isInventory: Boolean = false
) {
    val haptics = LocalHapticFeedback.current
    val label = if (isInventory) "stock" else "cantidad"
    val description = if (isInventory) "Existencias: $quantity" else "Cantidad en carrito: $quantity"
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onRemove()
            },
            enabled = canRemove,
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Outlined.Remove, contentDescription = "Disminuir $label de $name")
        }
        Text(
            text = quantity.toString(),
            modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        FilledIconButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onAdd()
            },
            enabled = canAdd,
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Outlined.Add, contentDescription = "Aumentar $label de $name")
        }
    }
}

internal fun stockQuantityText(stock: Int): String = when {
    stock <= 0 -> "0 unidades · Agotado"
    stock == 1 -> "1 unidad"
    else -> "$stock unidades"
}

@Composable
internal fun OnlineStockQuantity(stock: Int, isReference: Boolean, modifier: Modifier = Modifier) {
    val tone = when {
        isReference -> EdMotorStatusTone.NEUTRAL
        stock <= 0 -> EdMotorStatusTone.ERROR
        else -> EdMotorStatusTone.SUCCESS
    }
    val (background, foreground) = edMotorStatusColors(tone)
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = background,
        contentColor = foreground
    ) {
        Column(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                if (isReference) "Cantidad de referencia" else "Cantidad disponible",
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                stockQuantityText(stock),
                style = MaterialTheme.typography.titleSmall
            )
        }
    }
}

@Composable
internal fun OnlineProductRating(product: OnlineProduct, detailed: Boolean = false) {
    val average = product.averageRating?.takeIf { it in 1.0..5.0 } ?: return
    val count = product.ratingCount.takeIf { it > 0L } ?: return
    val score = remember(average) {
        NumberFormat.getNumberInstance(localeColombia).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
            roundingMode = RoundingMode.HALF_UP
        }.format(average)
    }
    val quantity = remember(count) { NumberFormat.getIntegerInstance(localeColombia).format(count) }
    val votes = if (count == 1L) "$quantity calificación" else "$quantity calificaciones"
    val text = if (detailed) "$score de 5 · $votes" else "$score ($quantity)"
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = "$score de 5 estrellas, $votes" },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Star, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
internal fun OnlineProductPrice(product: OnlineProduct, prominent: Boolean = false) {
    Column {
        Text(
            onlinePrice(product.currentPriceCop),
            style = if (prominent) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold
        )
        if (product.currentPriceCop < product.priceCop) {
            Text(
                onlinePrice(product.priceCop),
                textDecoration = TextDecoration.LineThrough,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
internal fun OnlineProductEditor(
    vm: OnlineViewModel,
    state: OnlineState,
    product: OnlineProduct?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var name by rememberSaveable(product?.id) { mutableStateOf(product?.name.orEmpty()) }
    var description by rememberSaveable(product?.id) { mutableStateOf(product?.description.orEmpty()) }
    var category by rememberSaveable(product?.id) { mutableStateOf(product?.category.orEmpty()) }
    var price by rememberSaveable(product?.id) { mutableStateOf(product?.priceCop?.toString().orEmpty()) }
    var promotion by rememberSaveable(product?.id) { mutableStateOf(product?.promotionPriceCop?.toString().orEmpty()) }
    var stock by rememberSaveable(product?.id) { mutableStateOf(product?.stock?.toString() ?: "0") }
    var imagePath by rememberSaveable(product?.id) { mutableStateOf(product?.imagePath) }
    var stagedImage by rememberSaveable(product?.id) { mutableStateOf<String?>(null) }
    var stagedResource by rememberSaveable(product?.id) { mutableStateOf(0) }
    var showLibrary by rememberSaveable(product?.id) { mutableStateOf(false) }
    var submitted by rememberSaveable(product?.id) { mutableStateOf(false) }
    var formError by rememberSaveable(product?.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(state.message) {
        val error = state.message?.takeIf { submitted && it.isError }
        if (error != null) {
            formError = error.text
            submitted = false
        }
    }
    val devicePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            stagedImage = uri.toString()
            stagedResource = 0
            formError = null
        }
    }

    fun submit() {
        val priceCop = price.toLongOrNull()
        val promoCop = promotion.toLongOrNull()
        val stockCount = stock.toIntOrNull()
        formError = when {
            name.trim().length < 3 -> "Indica un nombre de al menos tres caracteres."
            category.trim().length < 2 -> "Indica una categoría de al menos dos caracteres."
            description.isBlank() -> "Describe el repuesto."
            priceCop == null || priceCop <= 0 -> "Indica un precio en pesos mayor que cero."
            promotion.isNotBlank() && (promoCop == null || promoCop !in 1 until priceCop) ->
                "El precio de oferta debe ser menor que el precio normal."
            stockCount == null || stockCount < 0 -> "Indica una cantidad de existencias válida."
            else -> null
        }
        if (formError != null || priceCop == null || stockCount == null) return
        val draft = OnlineProductDraft(
            name = name.trim(),
            description = description.trim(),
            category = category.trim(),
            priceCop = priceCop,
            promotionPriceCop = promoCop,
            stock = stockCount,
            imagePath = imagePath
        )
        submitted = true
        val uri = stagedImage?.let(Uri::parse)
        if (uri == null) {
            vm.saveProduct(draft, product, onSaved = onDismiss)
        } else {
            vm.uploadImage(uri) { path ->
                imagePath = path
                stagedImage = null
                stagedResource = 0
                vm.saveProduct(draft.copy(imagePath = path), product, onSaved = onDismiss)
            }
        }
    }

    EdMotorBottomSheet(
        onDismissRequest = { if (!state.busy) onDismiss() },
        dismissEnabled = !state.busy,
        errorMessage = formError,
        title = { Text(if (product == null) "Registrar repuesto" else "Editar repuesto") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Datos del repuesto",
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OnlineProductField(name, { name = it.take(180) }, "Nombre", !state.busy)
                OnlineProductField(category, { category = it.take(100) }, "Categoría", !state.busy)
                OnlineProductField(description, { description = it.take(4000) }, "Descripción", !state.busy, multiline = true)
                Text(
                    "Precio y existencias",
                    modifier = Modifier.padding(top = 6.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OnlineProductField(price, { price = it.filter(Char::isDigit).take(19) }, "Precio (COP)", !state.busy, number = true)
                OnlineProductField(promotion, { promotion = it.filter(Char::isDigit).take(19) }, "Precio de oferta (opcional)", !state.busy, number = true)
                OnlineProductField(stock, { stock = it.filter(Char::isDigit).take(10) }, "Existencias", !state.busy, number = true)

                Text(
                    "Foto del repuesto",
                    modifier = Modifier.padding(top = 6.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (stagedImage != null) {
                    ProductImage(
                        imageUri = stagedImage,
                        imageRes = stagedResource,
                        contentDescription = "Foto seleccionada",
                        modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f)
                    )
                } else if (imagePath != null) {
                    OnlineProductPhoto(vm, imagePath, Modifier.fillMaxWidth().aspectRatio(4f / 3f))
                }
                OutlinedButton(
                    onClick = { devicePicker.launch(arrayOf("image/jpeg", "image/png", "image/webp")) },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Elegir foto de mi dispositivo")
                }
                OutlinedButton(
                    onClick = { showLibrary = true },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Elegir imágenes previamente cargadas")
                }
                if (stagedImage != null || imagePath != null) {
                    TextButton(
                        enabled = !state.busy,
                        onClick = { stagedImage = null; stagedResource = 0; imagePath = null }
                    ) { Text("Quitar foto") }
                }
            }
        },
        confirmButton = {
            Button(onClick = ::submit, enabled = !state.busy) {
                Text(
                    when {
                        state.busy -> "Guardando…"
                        product == null -> "Registrar Repuesto"
                        else -> "Guardar cambios"
                    }
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !state.busy) { Text("Volver") } }
    )

    if (showLibrary) {
        val catalogImages = remember {
            productList.filter { it.imageRes > 0 }.distinctBy { it.imageRes }
                .map { ProductImageChoice(it.name, it.imageRes) }
        }
        ProductImagePicker(
            previousPhotos = emptyList(),
            catalogImages = catalogImages,
            selectedImageRes = stagedResource,
            selectedImageUri = null,
            onDismiss = { showLibrary = false },
            onSelect = { choice ->
                stagedResource = choice.imageRes
                stagedImage = Uri.Builder()
                    .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
                    .authority(context.packageName)
                    .appendPath(choice.imageRes.toString())
                    .build().toString()
                formError = null
                showLibrary = false
            }
        )
    }
}

@Composable
private fun OnlineProductField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    number: Boolean = false,
    multiline: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        singleLine = !multiline,
        minLines = if (multiline) 2 else 1,
        maxLines = if (multiline) 4 else 1
    )
}

@Composable
internal fun OnlineProductPhoto(
    vm: OnlineViewModel,
    imagePath: String?,
    modifier: Modifier,
    @DrawableRes referenceDrawable: Int? = null
) {
    Box(
        modifier.clip(MaterialTheme.shapes.medium).background(EdMotorPhotoMatte),
        contentAlignment = Alignment.Center
    ) {
        if (referenceDrawable != null) {
            Image(
                painterResource(referenceDrawable),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(4.dp),
                contentScale = ContentScale.Fit
            )
            return@Box
        }

        val bitmap by produceState<Bitmap?>(initialValue = null, key1 = vm, key2 = imagePath) {
            value = null
            if (imagePath != null) {
                val bytes = vm.loadProductImage(imagePath)
                if (bytes != null && bytes.size in 1..5_242_880) {
                    value = withContext(Dispatchers.IO) {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
                            bounds.outWidth.toLong() * bounds.outHeight > 20_000_000L
                        ) return@withContext null
                        var sample = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 720) sample *= 2
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                }
            }
        }
        val image = bitmap
        if (image != null) {
            Image(
                image.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(4.dp),
                contentScale = ContentScale.Fit
            )
        } else {
            Icon(
                Icons.Outlined.HideImage,
                contentDescription = "Sin imagen",
                tint = com.example.edmotor.ui.theme.GrisCarbon,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}

@Composable
internal fun OnlineSectionTitle(title: String, icon: ImageVector) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
            shape = MaterialTheme.shapes.medium
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.padding(10.dp))
        }
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
internal fun OnlineListNote(text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Text(text, Modifier.padding(16.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
