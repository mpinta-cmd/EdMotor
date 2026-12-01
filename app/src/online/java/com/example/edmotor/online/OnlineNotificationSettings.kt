package com.example.edmotor.online

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.edmotor.mileage.MileageReminderNotifier
import com.example.edmotor.model.UserRole
import com.example.edmotor.ui.components.EdMotorBottomSheet

private enum class NotificationSelection { WORKSHOP_ACTIVITY, MILEAGE, BOTH, BIRTHDAY }

@Composable
internal fun OnlineNotificationSettings(
    vm: OnlineViewModel,
    user: OnlineUser,
    vehicles: List<OnlineVehicle>,
    onboarding: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val client = user.role == UserRole.CLIENT.name
    val profile = vm.onlineProfileScope(user.id)
    val mileageRevision by MileageReminderNotifier.changes.collectAsStateWithLifecycle()
    val accountProfile by vm.accountProfile.collectAsStateWithLifecycle()
    val birthdaySaved = accountProfile.data?.birthDate != null
    var systemAllowed by remember { mutableStateOf(OnlineBusinessNotifications.hasPermission(context)) }
    var birthdayAllowed by remember { mutableStateOf(OnlineBirthdayNotifications.hasPermission(context)) }
    var businessAllowed by remember(user.id) { mutableStateOf(vm.businessNotificationPreference(user.id) == true) }
    var pending by rememberSaveable(user.id) { mutableStateOf<NotificationSelection?>(null) }
    var systemSettingsNeeded by rememberSaveable(user.id) { mutableStateOf(false) }
    val mileageAllowed = remember(profile, mileageRevision, systemAllowed) {
        MileageReminderNotifier.enabled(context, profile)
    }

    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemAllowed = OnlineBusinessNotifications.hasPermission(context)
                birthdayAllowed = OnlineBirthdayNotifications.hasPermission(context)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    fun updateBusiness(enabled: Boolean) {
        vm.setBusinessNotifications(user.id, enabled)
        businessAllowed = enabled
    }

    fun updateMileage(enabled: Boolean) = setOnlineMileageAlerts(
        context, profile, vehicles.filter { it.clientId == user.id }, enabled
    )

    fun enable(choice: NotificationSelection) {
        if (choice == NotificationSelection.WORKSHOP_ACTIVITY || choice == NotificationSelection.BOTH) {
            updateBusiness(true)
        }
        if (client && (choice == NotificationSelection.MILEAGE || choice == NotificationSelection.BOTH)) {
            updateMileage(true)
        }
        birthdayAllowed = OnlineBirthdayNotifications.hasPermission(context)
        vm.updateBirthdaySchedule()
        if (onboarding) onClose()
    }

    fun defer() {
        if (onboarding) updateBusiness(false)
        onClose()
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val requested = pending
        pending = null
        systemAllowed = OnlineBusinessNotifications.hasPermission(context)
        if (granted && systemAllowed && requested != null) enable(requested)
        else systemSettingsNeeded = true
    }

    fun request(choice: NotificationSelection) {
        if (systemAllowed) {
            if (choice == NotificationSelection.BIRTHDAY && !birthdayAllowed && Build.VERSION.SDK_INT >= 26) {
                context.startActivity(
                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, OnlineBirthdayNotifications.CHANNEL)
                )
            } else {
                enable(choice)
            }
        } else if (Build.VERSION.SDK_INT >= 33 && !systemSettingsNeeded && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pending = choice
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val settings = if (Build.VERSION.SDK_INT >= 26) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            }
            context.startActivity(settings)
        }
    }

    EdMotorBottomSheet(
        onDismissRequest = ::defer,
        title = { Text(if (onboarding) "Activa tus notificaciones" else "Notificaciones") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (onboarding) {
                    Text(
                        if (client) "Recibe las respuestas del taller, los avisos de recogida y los próximos cambios de aceite y correa."
                        else "Recibe un aviso cuando un cliente solicite una cita o envíe un pedido al taller."
                    )
                } else {
                    NotificationPreference("Pedidos y citas", businessAllowed && systemAllowed) { enabled ->
                        if (enabled) request(NotificationSelection.WORKSHOP_ACTIVITY) else updateBusiness(false)
                    }
                    if (client) {
                        NotificationPreference("Aceite y correa de distribución", mileageAllowed) { enabled ->
                            if (enabled) request(NotificationSelection.MILEAGE) else updateMileage(false)
                        }
                    }
                    if (birthdaySaved) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Saludo de cumpleaños", modifier = Modifier.weight(1f))
                            if (birthdayAllowed) {
                                Text("Activo", style = MaterialTheme.typography.labelLarge)
                            } else {
                                TextButton(onClick = { request(NotificationSelection.BIRTHDAY) }) { Text("Activar") }
                            }
                        }
                    }
                }
                if (!systemAllowed && (systemSettingsNeeded || !onboarding)) {
                    Text("Android debe permitir las notificaciones de EdMotor.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (onboarding) {
                Button(onClick = { request(if (client) NotificationSelection.BOTH else NotificationSelection.WORKSHOP_ACTIVITY) }) {
                    Text(if (systemSettingsNeeded && !systemAllowed) "Abrir ajustes de Android" else "Activar avisos")
                }
            } else {
                TextButton(onClick = onClose) { Text("Cerrar") }
            }
        },
        dismissButton = if (onboarding) ({ TextButton(onClick = ::defer) { Text("Ahora no") } }) else null
    )
}

@Composable
private fun NotificationPreference(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
