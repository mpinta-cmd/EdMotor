package com.example.edmotor.online

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.edmotor.model.UserRole
import com.example.edmotor.mileage.MileageReminderNotifier
import com.example.edmotor.model.appointmentDateUtcMillis
import com.example.edmotor.navigation.Routes
import com.example.edmotor.ui.components.EdMotorBottomBar
import com.example.edmotor.ui.components.EdMotorMark
import com.example.edmotor.ui.components.EdMotorSideNavigation
import com.example.edmotor.ui.components.isEdMotorWideWindow
import com.example.edmotor.ui.screens.CredentialAccessScreen
import com.example.edmotor.ui.screens.DashboardEvidenceVehicle
import com.example.edmotor.ui.screens.DashboardScreen
import com.example.edmotor.ui.theme.EdMotorTheme
import java.util.TimeZone
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

class OnlineActivity : ComponentActivity() {
    private var garageRequest by mutableIntStateOf(0)
    private var confirmMileageVehicle by mutableStateOf<String?>(null)
    private var businessRequest by mutableStateOf<OnlineBusinessNotificationLink?>(null)
    private var birthdayRequest by mutableStateOf<OnlineBirthdayLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleNotificationRequest(intent)
        enableEdgeToEdge()
        setContent {
            EdMotorTheme {
                OnlineEdMotor(
                    garageRequest, confirmMileageVehicle, businessRequest, birthdayRequest,
                    onMileageRequestHandled = { confirmMileageVehicle = null },
                    onBusinessRequestHandled = { businessRequest = null },
                    onBirthdayRequestHandled = { birthdayRequest = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationRequest(intent)
    }

    private fun handleNotificationRequest(intent: Intent) {
        OnlineBirthdayNotifications.link(intent)?.let {
            if (OnlineBirthdayNotifications.isScheduledLink(this, it)) birthdayRequest = it
            intent.action = null
        }
        OnlineBusinessNotifications.intentLink(intent)?.let {
            businessRequest = it
            intent.action = null
        }
        if (intent.getBooleanExtra(MileageReminderNotifier.OPEN_GARAGE, false)) {
            intent.removeExtra(MileageReminderNotifier.OPEN_GARAGE)
            confirmMileageVehicle = intent.getStringExtra(MileageReminderNotifier.CONFIRM_VEHICLE)
            intent.removeExtra(MileageReminderNotifier.CONFIRM_VEHICLE)
            garageRequest++
        }
    }
}

@Composable
private fun OnlineEdMotor(
    garageRequest: Int, confirmMileageVehicle: String?, businessRequest: OnlineBusinessNotificationLink?,
    birthdayRequest: OnlineBirthdayLink?, onMileageRequestHandled: () -> Unit,
    onBusinessRequestHandled: () -> Unit, onBirthdayRequestHandled: () -> Unit, vm: OnlineViewModel = viewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.updateBirthdaySchedule() }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                vm.refresh()
                delay(20_000)
            }
        }
    }
    SynchronizeOnlineMileage(vm, state)
    OnlineWorkspace(
        vm, state, garageRequest, confirmMileageVehicle, businessRequest, birthdayRequest,
        onMileageRequestHandled, onBusinessRequestHandled, onBirthdayRequestHandled
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OnlineWorkspace(
    vm: OnlineViewModel, state: OnlineState, garageRequest: Int,
    confirmMileageVehicle: String?, businessRequest: OnlineBusinessNotificationLink?,
    birthdayRequest: OnlineBirthdayLink?, onMileageRequestHandled: () -> Unit,
    onBusinessRequestHandled: () -> Unit, onBirthdayRequestHandled: () -> Unit
) {
    val user = state.user
    val accountProfile by vm.accountProfile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var birthdayNotificationsEnabled by remember { mutableStateOf(OnlineBirthdayNotifications.hasPermission(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        birthdayNotificationsEnabled = OnlineBirthdayNotifications.hasPermission(context)
    }
    val workshop = user?.role == UserRole.WORKSHOP.name
    val client = user?.role == UserRole.CLIENT.name
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var navigation by rememberSaveable(stateSaver = OnlineNavigation.Saver) { mutableStateOf(OnlineNavigation()) }
    var detailProductId by rememberSaveable { mutableStateOf<Long?>(null) }
    var receiptOrderId by rememberSaveable { mutableStateOf<Long?>(null) }
    var calendarDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var requestedOrderId by rememberSaveable(user?.id) { mutableStateOf<Long?>(null) }
    var requestedAppointmentId by rememberSaveable(user?.id) { mutableStateOf<Long?>(null) }
    var personalProfileRequest by rememberSaveable { mutableIntStateOf(0) }
    var notificationSettings by rememberSaveable(user?.id) { mutableStateOf(false) }
    var notificationOfferClosed by rememberSaveable(user?.id) { mutableStateOf(false) }
    var accessEntry by rememberSaveable { mutableStateOf<AccessEntry?>(null) }
    var screenOwnerId by rememberSaveable { mutableStateOf<Long?>(null) }
    var screenSessionVersion by rememberSaveable { mutableIntStateOf(0) }
    var postponedRatings by rememberSaveable(screenSessionVersion) { mutableStateOf(arrayListOf<String>()) }
    var shownRatingKey by rememberSaveable(screenSessionVersion) { mutableStateOf<String?>(null) }
    var photoPickerUserId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickingCover by rememberSaveable { mutableStateOf(false) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && user != null && photoPickerUserId == user.id) {
            if (pickingCover) vm.uploadAccountCover(uri) else vm.uploadAccountAvatar(uri)
        }
        photoPickerUserId = null
        pickingCover = false
    }

    fun pickProfilePhoto(cover: Boolean) {
        val account = user ?: return
        photoPickerUserId = account.id
        pickingCover = cover
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val snackbars = remember { SnackbarHostState() }
    val screenState = key(screenSessionVersion) { rememberSaveableStateHolder() }
    val cartCount = state.cart.values.sumOf { it.toLong() }
    val sessionResolved = state.sessionResolution == OnlineSessionResolution.RESOLVED
    val activeNavigation = navigation.forSession(state.sessionResolution, user?.role, detailProductId != null, accessEntry)
    val activeRoute = activeNavigation.route
    val waitingForSession = !sessionResolved && requiresVerifiedSession(activeRoute)
    val inProductDetail = activeRoute == Routes.PRODUCT_DETAIL
    val offerNotifications = user != null && sessionResolved && activeRoute == Routes.HOME &&
        !notificationOfferClosed && businessRequest == null && birthdayRequest == null && confirmMileageVehicle == null &&
        vm.businessNotificationPreference(user.id) == null
    val showNotificationSettings = user != null && (notificationSettings || offerNotifications)
    val ownerSession = vm.inventoryOwnerSession(user?.id)
    val inventoryAccess = if (ownerSession != null) {
        rememberOwnerInventoryAccess(
            sessionIdentity = ownerSession,
            profileScope = vm.onlineProfileScope(user?.id),
            inventoryOpen = activeRoute == Routes.HOME || activeRoute == Routes.STATISTICS || inProductDetail,
            isCurrentSession = vm::isInventoryOwnerSession,
            confirmPassword = vm::confirmInventoryOwnerPassword
        )
    } else null
    val statisticsVisible = activeRoute == Routes.STATISTICS && sessionResolved && workshop && inventoryAccess?.locked == false
    LaunchedEffect(statisticsVisible, lifecycle, ownerSession) {
        if (statisticsVisible) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                vm.refreshStatistics()
                delay(30_000)
            }
        }
    }
    val catalogSync = state.syncStatus(OnlineResource.CATALOG)
    val catalogAvailable = (state.configurationError == null || state.hasReferenceCatalog) &&
        (!workshop || inventoryAccess?.locked == false) &&
        (state.products.isNotEmpty() || !catalogSync.waitingForFirstData)
    val catalogBarsTarget = remember(activeRoute, user?.id, accessEntry, catalogAvailable) { mutableFloatStateOf(0f) }
    val catalogBottomBarHeight = remember(catalogBarsTarget) { mutableIntStateOf(0) }
    val catalogBarsProgress = key(catalogBarsTarget) {
        animateFloatAsState(
            targetValue = catalogBarsTarget.floatValue,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 650f),
            visibilityThreshold = 0.001f,
            label = "Catalog bars"
        )
    }
    val density = LocalDensity.current
    // Un control de movimiento nuevo por pantalla, para no heredar el bloqueo de fin de contenido.
    val navigationMotion = remember(density, catalogBarsTarget) {
        with(density) { OnlineCatalogScrollMotion(travelPx = 108.dp.toPx(), flingVelocityPx = 360.dp.toPx()) }
    }
    // Fuera del catálogo, la barra de navegación se oculta al bajar y reaparece al subir.
    val navigationScroll = remember(catalogBarsTarget, navigationMotion) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    catalogBarsTarget.floatValue = navigationMotion.drag(
                        fraction = catalogBarsTarget.floatValue,
                        consumedY = consumed.y,
                        availableY = available.y,
                        canHide = true
                    )
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                catalogBarsTarget.floatValue = navigationMotion.settle(catalogBarsTarget.floatValue, available.y)
                return Velocity.Zero
            }
        }
    }
    val showingReferenceCatalog = activeRoute == Routes.HOME && state.hasReferenceCatalog
    val showingReferenceDetail = inProductDetail && (detailProductId ?: 0L) < 0L
    val syncNotice = when (activeRoute) {
        Routes.HOME -> if (showingReferenceCatalog) {
            "Sin conexión: mostramos ${state.products.size} repuestos de referencia. Precios y existencias pueden no estar al día."
        } else {
            "No pudimos actualizar el catálogo.".takeIf { catalogSync.unavailable }
        }
        Routes.PRODUCT_DETAIL, Routes.CAR, CHECKOUT_ROUTE ->
            "No pudimos actualizar el catálogo.".takeIf { catalogSync.unavailable && !showingReferenceDetail }
        Routes.ORDER_MANAGEMENT -> "No pudimos actualizar los pedidos."
            .takeIf { state.syncStatus(OnlineResource.ORDERS).unavailable }
        Routes.PROFILE -> when {
            state.syncStatus(OnlineResource.VEHICLES).unavailable -> "No pudimos actualizar los vehículos."
            state.syncStatus(OnlineResource.MAINTENANCE).unavailable -> "No pudimos actualizar el historial de mantenimiento."
            else -> null
        }
        Routes.APPOINTMENTS -> "No pudimos actualizar los vehículos para la cita."
            .takeIf { user != null && !workshop && state.syncStatus(OnlineResource.VEHICLES).unavailable }
        else -> null
    }

    fun openAccess(entry: AccessEntry) {
        vm.clearMessage()
        accessEntry = entry
    }

    fun openRoute(route: String) {
        navigation = navigation.open(route)
    }

    fun selectTab(route: String) {
        navigation = OnlineNavigation(route)
    }

    fun returnToCart() {
        if (navigation.route == CHECKOUT_ROUTE) {
            navigation = navigation.back().takeIf { it.route == Routes.CAR } ?: OnlineNavigation(Routes.CAR)
        } else {
            openRoute(Routes.CAR)
        }
    }

    fun openPurchasedOrders() {
        navigation = OnlineNavigation(Routes.ORDER_MANAGEMENT, listOf(Routes.PROFILE))
    }

    LaunchedEffect(garageRequest) {
        if (garageRequest > 0) selectTab(Routes.PROFILE)
    }

    LaunchedEffect(state.sessionResolution, user?.id) {
        if (!sessionResolved) return@LaunchedEffect
        val leavingVerifiedAccount = screenOwnerId != null && screenOwnerId != user?.id
        if (screenOwnerId != user?.id) {
            if (leavingVerifiedAccount) {
                detailProductId = detailProductId.takeIf { inProductDetail }
                receiptOrderId = null
                calendarDay = null
                accessEntry = null
            }
            screenOwnerId = user?.id
            screenSessionVersion++
        }
        if (accessEntry != AccessEntry.CART || user != null) {
            navigation = if (leavingVerifiedAccount) OnlineNavigation(activeRoute) else activeNavigation
        }
        if (user != null) accessEntry = null
    }
    LaunchedEffect(birthdayRequest, sessionResolved, user?.id) {
        val request = birthdayRequest ?: return@LaunchedEffect
        if (!sessionResolved) return@LaunchedEffect
        if (vm.matchesBirthdayLink(request)) {
            notificationSettings = false
            personalProfileRequest++
            selectTab(Routes.ACCOUNT_PROFILE)
        }
        onBirthdayRequestHandled()
    }
    LaunchedEffect(businessRequest, sessionResolved, user?.id) {
        val request = businessRequest ?: return@LaunchedEffect
        if (!sessionResolved) return@LaunchedEffect
        if (vm.matchesNotificationLink(request)) {
            if (request.kind.startsWith("APPOINTMENT_")) {
                calendarDay = null
                requestedAppointmentId = request.targetId
                selectTab(Routes.APPOINTMENTS)
            } else {
                requestedOrderId = request.targetId
                openPurchasedOrders()
            }
            vm.refresh()
        }
        onBusinessRequestHandled()
    }
    LaunchedEffect(requestedAppointmentId, state.appointments, user?.id) {
        val id = requestedAppointmentId ?: return@LaunchedEffect
        val appointment = state.appointments.firstOrNull { it.id == id && (workshop || it.clientId == user?.id) }
            ?: return@LaunchedEffect
        calendarDay = appointmentDateUtcMillis(appointment.scheduledAtMillis, onlineWorkshopTimeZone)
        requestedAppointmentId = null
    }
    LaunchedEffect(activeRoute) {
        if (activeRoute == Routes.HOME || activeRoute == CHECKOUT_ROUTE) vm.refresh()
        if (activeRoute == Routes.ACCOUNT_PROFILE && user != null) vm.refreshAccountProfile()
    }
    LaunchedEffect(state.checkoutReceiptId) {
        val orderId = state.checkoutReceiptId ?: return@LaunchedEffect
        if (activeRoute == CHECKOUT_ROUTE) {
            receiptOrderId = orderId
            navigation = OnlineNavigation(PURCHASE_RECEIPT_ROUTE)
        }
        vm.clearCheckoutReceipt()
    }
    LaunchedEffect(state.message, accessEntry) {
        if (accessEntry != null) return@LaunchedEffect
        val message = state.message ?: return@LaunchedEffect
        snackbars.showSnackbar(message.text, withDismissAction = true)
        vm.clearMessage()
    }

    val entry = accessEntry
    val showingAccess = entry != null && user == null && state.sessionResolution != OnlineSessionResolution.RESTORING
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val wideWindow = isEdMotorWideWindow()
    val pendingOrders = if (workshop) state.orders.count { it.status == "PENDING" } else 0
    val pendingAppointments = if (workshop) state.appointments.count { it.status == "PENDING" } else 0
    val ownerStatistics = workshop && sessionResolved
    // El botón flotante del carrito solo aparece cuando hay algo agregado y no
    // estorba en las pantallas que ya son del carrito, la compra o el detalle.
    val showCartFab = !workshop && cartCount > 0 && !keyboardVisible && !waitingForSession &&
        activeRoute != Routes.CAR && activeRoute != CHECKOUT_ROUTE &&
        activeRoute != PURCHASE_RECEIPT_ROUTE && !inProductDetail &&
        // En Mi Garaje el carrito está dentro del botón "+" para no tener dos botones en la esquina.
        !(activeRoute == Routes.PROFILE && user != null)
    BackHandler(enabled = !keyboardVisible && (showingAccess || activeRoute != Routes.HOME)) {
        if (!showingAccess || !state.busy) {
            if (showingAccess) vm.clearMessage()
            accessEntry = null
            calendarDay = null
            screenState.removeState("${user?.id ?: "guest"}:${Routes.HOME}")
            selectTab(Routes.HOME)
        }
    }

    if (showingAccess) {
        CredentialAccessScreen(
            isSubmitting = state.busy,
            message = state.configurationError ?: state.message?.text,
            isError = state.configurationError != null || state.message?.isError == true,
            canRetry = false,
            ownerConfigured = if (state.configurationError == null) true else null,
            isPrivateMode = false,
            onSignIn = vm::login,
            onRegisterClient = vm::register,
            onSetupOwner = { _, _ -> },
            onClearMessage = vm::clearMessage,
            onRetry = vm::refresh,
            isOnlineMode = true,
            initiallyRegisterClient = entry != AccessEntry.PROFILE,
            accessReason = entry.reason,
            handleSystemBack = false,
            onDismiss = {
                vm.clearMessage()
                if (entry == AccessEntry.CART) returnToCart()
                accessEntry = null
            }
        )
        return
    }

    Scaffold(
        topBar = {
            if (!inProductDetail && !(wideWindow && keyboardVisible)) Column {
                val inProfile = activeRoute == Routes.ACCOUNT_PROFILE
                val colors = MaterialTheme.colorScheme
                val type = MaterialTheme.typography
                val titleHeight = with(LocalDensity.current) {
                    type.titleLarge.lineHeight.toDp() +
                        if (inProfile || wideWindow) 0.dp else type.labelSmall.lineHeight.toDp()
                }
                TopAppBar(
                    expandedHeight = maxOf(if (wideWindow) 48.dp else 60.dp, titleHeight + 12.dp),
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
                    navigationIcon = {
                        if (inProfile) {
                            IconButton(onClick = { navigation = navigation.back() }) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Volver")
                            }
                        }
                    },
                    title = {
                        if (inProfile) {
                            Text(
                                "Perfil",
                                modifier = Modifier.semantics { heading() },
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                EdMotorMark(size = if (wideWindow) 29.dp else 34.dp)
                                val brand: @Composable () -> Unit = {
                                    Text(
                                        "EdMotor",
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (workshop) "Panel del taller" else "Automotriz",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (wideWindow) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        content = { brand() }
                                    )
                                } else {
                                    Column { brand() }
                                }
                            }
                        }
                    },
                    actions = {
                        // El carrito ya no va en la barra superior: ahora es el
                        // botón redondo flotante (OnlineCartFab) de la esquina inferior derecha.
                        if (workshop) {
                            IconButton(
                                onClick = { if (statisticsVisible) vm.refreshStatistics() else vm.refresh() },
                                enabled = !state.busy
                            ) {
                                Icon(Icons.Outlined.Refresh, if (statisticsVisible) "Actualizar estadísticas" else "Actualizar datos")
                            }
                        }
                        if (!inProfile) {
                            IconButton(
                                onClick = {
                                    personalProfileRequest++
                                    openRoute(Routes.ACCOUNT_PROFILE)
                                },
                                modifier = Modifier.semantics { contentDescription = "Tu perfil" },
                                colors = IconButtonDefaults.iconButtonColors(contentColor = colors.primary)
                            ) {
                                if (user == null) {
                                    Icon(Icons.Outlined.AccountCircle, contentDescription = null)
                                } else {
                                    OnlineProfileAvatar(user.displayName, accountProfile.avatar, Modifier.size(32.dp))
                                }
                            }
                        }
                    }
                )
                HorizontalDivider(color = colors.outlineVariant)
            }
        },
        bottomBar = {
            if (!inProductDetail && !wideWindow) {
                val navigationBar: @Composable () -> Unit = {
                    EdMotorBottomBar(
                        currentRoute = activeRoute,
                        pendingOrderCount = pendingOrders,
                        pendingAppointmentCount = pendingAppointments,
                        showOwnerStatistics = ownerStatistics,
                        onNavigate = ::selectTab
                    )
                }
                OnlineCatalogSlidingBar(
                    catalogBarsProgress,
                    atTop = false,
                    onExpandedHeightChanged = { catalogBottomBarHeight.intValue = it },
                    content = navigationBar
                )
            }
        },
        floatingActionButton = {
            OnlineCartFab(
                visible = showCartFab,
                cartCount = cartCount,
                onClick = ::returnToCart
            )
        },
        snackbarHost = { SnackbarHost(snackbars) }
    ) { insets ->
        OnlineWorkspaceLayout(
            modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)
                .then(if (wideWindow) Modifier.imePadding() else Modifier),
            navigation = {
                if (wideWindow && !inProductDetail && !keyboardVisible) {
                    EdMotorSideNavigation(activeRoute, pendingOrders, pendingAppointments, ownerStatistics, ::selectTab)
                }
            }
        ) {
            if (syncNotice != null && !waitingForSession) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        syncNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!showingReferenceCatalog || (state.configurationError == null && catalogSync.unavailable)) {
                        TextButton(onClick = vm::refresh, enabled = !state.busy) { Text("Reintentar") }
                    }
                }
            }
            Box(
                Modifier.weight(1f).fillMaxSize()
                    .then(if (activeRoute != Routes.HOME && !wideWindow) Modifier.nestedScroll(navigationScroll) else Modifier)
                    .then(if (activeRoute != Routes.HOME) Modifier.fadingScrollEdges(top = 12.dp, bottom = 0.dp) else Modifier)
            ) {
                if (waitingForSession) {
                    val restoring = state.sessionResolution == OnlineSessionResolution.RESTORING
                    OnlineConnectionNotice(
                        message = if (restoring) "Restaurando tu sesión…" else "No pudimos verificar tu sesión.",
                        working = restoring,
                        onRetry = if (restoring) null else vm::refresh
                    )
                    return@Box
                }
                val screenKey = if (inProductDetail) "$activeRoute:$detailProductId" else activeRoute
                screenState.SaveableStateProvider("${user?.id ?: "guest"}:$screenKey") { when (activeRoute) {
                    Routes.DASHBOARD -> DashboardScreen(
                        handleSystemBack = false,
                        evidenceScope = vm.onlineProfileScope(user?.id),
                        vehicles = if (user == null) emptyList() else state.vehicles
                            .filter { workshop || it.clientId == user.id }
                            .map { vehicle ->
                                val label = listOf("${vehicle.brand} ${vehicle.model}", vehicle.year.toString(), vehicle.plate)
                                    .filter(String::isNotBlank).joinToString(" · ")
                                DashboardEvidenceVehicle(vehicle.id.toString(), label)
                            }
                    )
                    Routes.ACCOUNT_PROFILE -> {
                        val personalProfile: @Composable () -> Unit = {
                            OnlineAccountProfileScreen(
                                user = user,
                                profile = accountProfile,
                                birthdayGreeting = OnlineBirthdayNotifications.celebrationYear(accountProfile.data?.birthDate) != null,
                                birthdayNotificationsEnabled = birthdayNotificationsEnabled,
                                onSignIn = { openAccess(AccessEntry.PROFILE) },
                                onRegister = { openAccess(AccessEntry.PROFILE_REGISTER) },
                                onSaveDetails = vm::saveAccountProfile,
                                onChoosePhoto = { pickProfilePhoto(cover = false) },
                                onRemovePhoto = vm::removeAccountAvatar,
                                onNotifications = { notificationSettings = true },
                                onInventoryProtection = inventoryAccess?.let { { it.openSettings() } },
                                onSignOut = if (state.busy) null else {
                                    { selectTab(Routes.HOME); vm.logout() }
                                },
                                onRetry = vm::refreshAccountProfile,
                                onGarage = { selectTab(Routes.PROFILE) },
                                onOrders = if (client || workshop) ({ openRoute(Routes.ORDER_MANAGEMENT) }) else null,
                                onRefresh = if (client && !state.busy) ({ vm.refresh(); vm.refreshAccountProfile() }) else null,
                                onChooseCover = if (workshop) ({ pickProfilePhoto(cover = true) }) else null,
                                onRemoveCover = if (workshop) vm::removeAccountCover else null,
                                // Resumen del cliente: tarjetas con sus vehículos, compras y citas.
                                vehicleCount = if (client) state.vehicles.count { it.clientId == user?.id } else null,
                                orderCount = if (client || workshop) state.orders.size else null,
                                appointmentCount = when {
                                    client -> state.appointments.count { it.clientId == user?.id }
                                    workshop -> state.appointments.size
                                    else -> null
                                },
                                onAppointments = if (client || workshop) ({ selectTab(Routes.APPOINTMENTS) }) else null,
                                // Resumen del dueño: repuestos del inventario, pedidos y citas del taller.
                                productCount = if (workshop) state.products.count { it.id > 0 } else null,
                                onInventory = if (workshop) ({ selectTab(Routes.HOME) }) else null
                            )
                        }
                        if (user == null) {
                            personalProfile()
                        } else {
                            val workshopProfile by vm.workshopProfile.collectAsStateWithLifecycle()
                            val workshopMapPreview by vm.workshopMapPreview.collectAsStateWithLifecycle()
                            OnlineProfileTabs(
                                personalProfileRequest = personalProfileRequest,
                                onShowWorkshop = vm::refreshWorkshopProfile,
                                personalProfile = personalProfile,
                                workshopProfile = {
                                    OnlineWorkshopProfilePane(
                                        profile = workshopProfile,
                                        mapPreview = workshopMapPreview,
                                        isWorkshop = workshop,
                                        onRetry = vm::refreshWorkshopProfile,
                                        onLoadMap = vm::loadWorkshopMapPreview,
                                        onSave = vm::saveWorkshopProfile,
                                        ownerProfile = accountProfile.takeIf { workshop }
                                    )
                                }
                            )
                        }
                    }
                    Routes.PROFILE -> if (user == null) GuestGarageScreen(
                        onCreateAccount = { openAccess(AccessEntry.GARAGE) },
                        onBrowseCatalog = { selectTab(Routes.HOME) }
                    ) else OnlineGarageScreen(
                        vm = vm,
                        state = state,
                        mileageRequest = confirmMileageVehicle,
                        onMileageRequestHandled = onMileageRequestHandled,
                        onOpenAppointment = { appointment ->
                            calendarDay = appointmentDateUtcMillis(
                                appointment.scheduledAtMillis,
                                TimeZone.getTimeZone("America/Bogota")
                            )
                            openRoute(Routes.APPOINTMENTS)
                        },
                        onOpenOrders = { openRoute(Routes.ORDER_MANAGEMENT) },
                        cartCount = cartCount,
                        onOpenCart = ::returnToCart,
                        onScheduleAppointment = { selectTab(Routes.APPOINTMENTS) }
                    )
                    Routes.APPOINTMENTS -> if (user == null) {
                        GuestAppointmentsScreen(onAuthenticate = { openAccess(AccessEntry.APPOINTMENTS) })
                    } else {
                        OnlineAppointmentsScreen(vm, state, calendarDay, onOpenGarage = { openRoute(Routes.PROFILE) }) {
                            calendarDay = null
                        }
                    }
                    Routes.ORDER_MANAGEMENT -> OnlineOrdersScreen(vm, state, requestedOrderId) { requestedOrderId = null }
                    Routes.STATISTICS -> when {
                        !workshop || inventoryAccess == null -> OnlineConnectionNotice("Verificando el perfil del dueño…", working = true)
                        inventoryAccess.locked -> OwnerInventoryLockedScreen(inventoryAccess)
                        else -> {
                            val statistics by vm.statisticsState.collectAsStateWithLifecycle()
                            OnlineStatisticsScreen(
                                state = statistics,
                                onDaysChange = { vm.refreshStatistics(it) },
                                onRetry = { vm.refreshStatistics() },
                                onOpenProduct = { productId ->
                                    detailProductId = productId
                                    openRoute(Routes.PRODUCT_DETAIL)
                                    if (state.products.none { it.id == productId }) vm.refresh()
                                }
                            )
                        }
                    }
                    Routes.PRODUCT_DETAIL -> when {
                        workshop && inventoryAccess == null -> OnlineConnectionNotice("Verificando el perfil del dueño…", working = true)
                        inventoryAccess?.locked == true -> OwnerInventoryLockedScreen(inventoryAccess)
                        else -> OnlineProductDetailScreen(
                            vm = vm,
                            state = state,
                            productId = requireNotNull(detailProductId),
                            onBack = { navigation = activeNavigation.back() },
                            onOpenCart = { openRoute(Routes.CAR) }
                        )
                    }
                    Routes.CAR -> OnlineCartScreen(
                        vm, state, vm::changeCartQuantity,
                        onCheckout = {
                            openRoute(CHECKOUT_ROUTE)
                            if (user == null) openAccess(AccessEntry.CART)
                        },
                        onBrowseCatalog = { selectTab(Routes.HOME) }
                    )
                    CHECKOUT_ROUTE -> OnlineCheckoutScreen(
                        state,
                        onConfirmPurchase = vm::confirmPurchase,
                        onBackToCart = ::returnToCart
                    )
                    PURCHASE_RECEIPT_ROUTE -> {
                        val order = state.orders.firstOrNull { it.id == receiptOrderId }
                        if (order != null) {
                            OnlinePurchaseReceipt(
                                order,
                                onViewOrders = ::openPurchasedOrders,
                                onBrowseCatalog = { selectTab(Routes.HOME) }
                            )
                        } else {
                            val ordersSync = state.syncStatus(OnlineResource.ORDERS)
                            val loading = ordersSync.waitingForFirstData
                            Column(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    if (loading) "Consultando la compra…" else "Consulta el estado de tu compra en Mis pedidos.",
                                    textAlign = TextAlign.Center
                                )
                                TextButton(onClick = ::openPurchasedOrders) { Text("Ir a Mis pedidos") }
                            }
                        }
                    }
                    else -> {
                        val voiceSearch = rememberOnlineVoiceSearch(catalogAvailable = catalogAvailable)
                        when {
                            state.configurationError != null && !state.hasReferenceCatalog ->
                                OnlineConnectionNotice(state.configurationError)
                            workshop && inventoryAccess == null -> OnlineConnectionNotice("Verificando el perfil del dueño…", working = true)
                            inventoryAccess?.locked == true -> OwnerInventoryLockedScreen(inventoryAccess)
                            catalogSync.waitingForFirstData && state.products.isEmpty() -> OnlineConnectionNotice(
                                if (catalogSync.retrying) "Volviendo a conectar con el catálogo…" else "Consultando repuestos…",
                                working = true
                            )
                            else -> OnlineCatalogScreen(
                                vm = vm,
                                state = state,
                                onAddToCart = vm::addToCart,
                                onRemoveFromCart = vm::removeFromCart,
                                onToggleFavorite = vm::toggleFavorite,
                                voiceSearch = voiceSearch,
                                barsTarget = catalogBarsTarget,
                                barsProgress = catalogBarsProgress,
                                bottomBarHeight = catalogBottomBarHeight,
                                onReviewOrder = { openRoute(Routes.CAR) },
                                onOpenProduct = { productId ->
                                    detailProductId = productId
                                    openRoute(Routes.PRODUCT_DETAIL)
                                },
                                onOpenOrders = { openRoute(Routes.ORDER_MANAGEMENT) },
                                onOpenAppointments = { selectTab(Routes.APPOINTMENTS) }
                            )
                        }
                        if (activeRoute == Routes.HOME && client && sessionResolved && !showNotificationSettings &&
                            accessEntry == null && !voiceSearch.isDictating && voiceSearch.error == null
                        ) {
                            val pending = pendingRatingPrompts(state.eligibleRatings, postponedRatings)
                            val rating = pending.activeRatingPrompt(shownRatingKey, state.busy)
                            if (rating != null) {
                                LaunchedEffect(rating.ratingPromptKey) { shownRatingKey = rating.ratingPromptKey }
                                key(rating.ratingPromptKey) {
                                    OnlineRatingPrompt(
                                        rating = rating,
                                        pendingCount = pending.size,
                                        busy = state.busy,
                                        errorMessage = state.ratingError?.takeIf { it.productId == rating.productId }?.text,
                                        onDismiss = {
                                            vm.clearRatingError(rating.productId)
                                            postponedRatings = ArrayList(postponedRatings + pending.map { it.ratingPromptKey })
                                            shownRatingKey = null
                                        },
                                        onRate = { stars -> vm.rateProduct(rating.productId, stars) }
                                    )
                                }
                            }
                        }
                    }
                } }
            }
        }
    }
    if (user != null && showNotificationSettings) {
        OnlineNotificationSettings(vm, user, state.vehicles, onboarding = offerNotifications && !notificationSettings) {
            birthdayNotificationsEnabled = OnlineBirthdayNotifications.hasPermission(context)
            notificationOfferClosed = true
            notificationSettings = false
        }
    }
}

@Composable
private fun OnlineWorkspaceLayout(
    modifier: Modifier,
    navigation: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Row(modifier) {
        navigation()
        Column(Modifier.weight(1f).fillMaxHeight(), content = content)
    }
}

@Composable
private fun OnlineConnectionNotice(message: String, working: Boolean = false, onRetry: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (working) CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 3.dp)
            Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (onRetry != null) TextButton(onClick = onRetry) { Text("Reintentar") }
        }
    }
}
