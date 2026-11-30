package com.example.edmotor.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.edmotor.model.AppointmentStatus
import com.example.edmotor.ui.components.EdMotorBottomSheet
import com.example.edmotor.ui.screens.formatAppointmentDateTime
import kotlinx.coroutines.CancellationException

@Composable
internal fun AppointmentCustomerProfileSheet(
    appointment: OnlineAppointment,
    loadProfile: suspend () -> OnlineAppointmentCustomerProfile,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var profile by remember { mutableStateOf<OnlineAppointmentCustomerProfile?>(null) }
    var loadAttempt by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var profileLoadFailed by remember { mutableStateOf(false) }
    var launchError by remember { mutableStateOf<String?>(null) }
    val phones = listOfNotNull(
        appointment.contactPhone?.let { "Teléfono principal" to it },
        appointment.alternateContactPhone?.let { "Teléfono alternativo" to it }
    )

    LaunchedEffect(loadAttempt) {
        loading = true
        profileLoadFailed = false
        try {
            profile = loadProfile()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            profileLoadFailed = true
        } finally {
            loading = false
        }
    }

    fun contact(number: String, viaWhatsApp: Boolean) {
        launchError = if (openAppointmentContact(context, number, viaWhatsApp)) {
            null
        } else if (viaWhatsApp) {
            "No se pudo abrir WhatsApp para este número."
        } else {
            "No se pudo abrir la aplicación Teléfono."
        }
    }

    EdMotorBottomSheet(
        title = { Text("Perfil del cliente") },
        icon = { Icon(Icons.Outlined.AccountCircle, contentDescription = null, modifier = Modifier.size(22.dp)) },
        onDismissRequest = onClose,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CustomerProfileHeader(
                    name = profile?.displayName?.takeIf(String::isNotBlank) ?: appointment.clientName,
                    avatar = profile?.avatar
                )
                if (loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Cargando perfil" })
                } else if (profileLoadFailed || profile?.photoUnavailable == true) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            if (profileLoadFailed) "No pudimos cargar el perfil del cliente."
                            else "No pudimos cargar la foto de perfil.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = { loadAttempt++ }) { Text("Reintentar") }
                    }
                }
                if (phones.isEmpty()) {
                    Text("El cliente no dejó un teléfono para esta cita.")
                }
                phones.forEach { (label, number) ->
                    CustomerContactPhone(
                        label = label,
                        number = number,
                        onMessage = { contact(number, viaWhatsApp = true) },
                        onCall = { contact(number, viaWhatsApp = false) }
                    )
                }
                CustomerAppointmentSummary(appointment)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
        errorMessage = launchError
    )
}

@Composable
private fun CustomerProfileHeader(name: String, avatar: ByteArray?) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OnlineProfileAvatar(
                displayName = name,
                avatar = avatar,
                modifier = Modifier.size(68.dp).then(
                    if (avatar != null) Modifier.semantics { contentDescription = "Foto de perfil" } else Modifier
                )
            )
            Text(
                name,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CustomerContactPhone(label: String, number: String, onMessage: () -> Unit, onCall: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(number, style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onMessage) {
                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Mandar mensaje de WhatsApp", modifier = Modifier.padding(start = 6.dp))
                }
                TextButton(onClick = onCall) {
                    Icon(Icons.Outlined.Phone, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Llamar", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun CustomerAppointmentSummary(appointment: OnlineAppointment) {
    val date = remember(appointment.scheduledAtMillis) {
        formatAppointmentDateTime(appointment.scheduledAtMillis, onlineWorkshopTimeZone)
    }
    val status = when (appointment.status) {
        AppointmentStatus.PENDING -> "Pendiente"
        AppointmentStatus.CONFIRMED -> "Confirmada"
        AppointmentStatus.COMPLETED -> "Cita terminada"
        AppointmentStatus.REJECTED -> "Rechazada"
        AppointmentStatus.CANCELLED -> "Cancelada"
        else -> null
    }
    val vehicle = "${appointment.vehicleBrand} ${appointment.vehicleModel} ${appointment.vehicleYear} · ${appointment.vehiclePlate}"
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.DirectionsCar, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(vehicle, style = MaterialTheme.typography.titleSmall)
                Text(appointment.serviceType)
                Text(listOfNotNull(date, status).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
