package com.example.edmotor.mileage

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

internal object MileageReminderNotifier {
    const val OPEN_GARAGE = "com.example.edmotor.action.OPEN_GARAGE"
    const val CONFIRM_VEHICLE = "com.example.edmotor.extra.CONFIRM_VEHICLE"
    private const val CHANNEL = "edmotor_preventive_mileage"
    private val preferenceRevision = MutableStateFlow(0)
    val changes = preferenceRevision.asStateFlow()

    private fun preferences(context: Context) = context.getSharedPreferences("preventive_mileage", Context.MODE_PRIVATE)

    fun hasPermission(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun enabled(context: Context, profile: String): Boolean =
        preferences(context).getBoolean("enabled:$profile", false) && hasPermission(context)

    @Synchronized
    fun setEnabled(context: Context, profile: String, enabled: Boolean) {
        val preferences = preferences(context)
        val edit = preferences.edit().putBoolean("enabled:$profile", enabled)
        if (!enabled) preferences.all.keys.filter { it.startsWith("sent:mileage:$profile:vehicle:") }.forEach(edit::remove)
        edit.apply()
        preferenceRevision.value++
        if (!enabled) cancelProfile(context, profile)
    }

    @Synchronized
    fun cancelProfile(context: Context, profile: String) {
        val manager = NotificationManagerCompat.from(context)
        preferences(context).all.keys.filter { it.startsWith("vehicle:$profile:vehicle:") }.forEach { key ->
            PreventiveService.entries.forEach { manager.cancel(tag(key.removePrefix("vehicle:"), it), 1) }
        }
    }

    @Synchronized
    fun synchronize(
        context: Context,
        profile: String,
        vehicleKey: String,
        vehicleLabel: String,
        confirmedKm: Int,
        confirmedAtMillis: Long?,
        totalMeters: Long,
        targets: List<MileageServiceTarget>?
    ) {
        val previous = snapshot(context, vehicleKey)
        val anchor = previous?.anchorMeters?.takeIf {
            previous.confirmedKm == confirmedKm && previous.confirmedAtMillis == confirmedAtMillis && it <= totalMeters
        } ?: totalMeters
        val next = MileageSnapshot(
            profile, vehicleLabel, confirmedKm, confirmedAtMillis, anchor, targets ?: previous?.targets.orEmpty()
        )
        if (next != previous) {
            preferences(context).edit().putString("vehicle:$vehicleKey", next.encode()).apply()
        }
        check(context, vehicleKey, totalMeters)
    }

    fun estimate(
        context: Context, vehicleKey: String, confirmedKm: Int?, confirmedAtMillis: Long?, totalMeters: Long
    ): Int? {
        val saved = snapshot(context, vehicleKey) ?: return null
        if (confirmedKm != saved.confirmedKm || confirmedAtMillis != saved.confirmedAtMillis) return null
        return estimatedMileageKm(saved.confirmedKm, saved.anchorMeters, totalMeters)
    }

    @Synchronized
    fun check(context: Context, vehicleKey: String, totalMeters: Long) {
        val saved = snapshot(context, vehicleKey) ?: return
        if (!enabled(context, saved.profile)) return
        val preferences = preferences(context)
        val manager = NotificationManagerCompat.from(context)
        val estimated = estimatedMileageKm(saved.confirmedKm, saved.anchorMeters, totalMeters)
        val mileage = maxOf(saved.confirmedKm, estimated ?: saved.confirmedKm)
        for (service in PreventiveService.entries) {
            val target = saved.targets.firstOrNull { it.service == service }
            val level = target?.noticeAt(mileage)
            val tag = tag(vehicleKey, service)
            val mark = target?.let { "sent:$tag:${it.maintenanceId}" }
            if (target == null || level == null || level == MileageNotice.ON_TRACK) {
                manager.cancel(tag, 1)
                if (mark != null && preferences.contains(mark)) preferences.edit().remove(mark).apply()
                continue
            }
            val usedEstimate = target.noticeAt(saved.confirmedKm) != level
            if (preferences.getInt(mark, 0) == level.ordinal) continue
            val title = if (level == MileageNotice.DUE) "${service.label} pendiente" else "${service.label} próximo"
            val source = if (usedEstimate) "${formatKm(mileage)} estimados por GPS" else "${formatKm(saved.confirmedKm)} confirmados"
            val detail = "${saved.vehicleLabel} · $source. Último cambio a ${formatKm(target.lastMileageKm)}. " +
                "Próximo a ${formatKm(target.nextMileageKm)}. Toca para confirmar el kilometraje del tablero."
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                data = Uri.Builder().scheme("edmotor").authority("mileage").appendPath(vehicleKey).build()
                putExtra(OPEN_GARAGE, true)
                putExtra(CONFIRM_VEHICLE, vehicleKey)
            }
            val action = intent?.let {
                PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(detail)
                .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                .setContentIntent(action)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .build()
            ensureChannel(context)
            try {
                manager.notify(tag, 1, notification)
                preferences.edit().putInt(mark, level.ordinal).apply()
            } catch (_: SecurityException) {
                // Permission can be withdrawn while a trip is active.
            }
        }
    }

    private fun snapshot(context: Context, vehicleKey: String): MileageSnapshot? =
        preferences(context).getString("vehicle:$vehicleKey", null)?.let { raw ->
            runCatching { MileageSnapshot.decode(raw) }.getOrNull()
        }

    private fun tag(vehicleKey: String, service: PreventiveService) = "mileage:$vehicleKey:${service.name}"

    private fun formatKm(km: Int) = "${NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CO")).format(km)} km"

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Avisos de mantenimiento", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }
}

private data class MileageSnapshot(
    val profile: String,
    val vehicleLabel: String,
    val confirmedKm: Int,
    val confirmedAtMillis: Long?,
    val anchorMeters: Long,
    val targets: List<MileageServiceTarget>
) {
    fun encode(): String = JSONObject()
        .put("profile", profile)
        .put("label", vehicleLabel)
        .put("km", confirmedKm)
        .put("confirmedAt", confirmedAtMillis)
        .put("anchor", anchorMeters)
        .put("targets", JSONArray().apply {
            targets.forEach { target ->
                put(JSONObject().put("service", target.service.name).put("id", target.maintenanceId)
                    .put("last", target.lastMileageKm).put("next", target.nextMileageKm))
            }
        }).toString()

    companion object {
        fun decode(raw: String): MileageSnapshot {
            val json = JSONObject(raw)
            val targets = json.getJSONArray("targets")
            return MileageSnapshot(
                json.getString("profile"), json.getString("label"), json.getInt("km"),
                json.optLong("confirmedAt", -1L).takeIf { it >= 0L }, json.getLong("anchor"),
                List(targets.length()) { index ->
                    val target = targets.getJSONObject(index)
                    MileageServiceTarget(
                        PreventiveService.valueOf(target.getString("service")), target.getLong("id"),
                        target.getInt("last"), target.getInt("next")
                    )
                }
            )
        }
    }
}
