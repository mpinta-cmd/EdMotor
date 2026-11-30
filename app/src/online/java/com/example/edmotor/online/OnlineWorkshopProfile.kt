package com.example.edmotor.online

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.edmotor.ui.components.EdMotorBottomSheet

private const val DEFAULT_WORKSHOP_ABOUT =
    "EdMotor Automotriz reúne repuestos para tu vehículo y servicios de taller. " +
        "Desde la app puedes consultar el catálogo y solicitar una cita."
private const val WORKSHOP_PHONE_MAX = 48
private const val WORKSHOP_ABOUT_MAX = 1200
private const val WORKSHOP_ADDRESS_MAX = 240

@Composable
internal fun OnlineWorkshopProfilePane(
    profile: OnlineWorkshopProfileState,
    mapPreview: OnlineWorkshopMapPreviewState,
    isWorkshop: Boolean,
    onRetry: () -> Unit,
    onLoadMap: (String) -> Unit,
    onSave: (String?, String?, String?, Boolean) -> Unit,
    ownerProfile: OnlineAccountProfileState? = null
) {
    val context = LocalContext.current
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    val details = profile.data
    val ownerName = details?.displayName?.takeIf { it.isNotBlank() }
    val personalOwnerProfile = ownerProfile.takeIf { isWorkshop }
    val avatar = if (personalOwnerProfile != null) personalOwnerProfile.avatar else {
        profile.avatar.takeIf { details?.showAvatar == true && details.avatarVersion != null }
    }
    val cover = if (personalOwnerProfile != null) personalOwnerProfile.cover else {
        profile.cover.takeIf { details?.showAvatar == true && details.coverVersion != null }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OnlineProfileCover(
                displayName = ownerName ?: "EdMotor",
                avatar = avatar,
                cover = cover,
                subtitle = "Dueño del taller".takeIf { ownerName != null },
                avatarContentDescription = "Foto del dueño del taller"
            )

            if (isWorkshop && details != null) {
                OutlinedButton(
                    onClick = { editorOpen = true },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Editar ficha del taller", modifier = Modifier.padding(start = 8.dp))
                }
            }

            if (profile.loading || profile.saving) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().semantics {
                        contentDescription = if (profile.saving) "Guardando la ficha del taller" else "Cargando EdMotor"
                    }
                )
            }

            if (details != null) {
                WorkshopContactCard(details.phone) { phone -> openAppointmentContact(context, phone, viaWhatsApp = false) }
                WorkshopLocationCard(details.address, mapPreview, onLoadMap) { address ->
                    openWorkshopMap(context, mapPreview.destinationFor(address))
                }
            }

            WorkshopSection(title = "Acerca de nosotros", icon = Icons.Outlined.Info) {
                Text(
                    details?.about?.takeIf { it.isNotBlank() } ?: DEFAULT_WORKSHOP_ABOUT,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            profile.error?.takeUnless { editorOpen }?.let { message ->
                WorkshopSection(title = "Información del taller", icon = Icons.Outlined.Info) {
                    WorkshopInlineError(message)
                    TextButton(onClick = onRetry, enabled = !profile.loading && !profile.saving) {
                        Text("Reintentar")
                    }
                }
            }
        }
    }

    if (isWorkshop && editorOpen && details != null) {
        WorkshopProfileEditor(profile, details, onSave) { editorOpen = false }
    }
}

@Composable
private fun WorkshopContactCard(phone: String?, openDialer: (String) -> Boolean) {
    var launchFailed by remember(phone) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    WorkshopSection(title = "Contacto", icon = Icons.Outlined.Phone) {
        if (phone.isNullOrBlank()) {
            Text(
                "El taller aún no ha publicado su teléfono.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(phone, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Button(
                    onClick = { launchFailed = !openDialer(phone) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text("Llamar")
                }
            }
            if (launchFailed) WorkshopInlineError("No se pudo abrir la aplicación Teléfono.")
        }
    }
}

@Composable
private fun WorkshopLocationCard(
    address: String?,
    mapPreview: OnlineWorkshopMapPreviewState,
    onLoadMap: (String) -> Unit,
    openMap: (String) -> Boolean
) {
    var launchFailed by remember(address) { mutableStateOf(false) }
    WorkshopSection(title = "Ubicación", icon = Icons.Outlined.LocationOn) {
        if (address.isNullOrBlank()) {
            Text(
                "El taller aún no ha publicado su dirección.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(address, style = MaterialTheme.typography.titleMedium)
            OnlineWorkshopMapPreview(
                address = address,
                preview = mapPreview,
                onOpen = { launchFailed = !openMap(address) },
                modifier = Modifier.fillMaxWidth(),
                onLoad = { onLoadMap(address) }
            )
            if (launchFailed) WorkshopInlineError("No se pudo abrir Google Maps.")
        }
    }
}

@Composable
private fun WorkshopSection(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProfileSectionIcon(icon)
                Text(title, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun WorkshopInlineError(message: String) {
    Text(
        message,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall
    )
}

private data class WorkshopProfileDraft(val phone: String?, val about: String?, val address: String?, val showAvatar: Boolean)

private fun OnlineWorkshopProfile.toWorkshopDraft() = WorkshopProfileDraft(phone, about, address, showAvatar)

@Composable
private fun WorkshopProfileEditor(
    profile: OnlineWorkshopProfileState,
    initial: OnlineWorkshopProfile,
    onSave: (String?, String?, String?, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var phone by rememberSaveable { mutableStateOf(initial.phone.orEmpty()) }
    var about by rememberSaveable { mutableStateOf(initial.about.orEmpty()) }
    var address by rememberSaveable { mutableStateOf(initial.address.orEmpty()) }
    var showAvatar by rememberSaveable { mutableStateOf(initial.showAvatar) }
    var submitted by remember { mutableStateOf<WorkshopProfileDraft?>(null) }
    val normalizedPhone = normalizeContactPhone(phone)
    val phoneValid = phone.isBlank() || normalizedPhone != null
    val draft = WorkshopProfileDraft(
        normalizedPhone,
        about.trim().takeIf { it.isNotEmpty() },
        address.trim().takeIf { it.isNotEmpty() },
        showAvatar
    )
    val available = !profile.saving && !profile.loading

    LaunchedEffect(submitted, profile.saving, profile.error, profile.data) {
        if (submitted != null && !profile.saving && profile.error == null && profile.data?.toWorkshopDraft() == submitted) {
            onDismiss()
        }
    }

    EdMotorBottomSheet(
        onDismissRequest = onDismiss,
        title = { Text("Editar ficha del taller") },
        icon = { Icon(Icons.Outlined.Storefront, contentDescription = null, modifier = Modifier.size(22.dp)) },
        dismissEnabled = !profile.saving,
        errorMessage = if (submitted != null) profile.error else null,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Los clientes con sesión podrán ver el teléfono y la ubicación que guardes aquí.")
                OutlinedTextField(
                    value = phone,
                    onValueChange = { if (it.length <= WORKSHOP_PHONE_MAX) phone = it },
                    label = { Text("Teléfono del taller") },
                    supportingText = if (!phoneValid) {
                        { Text("Escribe un celular colombiano de 10 dígitos o un número con indicativo internacional.") }
                    } else null,
                    isError = !phoneValid,
                    singleLine = true,
                    enabled = available,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { if (it.length <= WORKSHOP_ADDRESS_MAX) address = it },
                    label = { Text("Dirección del taller") },
                    supportingText = { Text("Incluye la ciudad o escribe la latitud y longitud separadas por coma.") },
                    minLines = 2,
                    maxLines = 3,
                    enabled = available,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = about,
                    onValueChange = { if (it.length <= WORKSHOP_ABOUT_MAX) about = it },
                    label = { Text("Acerca de nosotros") },
                    minLines = 3,
                    maxLines = 6,
                    enabled = available,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Compartir foto y portada del perfil", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Los clientes que inicien sesión podrán ver tu foto y tu portada en EdMotor.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = showAvatar,
                        onCheckedChange = { showAvatar = it },
                        enabled = available,
                        modifier = Modifier.semantics { contentDescription = "Compartir foto y portada del perfil" }
                    )
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !profile.saving) { Text("Cancelar") } },
        confirmButton = {
            Button(
                onClick = {
                    submitted = draft
                    onSave(draft.phone, draft.about, draft.address, draft.showAvatar)
                },
                enabled = available && phoneValid && draft != profile.data?.toWorkshopDraft()
            ) { Text(if (profile.saving) "Guardando…" else "Guardar") }
        }
    )
}
