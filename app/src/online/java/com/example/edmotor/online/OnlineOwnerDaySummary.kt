package com.example.edmotor.online

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edmotor.model.AppointmentStatus
import com.example.edmotor.model.OrderStatus
import com.example.edmotor.ui.components.EdMotorStatus
import com.example.edmotor.ui.components.EdMotorStatusTone
import com.example.edmotor.ui.theme.AzulNitro
import com.example.edmotor.ui.theme.AzulNitroOscuro
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Lo que el taller necesita ver de un vistazo al abrir la app. */
internal data class OwnerDaySummary(
    val ordersToPrepare: Int,
    val ordersReadyForPickup: Int,
    val appointmentsToday: Int,
    val appointmentsPending: Int
)

/**
 * Cuenta pedidos y citas del día con la zona horaria del taller.
 * Una cita cuenta como "de hoy" si está activa y cae en la fecha local del taller.
 */
internal fun ownerDaySummary(
    orders: List<OnlineOrder>,
    appointments: List<OnlineAppointment>,
    zone: TimeZone,
    nowMillis: Long
): OwnerDaySummary {
    val today = Calendar.getInstance(zone).apply { timeInMillis = nowMillis }
    fun isToday(millis: Long): Boolean {
        val day = Calendar.getInstance(zone).apply { timeInMillis = millis }
        return day.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            day.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
    }
    val active = appointments.filter { AppointmentStatus.isActive(it.status) }
    return OwnerDaySummary(
        ordersToPrepare = orders.count { it.status == OrderStatus.PENDING },
        ordersReadyForPickup = orders.count { it.status == OrderStatus.CONFIRMED },
        appointmentsToday = active.count { isToday(it.scheduledAtMillis) },
        appointmentsPending = appointments.count { it.status == AppointmentStatus.PENDING }
    )
}

/** Tarjeta de la portada del taller con los pendientes del día y accesos directos. */
@Composable
internal fun OnlineOwnerDaySummaryCard(
    summary: OwnerDaySummary,
    onOpenOrders: () -> Unit,
    onOpenAppointments: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val today = remember {
        SimpleDateFormat("EEEE, d 'de' MMMM", Locale("es", "CO"))
            .apply { timeZone = onlineWorkshopTimeZone }
            .format(Date())
            .replaceFirstChar { it.titlecase(Locale("es", "CO")) }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = .28f))
    ) {
        Box(
            Modifier.background(
                Brush.linearGradient(listOf(colors.primaryContainer, colors.surfaceContainerHigh))
            )
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(15.dp))
                            .background(Brush.linearGradient(listOf(AzulNitro, AzulNitroOscuro))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Storefront, contentDescription = null, tint = Color.White)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            "Resumen de hoy",
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            today,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onPrimaryContainer.copy(alpha = .78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SummaryTile(
                        icon = Icons.Outlined.ShoppingBag,
                        value = summary.ordersToPrepare,
                        label = if (summary.ordersToPrepare == 1) "pedido por preparar" else "pedidos por preparar",
                        actionLabel = "Ver pedidos",
                        badge = null,
                        onClick = onOpenOrders,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    SummaryTile(
                        icon = Icons.Outlined.EventAvailable,
                        value = summary.appointmentsToday,
                        label = if (summary.appointmentsToday == 1) "cita de hoy" else "citas de hoy",
                        actionLabel = "Ver citas",
                        badge = summary.appointmentsPending.takeIf { it > 0 }?.let { "$it por revisar" },
                        onClick = onOpenAppointments,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                if (summary.ordersReadyForPickup > 0) {
                    EdMotorStatus(
                        "${summary.ordersReadyForPickup} listo${if (summary.ordersReadyForPickup == 1) "" else "s"} para recoger",
                        EdMotorStatusTone.SUCCESS
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryTile(
    icon: ImageVector,
    value: Int,
    label: String,
    actionLabel: String,
    badge: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val active = value > 0 || badge != null
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = colors.surface.copy(alpha = .72f),
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, if (active) colors.primary.copy(alpha = .55f) else colors.outlineVariant)
    ) {
        Column(Modifier.fillMaxHeight().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.size(34.dp).background(
                        if (active) colors.primary else colors.surfaceContainerHighest,
                        CircleShape
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (active) colors.onPrimary else colors.onSurfaceVariant
                    )
                }
                Text(
                    value.toString(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (badge != null) EdMotorStatus(badge, EdMotorStatusTone.WARNING)
            Box(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    actionLabel,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary
                )
                Icon(
                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.primary
                )
            }
        }
    }
}
