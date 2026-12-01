package com.example.edmotor.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.edmotor.navigation.Routes

private data class EdMotorTab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    EdMotorTab(Routes.HOME, "Inicio", Icons.Outlined.Home),
    EdMotorTab(Routes.DASHBOARD, "Testigos", Icons.Outlined.Speed),
    EdMotorTab(Routes.PROFILE, "Mi Garaje", Icons.Outlined.DirectionsCar),
    EdMotorTab(Routes.APPOINTMENTS, "Citas", Icons.Outlined.CalendarMonth)
)
// El dueño no tiene garaje: su pestaña de gestión se llama Taller.
private val ownerTabs = listOf(
    EdMotorTab(Routes.HOME, "Inicio", Icons.Outlined.Home),
    EdMotorTab(Routes.DASHBOARD, "Testigos", Icons.Outlined.Speed),
    EdMotorTab(Routes.PROFILE, "Taller", Icons.Outlined.DirectionsCar),
    EdMotorTab(Routes.APPOINTMENTS, "Citas", Icons.Outlined.CalendarMonth),
    EdMotorTab(Routes.STATISTICS, "Estadísticas", Icons.Outlined.BarChart)
)

private val iconSize = 22.dp
private val tabHorizontalPadding = 3.dp
private val badgeHorizontalPadding = 5.dp
private val badgeVerticalPadding = 2.dp
private val tabGap = 2.dp
private const val maxBadgeDisplay = "99+"

private fun EdMotorTab.pendingCount(orders: Int, appointments: Int): Int = when (route) {
    Routes.PROFILE -> orders
    Routes.APPOINTMENTS -> appointments
    else -> 0
}

@Composable
private fun rememberTabPosition(activeIndex: Int, tabCount: Int): LazyListState {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = activeIndex.coerceAtLeast(0))
    LaunchedEffect(activeIndex, tabCount) {
        if (activeIndex >= 0) {
            val layout = state.layoutInfo
            val fullyVisible = layout.visibleItemsInfo.any { item ->
                item.index == activeIndex && item.offset >= layout.viewportStartOffset &&
                    item.offset + item.size <= layout.viewportEndOffset
            }
            if (!fullyVisible) state.animateScrollToItem(activeIndex)
        }
    }
    return state
}

@Composable
fun EdMotorBottomBar(
    currentRoute: String?,
    pendingOrderCount: Int = 0,
    pendingAppointmentCount: Int = 0,
    showOwnerStatistics: Boolean = false,
    onNavigate: (String) -> Unit
) {
    val visibleTabs = if (showOwnerStatistics) ownerTabs else tabs
    val activeRoute = if (currentRoute == Routes.ORDER_MANAGEMENT) Routes.PROFILE else currentRoute
    val activeIndex = visibleTabs.indexOfFirst { it.route == activeRoute }
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp)
    val badgeStyle = labelStyle.copy(fontWeight = FontWeight.Bold)
    val density = LocalDensity.current
    val iconLaneHeight = maxOf(28.dp, with(density) { badgeStyle.lineHeight.toDp() } + badgeVerticalPadding * 2)
    val tabsState = rememberTabPosition(activeIndex, visibleTabs.size)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface
    ) {
        Column(
            Modifier.navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HorizontalDivider(color = colors.outlineVariant)
            BoxWithConstraints(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 8.dp)) {
                val minTabWidth = maxOf(48.dp, (maxWidth - tabGap * (visibleTabs.size - 1)) / visibleTabs.size)

                LazyRow(
                    modifier = Modifier.fillMaxWidth().selectableGroup(),
                    state = tabsState,
                    horizontalArrangement = Arrangement.spacedBy(tabGap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(visibleTabs, key = { it.route }) { tab ->
                        EdMotorTabButton(
                            tab = tab,
                            selected = tab.route == activeRoute,
                            count = tab.pendingCount(pendingOrderCount, pendingAppointmentCount),
                            labelStyle = labelStyle,
                            badgeStyle = badgeStyle,
                            iconLaneHeight = iconLaneHeight,
                            modifier = Modifier.widthIn(min = minTabWidth).width(IntrinsicSize.Max),
                            onClick = { if (tab.route != currentRoute) onNavigate(tab.route) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun EdMotorSideNavigation(
    currentRoute: String,
    pendingOrderCount: Int,
    pendingAppointmentCount: Int,
    showOwnerStatistics: Boolean,
    onNavigate: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val visibleTabs = if (showOwnerStatistics) ownerTabs else tabs
    val activeRoute = if (currentRoute == Routes.ORDER_MANAGEMENT) Routes.PROFILE else currentRoute
    val activeIndex = visibleTabs.indexOfFirst { it.route == activeRoute }
    val tabsState = rememberTabPosition(activeIndex, visibleTabs.size)
    val label = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp)
    val badge = label.copy(fontWeight = FontWeight.Bold)
    val density = LocalDensity.current
    val iconLane = maxOf(24.dp, with(density) { badge.lineHeight.toDp() } + badgeVerticalPadding * 2)

    Row(Modifier.fillMaxHeight().width(92.dp)) {
        Surface(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            color = colors.surface
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxHeight().padding(horizontal = 5.dp).selectableGroup(),
                state = tabsState,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(visibleTabs, key = { it.route }) { tab ->
                    EdMotorTabButton(
                        tab = tab,
                        selected = tab.route == activeRoute,
                        count = tab.pendingCount(pendingOrderCount, pendingAppointmentCount),
                        labelStyle = label,
                        badgeStyle = badge,
                        iconLaneHeight = iconLane,
                        modifier = Modifier.fillMaxWidth(),
                        compact = true,
                        onClick = { if (tab.route != currentRoute) onNavigate(tab.route) }
                    )
                }
            }
        }
        VerticalDivider(color = colors.outlineVariant)
    }
}

@Composable
private fun EdMotorTabButton(
    tab: EdMotorTab,
    selected: Boolean,
    count: Int,
    labelStyle: TextStyle,
    badgeStyle: TextStyle,
    iconLaneHeight: Dp,
    modifier: Modifier,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val tileColor by animateColorAsState(
        if (selected) colors.primaryContainer else Color.Transparent,
        label = "tabFill"
    )
    val contentColor by animateColorAsState(
        if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        label = "tabContent"
    )
    Column(
        modifier = modifier
            .heightIn(min = if (compact) 48.dp else 59.dp)
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics {
                if (count > 0) {
                    stateDescription = when {
                        tab.route == Routes.PROFILE && count == 1 -> "1 pedido pendiente"
                        tab.route == Routes.PROFILE -> "$count pedidos pendientes"
                        count == 1 -> "1 cita pendiente"
                        else -> "$count citas pendientes"
                    }
                }
            }
            .padding(horizontal = tabHorizontalPadding, vertical = if (compact) 2.dp else 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = iconLaneHeight)
                .background(tileColor, RoundedCornerShape(9.dp))
                .padding(horizontal = if (count > 0) 4.dp else 11.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(tab.icon, contentDescription = null, modifier = Modifier.size(iconSize), tint = contentColor)
            if (count > 0) {
                Box(
                    modifier = Modifier
                        .background(colors.secondaryContainer, CircleShape)
                        .defaultMinSize(minWidth = 19.dp)
                        .padding(horizontal = badgeHorizontalPadding, vertical = badgeVerticalPadding),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        text = if (count > 99) maxBadgeDisplay else count.toString(),
                        style = badgeStyle.copy(color = colors.onSecondaryContainer),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.semantics { hideFromAccessibility() }
                    )
                }
            }
        }

        Text(
            text = tab.label,
            style = labelStyle,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            textAlign = TextAlign.Center,
            maxLines = if (compact) 2 else 1,
            softWrap = compact,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )

    }
}
