package com.example.edmotor.online

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.edmotor.model.UserRole
import com.example.edmotor.ui.components.EdMotorBottomSheet
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
internal fun OnlineAccountProfileScreen(
    user: OnlineUser?,
    profile: OnlineAccountProfileState,
    birthdayGreeting: Boolean,
    birthdayNotificationsEnabled: Boolean,
    onSignIn: () -> Unit,
    onRegister: () -> Unit,
    onSaveDetails: (String?, String?, String?) -> Unit,
    onChoosePhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onNotifications: () -> Unit,
    onInventoryProtection: (() -> Unit)?,
    onSignOut: (() -> Unit)?,
    onRetry: () -> Unit,
    onGarage: (() -> Unit)? = null,
    onOrders: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onChooseCover: (() -> Unit)? = null,
    onRemoveCover: (() -> Unit)? = null,
    vehicleCount: Int? = null,
    orderCount: Int? = null,
    appointmentCount: Int? = null,
    onAppointments: (() -> Unit)? = null,
    productCount: Int? = null,
    onInventory: (() -> Unit)? = null
) {
    if (user == null) {
        OnlineProfileLayout(overview = { GuestProfileCard(onSignIn = onSignIn, onRegister = onRegister) })
        return
    }

    OnlineProfileLayout(
        modifier = Modifier.imePadding(),
        overview = {
            AccountProfileHero(user, profile, birthdayGreeting, onChoosePhoto, onRemovePhoto, onChooseCover, onRemoveCover)
            if (vehicleCount != null) {
                ProfileStatsRow(
                    listOf(
                        ProfileStat("Vehículos", vehicleCount, Icons.Outlined.DirectionsCar, onGarage),
                        ProfileStat("Compras", orderCount ?: 0, Icons.Outlined.ShoppingBag, onOrders),
                        ProfileStat("Citas", appointmentCount ?: 0, Icons.Outlined.CalendarMonth, onAppointments)
                    )
                )
            } else if (productCount != null) {
                ProfileStatsRow(
                    listOf(
                        ProfileStat("Repuestos", productCount, Icons.Outlined.Inventory2, onInventory),
                        ProfileStat("Pedidos", orderCount ?: 0, Icons.Outlined.ShoppingBag, onOrders),
                        ProfileStat("Citas", appointmentCount ?: 0, Icons.Outlined.CalendarMonth, onAppointments)
                    )
                )
            }
        },
        details = {
            if (profile.loading || profile.saving) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            profile.error?.let { error ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        if (profile.data == null ||
                            (profile.data.avatarVersion != null && profile.avatar == null) ||
                            (profile.data.coverVersion != null && profile.cover == null)
                        ) {
                            TextButton(onClick = onRetry, enabled = !profile.loading) { Text("Reintentar") }
                        }
                    }
                }
            }

            profile.data?.let { details ->
                AccountProfileDetails(
                    user.id,
                    details,
                    profile.saving || profile.loading,
                    profile.error,
                    onSaveDetails,
                    onEnableBirthday = onNotifications.takeIf {
                        details.birthDate != null && !birthdayNotificationsEnabled
                    }
                )
            }

            val colors = MaterialTheme.colorScheme
            val showStats = vehicleCount != null || productCount != null
            Text(
                if (showStats) "Ajustes de la cuenta" else "Accesos",
                modifier = Modifier.padding(start = 4.dp, top = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant)
            ) {
                Column(Modifier.padding(4.dp)) {
                    // El cliente ya llega a Mi Garaje y a sus compras desde las tarjetas de arriba.
                    if (!showStats) {
                        onGarage?.let { ProfileAction("Mi Garaje", Icons.Outlined.DirectionsCar, it) }
                        onOrders?.let { ProfileAction("Mis pedidos", Icons.Outlined.ShoppingBag, it) }
                    } else if (productCount != null) {
                        onGarage?.let { ProfileAction("Panel del taller", Icons.Outlined.Build, it) }
                    }
                    ProfileAction("Notificaciones", Icons.Outlined.Notifications, onNotifications)
                    onInventoryProtection?.let {
                        ProfileAction("Huella para Inventario", Icons.Outlined.Fingerprint, it)
                    }
                    onRefresh?.let { ProfileAction("Actualizar datos", Icons.Outlined.Refresh, it) }
                }
            }
            onSignOut?.let {
                OutlinedButton(
                    onClick = it,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, colors.error.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(
                        "Cerrar sesión",
                        modifier = Modifier.padding(start = 10.dp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    )
}

@Composable
private fun GuestProfileCard(onSignIn: () -> Unit, onRegister: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(shape = CircleShape, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.AccountCircle, contentDescription = null, modifier = Modifier.size(40.dp))
                }
            }
            Text(
                "Tu cuenta en EdMotor",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Text(
                "Guarda tus vehículos, consulta tus compras y gestiona tus citas desde tu perfil.",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onSignIn,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).defaultMinSize(minHeight = 48.dp),
                shape = MaterialTheme.shapes.medium
            ) {
                Text("Iniciar sesión")
            }
            OutlinedButton(
                onClick = onRegister,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                shape = MaterialTheme.shapes.medium
            ) { Text("Crear perfil") }
        }
    }
}

@Composable
private fun AccountProfileHero(
    user: OnlineUser,
    profile: OnlineAccountProfileState,
    birthdayGreeting: Boolean,
    onChoosePhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onChooseCover: (() -> Unit)?,
    onRemoveCover: (() -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    val isWorkshop = user.role == UserRole.WORKSHOP.name
    val hasPhoto = profile.data?.avatarVersion != null
    val canChooseImage = profile.data != null && !profile.saving
    OnlineProfileCover(
        displayName = user.displayName,
        avatar = profile.avatar,
        subtitle = null,
        birthday = birthdayGreeting,
        avatarContentDescription = "Foto de perfil",
        cover = profile.cover.takeIf { isWorkshop },
        onAvatarClick = onChoosePhoto.takeIf { canChooseImage },
        avatarActionLabel = if (hasPhoto) "Cambiar foto de perfil" else "Elegir foto de perfil"
    ) {
        ProfileRoleChip(isWorkshop)
        if (birthdayGreeting) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.secondaryContainer,
                contentColor = colors.onSecondaryContainer
            ) {
                Text(
                    "¡Feliz cumpleaños! Que este nuevo año te lleve a destinos increíbles. De parte de todo el equipo de EdMotor.",
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        }
        if (hasPhoto) {
            TextButton(onClick = onRemovePhoto, enabled = !profile.saving) {
                Text("Quitar foto", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        } else if (canChooseImage) {
            Text(
                "Toca la cámara para agregar tu foto",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
        if (isWorkshop && onChooseCover != null) {
            val hasCover = profile.data?.coverVersion != null
            ProfileImageActions(
                icon = Icons.Outlined.PhotoLibrary,
                chooseLabel = if (hasCover) "Cambiar portada" else "Elegir portada",
                chooseEnabled = canChooseImage,
                onChoose = onChooseCover,
                removeLabel = "Quitar portada",
                removeEnabled = !profile.saving,
                onRemove = onRemoveCover.takeIf { hasCover }
            )
            Text(
                "Puedes compartir tu foto y tu portada desde la ficha de EdMotor.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ProfileRoleChip(isWorkshop: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = colors.primary.copy(alpha = 0.14f),
        contentColor = colors.primary,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f))
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (isWorkshop) Icons.Outlined.Storefront else Icons.Outlined.Verified,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Text(
                if (isWorkshop) "Dueño del taller" else "Cliente EdMotor",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private data class ProfileStat(
    val label: String,
    val value: Int,
    val icon: ImageVector,
    val onClick: (() -> Unit)?
)

@Composable
private fun ProfileStatsRow(stats: List<ProfileStat>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        stats.forEach { stat -> ProfileStatTile(stat, Modifier.weight(1f)) }
    }
}

@Composable
private fun ProfileStatTile(stat: ProfileStat, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val content: @Composable () -> Unit = {
        Column(
            Modifier
                .background(
                    Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.12f), Color.Transparent))
                )
                .padding(vertical = 14.dp, horizontal = 8.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(colors.primary.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(stat.icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
            }
            Text(
                stat.value.toString(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = colors.onSurface
            )
            Text(stat.label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
    }
    val shape = RoundedCornerShape(20.dp)
    val border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f))
    val description = "${stat.label}: ${stat.value}"
    if (stat.onClick != null) {
        Surface(
            onClick = stat.onClick,
            shape = shape,
            color = colors.surfaceContainerLow,
            border = border,
            modifier = modifier.semantics { contentDescription = description }
        ) { content() }
    } else {
        Surface(
            shape = shape,
            color = colors.surfaceContainerLow,
            border = border,
            modifier = modifier.semantics { contentDescription = description }
        ) { content() }
    }
}

@Composable
private fun ProfileImageActions(
    icon: ImageVector,
    chooseLabel: String,
    chooseEnabled: Boolean,
    onChoose: () -> Unit,
    removeLabel: String,
    removeEnabled: Boolean,
    onRemove: (() -> Unit)?
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        OutlinedButton(
            onClick = onChoose,
            enabled = chooseEnabled,
            shape = MaterialTheme.shapes.medium,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(chooseLabel, Modifier.padding(start = 8.dp), textAlign = TextAlign.Center)
        }
        if (onRemove != null) {
            TextButton(onClick = onRemove, enabled = removeEnabled) { Text(removeLabel) }
        }
    }
}

@Composable
internal fun OnlineProfileAvatar(
    displayName: String,
    avatar: ByteArray?,
    modifier: Modifier = Modifier,
    birthday: Boolean = false
) {
    val initials = remember(displayName) {
        displayName.trim().split(Regex("\\s+")).filter(String::isNotEmpty).take(2)
            .joinToString("") { String(Character.toChars(it.codePointAt(0))) }
            .uppercase(Locale.forLanguageTag("es-CO")).takeIf(String::isNotEmpty) ?: "?"
    }
    val photo = remember(avatar) {
        avatar?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val avatarWidth = maxWidth.value
        Box(
            Modifier.fillMaxSize().clip(CircleShape)
                .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.secondaryContainer))),
            contentAlignment = Alignment.Center
        ) {
            if (photo == null) {
                Text(
                    initials,
                    color = colors.onPrimaryContainer,
                    fontSize = (avatarWidth * 0.34f).coerceIn(11f, 38f).sp,
                    lineHeight = (avatarWidth * 0.43f).coerceIn(14f, 46f).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            } else {
                Image(photo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        if (birthday) {
            val hatSize = maxWidth * 0.52f
            BirthdayHat(Modifier.align(Alignment.TopEnd).offset(x = hatSize * 0.12f, y = -hatSize * 0.24f).size(hatSize))
        }
    }
}

@Composable
private fun BirthdayHat(modifier: Modifier) {
    Canvas(modifier.rotate(17f)) {
        val hat = Path().apply {
            moveTo(size.width * 0.50f, size.height * 0.17f)
            lineTo(size.width * 0.92f, size.height * 0.90f)
            quadraticTo(size.width * 0.50f, size.height, size.width * 0.08f, size.height * 0.90f)
            close()
        }
        val gold = Color(0xFFFFC95B)
        drawPath(hat, Brush.verticalGradient(listOf(gold, Color(0xFFE35D22))))
        drawCircle(Color(0xFFFFF4D0), size.width * 0.08f, Offset(size.width * 0.51f, size.height * 0.52f))
        drawCircle(Color(0xFFFFF4D0), size.width * 0.065f, Offset(size.width * 0.39f, size.height * 0.79f))
        drawCircle(Color(0xFFFFF4D0), size.width * 0.065f, Offset(size.width * 0.66f, size.height * 0.78f))
        drawCircle(gold, size.width * 0.13f, Offset(size.width * 0.50f, size.height * 0.14f))
    }
}

@Composable
private fun AccountProfileDetails(
    userId: Long,
    details: OnlineAccountProfile,
    saving: Boolean,
    error: String?,
    onSaveDetails: (String?, String?, String?) -> Unit,
    onEnableBirthday: (() -> Unit)?
) {
    var phone by rememberSaveable(userId, details.phone) { mutableStateOf(details.phone.orEmpty()) }
    var alternatePhone by rememberSaveable(userId, details.alternatePhone) {
        mutableStateOf(details.alternatePhone.orEmpty())
    }
    var birthday by rememberSaveable(userId, details.birthDate) { mutableStateOf(details.birthDate) }
    var datePickerOpen by rememberSaveable(userId) { mutableStateOf(false) }
    var saveRequested by rememberSaveable(userId) { mutableStateOf(false) }
    val phoneValue = normalizeContactPhone(phone)
    val alternatePhoneValue = normalizeContactPhone(alternatePhone)
    val phoneError = profilePhoneError(phone, phoneValue)
    val sameNumbers = phoneValue != null && alternatePhoneValue != null &&
        contactPhoneInInternationalFormat(phoneValue) == contactPhoneInInternationalFormat(alternatePhoneValue)
    val alternatePhoneError = profilePhoneError(alternatePhone, alternatePhoneValue)
        ?: "Usa un teléfono distinto del número de celular.".takeIf { sameNumbers }
    val changed = phoneValue != details.phone || alternatePhoneValue != details.alternatePhone ||
        birthday != details.birthDate
    val displayedDate = remember(birthday) { birthday?.let(::parseBirthDate)?.let(::formatBirthDate) }
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProfileSectionIcon(Icons.Outlined.AccountCircle)
                Text(
                    "Datos personales",
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium
                )
            }
            ProfilePhoneField(
                label = "Número de celular",
                value = phone,
                onValueChange = {
                    phone = it
                    saveRequested = false
                },
                error = phoneError,
                enabled = !saving
            )
            ProfilePhoneField(
                label = "Teléfono alternativo",
                value = alternatePhone,
                onValueChange = {
                    alternatePhone = it
                    saveRequested = false
                },
                error = alternatePhoneError,
                enabled = !saving,
                hint = "Opcional"
            )
            HorizontalDivider(color = colors.outlineVariant)
            Text("Fecha de nacimiento", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(
                onClick = {
                    focusManager.clearFocus()
                    datePickerOpen = true
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                shape = MaterialTheme.shapes.medium
            ) {
                Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(displayedDate ?: "Elegir fecha", Modifier.weight(1f).padding(start = 10.dp, end = 4.dp))
                Icon(
                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (birthday != null) {
                TextButton(
                    onClick = {
                        birthday = null
                        saveRequested = false
                    },
                    enabled = !saving
                ) { Text("Quitar fecha") }
            } else {
                Text(
                    "Añádela para recibir un saludo en tu cumpleaños.",
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Button(
                onClick = {
                    focusManager.clearFocus()
                    saveRequested = true
                    onSaveDetails(phoneValue, alternatePhoneValue, birthday)
                },
                enabled = changed && phoneError == null && alternatePhoneError == null && !saving,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                shape = MaterialTheme.shapes.medium
            ) {
                Text(if (saving && changed) "Guardando…" else "Guardar cambios")
            }
            if (saveRequested && !changed && !saving && error == null) {
                Text(
                    "Cambios guardados",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.primary
                )
            }
            if (onEnableBirthday != null) {
                TextButton(onClick = onEnableBirthday) { Text("Activar aviso de cumpleaños") }
            }
        }
    }

    if (datePickerOpen) {
        AccountBirthDatePicker(birthday, onDismiss = { datePickerOpen = false }) {
            if (birthday != it) saveRequested = false
            birthday = it
        }
    }
}

private fun profilePhoneError(value: String, normalized: String?): String? =
    "Usa un celular colombiano de 10 dígitos o un número internacional con +."
        .takeIf { value.isNotBlank() && normalized == null }

@Composable
private fun ProfilePhoneField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    enabled: Boolean,
    hint: String? = null
) {
    val supportingText = error ?: hint
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 30) onValueChange(it) },
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
        isError = error != null,
        supportingText = if (supportingText == null) null else ({ Text(supportingText) }),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        singleLine = true,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountBirthDatePicker(date: String?, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val localToday = remember { Calendar.getInstance(TimeZone.getTimeZone("America/Bogota")) }
    val currentYear = localToday.get(Calendar.YEAR)
    val earliestYear = minOf(1900, date?.take(4)?.toIntOrNull() ?: 1900)
    val maxDate = remember {
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(currentYear, localToday.get(Calendar.MONTH), localToday.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
    }
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = date?.let(::parseBirthDate)?.time,
        initialDisplayedMonthMillis = date?.let(::parseBirthDate)?.time ?: maxDate,
        yearRange = earliestYear..currentYear,
        initialDisplayMode = DisplayMode.Input,
        selectableDates = remember(maxDate) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= maxDate
            }
        }
    )
    EdMotorBottomSheet(
        title = { Text("Fecha de nacimiento") },
        onDismissRequest = onDismiss,
        bodyHorizontalPadding = 0.dp,
        text = { DatePicker(state = picker, title = null, headline = null) },
        confirmButton = {
            TextButton(
                onClick = {
                    picker.selectedDateMillis?.let { onSelect(birthDateIsoFormatter().format(Date(it))) }
                    onDismiss()
                },
                enabled = picker.selectedDateMillis != null
            ) { Text("Elegir fecha") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Volver") } }
    )
}

private fun parseBirthDate(value: String): Date? = runCatching { birthDateIsoFormatter().parse(value) }.getOrNull()

private fun birthDateIsoFormatter() = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
    timeZone = TimeZone.getTimeZone("UTC")
    isLenient = false
}

private fun formatBirthDate(date: Date): String =
    SimpleDateFormat("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-CO")).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(date)

@Composable
private fun ProfileAction(label: String, icon: ImageVector, onClick: () -> Unit, destructive: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
        ListItem(
            headlineContent = { Text(label) },
            leadingContent = { ProfileSectionIcon(icon, destructive) },
            trailingContent = if (destructive) null else {
                {
                    Icon(
                        Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            },
            colors = ListItemDefaults.colors(
                containerColor = colors.surfaceContainerLow,
                headlineColor = if (destructive) colors.error else colors.onSurface,
                trailingIconColor = colors.onSurfaceVariant
            )
        )
    }
}

@Composable
internal fun ProfileSectionIcon(icon: ImageVector, destructive: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (destructive) colors.errorContainer else colors.primaryContainer,
        contentColor = if (destructive) colors.onErrorContainer else colors.onPrimaryContainer
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}
