package com.example.edmotor.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
        centerContent = true,
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OnlineProfileCover(
                    displayName = profile?.displayName?.takeIf(String::isNotBlank) ?: appointment.clientName,
                    avatar = profile?.avatar,
                    avatarContentDescription = "Foto de perfil".takeIf { profile?.avatar != null }
                )
                if (loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Cargando perfil" })
                } else if (profileLoadFailed || profile?.photoUnavailable == true) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            if (profileLoadFailed) "No pudimos cargar el perfil del cliente."
                            else "No pudimos cargar la foto de perfil.",
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center
                        )
                        TextButton(onClick = { loadAttempt++ }) { Text("Reintentar") }
                    }
                }
                if (phones.isEmpty()) {
                    Text("El cliente no dejó un teléfono para esta cita.", textAlign = TextAlign.Center)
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
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.widthIn(min = 96.dp)) { Text("Cerrar") } },
        errorMessage = launchError
    )
}

@Composable
private fun CustomerContactPhone(label: String, number: String, onMessage: () -> Unit, onCall: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Text(number, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                OutlinedButton(
                    onClick = onMessage,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        "Mandar mensaje de WhatsApp",
                        modifier = Modifier.padding(start = 6.dp),
                        textAlign = TextAlign.Center
                    )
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
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Outlined.DirectionsCar, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(vehicle, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            Text(appointment.serviceType, textAlign = TextAlign.Center)
            Text(
                listOfNotNull(date, status).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
