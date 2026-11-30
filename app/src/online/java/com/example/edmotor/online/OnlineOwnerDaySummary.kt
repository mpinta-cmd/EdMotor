package com.example.edmotor.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.edmotor.model.AppointmentStatus
import com.example.edmotor.model.OrderStatus
import java.util.Calendar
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
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Resumen de hoy",
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SummaryCount(
                    value = summary.ordersToPrepare,
                    label = "pedidos por preparar",
                    buttonLabel = "Ver pedidos",
                    onClick = onOpenOrders,
                    modifier = Modifier.weight(1f)
                )
                SummaryCount(
                    value = summary.appointmentsToday,
                    label = if (summary.appointmentsPending > 0) {
                        "citas de hoy · ${summary.appointmentsPending} por revisar"
                    } else {
                        "citas de hoy"
                    },
                    buttonLabel = "Ver citas",
                    onClick = onOpenAppointments,
                    modifier = Modifier.weight(1f)
                )
            }
            if (summary.ordersReadyForPickup > 0) {
                Text(
                    "${summary.ordersReadyForPickup} listo${if (summary.ordersReadyForPickup == 1) "" else "s"} para recoger",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SummaryCount(
    value: Int,
    label: String,
    buttonLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(value.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(buttonLabel) }
    }
}
