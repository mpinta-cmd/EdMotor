package com.example.edmotor.online

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException

internal data class OnlineBusinessNotificationLink(
    val project: String,
    val userId: Long,
    val eventId: Long,
    val kind: String,
    val targetId: Long
)

internal object OnlineBusinessNotifications {
    private const val PREFERENCES = "edmotor_online_notifications"
    private const val CHANNEL = "edmotor_online_business"
    private const val NOTIFICATION_ID = 1
    private const val PAGE_SIZE = 100
    private const val ACTION_OPEN_EVENT = "com.example.edmotor.action.OPEN_BUSINESS_EVENT"
    private const val EXTRA_PROJECT = "project"
    private const val EXTRA_ACCOUNT = "account"
    private const val EXTRA_EVENT = "event"
    private const val EXTRA_KIND = "kind"
    private const val EXTRA_TARGET = "target"
    private val projectFormat = Regex("[a-f0-9]{64}")
    private val pollMutex = Mutex()

    private data class SessionScope(val userId: Long, val authDigest: String)
    private enum class Delivery { DELIVERED, PAUSED, RETRY }

    private enum class EventKind(val title: String, val detail: String) {
        APPOINTMENT_REQUESTED("Nueva solicitud de cita", "solicitó una cita. Ábrela para revisar los detalles."),
        APPOINTMENT_ACCEPTED("Cita aceptada", "El taller aceptó tu cita. Revisa los detalles en EdMotor."),
        APPOINTMENT_REJECTED("Cita rechazada", "El taller rechazó tu solicitud. Consulta el detalle en EdMotor."),
        ORDER_REQUESTED("Nuevo pedido", "hizo un pedido. Ábrelo para revisar los repuestos solicitados."),
        ORDER_ACCEPTED("Pedido aceptado", "El taller aceptó tu pedido. Consulta el estado en EdMotor."),
        ORDER_REJECTED("Pedido rechazado", "El taller rechazó tu pedido. Consulta el detalle en EdMotor."),
        ORDER_READY("Pedido listo para recoger", "El taller aceptó tu pedido. Ya puedes pasar a recogerlo.");

        fun message(clientName: String?): String = when (this) {
            APPOINTMENT_REQUESTED, ORDER_REQUESTED -> {
                val client = clientName?.trim()?.takeIf(String::isNotBlank) ?: "Un cliente"
                "$client $detail"
            }
            else -> detail
        }

        companion object {
            fun parse(kind: String?): EventKind? = entries.firstOrNull { it.name == kind }
        }
    }

    fun hasPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun hasPreference(context: Context, project: String, userId: Long): Boolean =
        preferences(context).contains(preferenceKey(project, userId))

    fun isEnabled(context: Context, project: String, userId: Long): Boolean =
        preferences(context).getBoolean(preferenceKey(project, userId), false)

    @Synchronized
    fun activate(context: Context, project: String, userId: Long, auth: String) {
        val preferences = preferences(context)
        val scope = SessionScope(userId, authDigest(auth))
        val previous = activeScope(context, project)
        if (previous != scope) {
            preferences.edit()
                .putString(activeScopeKey(project), "$userId:${scope.authDigest}")
                .commit()
            if (previous?.userId != userId) cancelVisible(context, project)
        }
        if (isEnabled(context, project, userId)) OnlineBusinessNotificationWorker.schedule(context, project)
    }

    @Synchronized
    fun deactivate(context: Context, project: String) {
        preferences(context).edit()
            .remove(activeScopeKey(project))
            .commit()
        OnlineBusinessNotificationWorker.cancel(context, project)
        cancelVisible(context, project)
    }

    @Synchronized
    fun setEnabled(context: Context, project: String, userId: Long, enabled: Boolean) {
        if (activeScope(context, project)?.userId != userId) return
        preferences(context).edit().putBoolean(preferenceKey(project, userId), enabled).commit()
        if (enabled) {
            OnlineBusinessNotificationWorker.schedule(context, project)
        } else {
            OnlineBusinessNotificationWorker.cancel(context, project)
            cancelVisible(context, project)
        }
    }

    /** Returns false when the same session can retry a temporary request failure. */
    suspend fun poll(context: Context, api: OnlineApi, userId: Long, auth: String): Boolean {
        val scope = SessionScope(userId, authDigest(auth))
        return withContext(Dispatchers.IO) {
            pollMutex.withLock { deliverAvailable(context, api, scope, auth) }
        }
    }

    suspend fun pollSavedSession(context: Context, api: OnlineApi): Boolean = withContext(Dispatchers.IO) {
        val scope = activeScope(context, api.project) ?: return@withContext true
        if (!canDeliver(context, api.project, scope)) return@withContext true
        val token = try {
            OnlineSession(context, api.project).load()
        } catch (_: IOException) {
            return@withContext false
        } catch (_: GeneralSecurityException) {
            return@withContext false
        }
        val auth = token?.let { "Bearer $it" }
        if (auth == null || scope.authDigest != authDigest(auth)) {
            deactivateIfCurrent(context, api.project, scope)
            return@withContext true
        }
        pollMutex.withLock { deliverAvailable(context, api, scope, auth) }
    }

    private suspend fun deliverAvailable(context: Context, api: OnlineApi, scope: SessionScope, auth: String): Boolean {
        val project = api.project
        val preferences = preferences(context)
        val key = cursorKey(project, scope.userId)
        var after = preferences.getLong(key, 0L)
        while (canDeliver(context, project, scope)) {
            coroutineContext.ensureActive()
            val events = try {
                api.service.businessNotifications(auth, after, PAGE_SIZE)
            } catch (_: IOException) {
                return false
            } catch (error: HttpException) {
                error.response()?.errorBody()?.close()
                if (error.code() == 401) deactivateIfCurrent(context, project, scope)
                return error.code() !in 500..599 && error.code() != 429 && error.code() != 408
            }
            if (events.isEmpty()) break
            val unread = events.filter { it.id > after }.sortedBy { it.id }
            if (unread.isEmpty()) break
            for (event in unread) {
                coroutineContext.ensureActive()
                if (event.id <= after) continue
                when (deliverEvent(context, project, scope, event)) {
                    Delivery.DELIVERED -> after = event.id
                    Delivery.PAUSED -> return true
                    Delivery.RETRY -> return false
                }
            }
            if (events.size < PAGE_SIZE) break
        }
        return true
    }

    @Synchronized
    private fun deliverEvent(context: Context, project: String, scope: SessionScope, event: OnlineBusinessEvent): Delivery {
        if (!canDeliver(context, project, scope)) return Delivery.PAUSED
        val kind = EventKind.parse(event.kind)
        if (kind != null && event.targetId > 0 && !post(context, project, scope.userId, event, kind)) {
            return Delivery.PAUSED
        }
        return if (preferences(context).edit().putLong(cursorKey(project, scope.userId), event.id).commit()) {
            Delivery.DELIVERED
        } else {
            Delivery.RETRY
        }
    }

    fun intentLink(intent: Intent): OnlineBusinessNotificationLink? {
        if (intent.action != ACTION_OPEN_EVENT) return null
        val project = intent.getStringExtra(EXTRA_PROJECT) ?: return null
        val userId = intent.getLongExtra(EXTRA_ACCOUNT, 0)
        val eventId = intent.getLongExtra(EXTRA_EVENT, 0)
        val kind = intent.getStringExtra(EXTRA_KIND) ?: return null
        val targetId = intent.getLongExtra(EXTRA_TARGET, 0)
        if (!projectFormat.matches(project) || userId <= 0 || eventId <= 0 || targetId <= 0 ||
            EventKind.parse(kind) == null
        ) return null
        return OnlineBusinessNotificationLink(project, userId, eventId, kind, targetId)
    }

    @Suppress("MissingPermission")
    private fun post(
        context: Context, project: String, userId: Long, event: OnlineBusinessEvent, kind: EventKind
    ): Boolean {
        ensureChannel(context)
        val tag = "${tagPrefix(project)}$userId:${event.id}"
        val intent = Intent(context, OnlineActivity::class.java).apply {
            action = ACTION_OPEN_EVENT
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.Builder().scheme("edmotor").authority("business")
                .appendPath(project).appendPath(userId.toString()).appendPath(event.id.toString()).build()
            putExtra(EXTRA_PROJECT, project)
            putExtra(EXTRA_ACCOUNT, userId)
            putExtra(EXTRA_EVENT, event.id)
            putExtra(EXTRA_KIND, event.kind)
            putExtra(EXTRA_TARGET, event.targetId)
        }
        val openEvent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val publicNotification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("EdMotor")
            .setContentText("Tienes una novedad.")
            .build()
        val detail = kind.message(event.clientName)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(kind.title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setContentIntent(openEvent)
            .setWhen(event.createdAtMillis)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(tag, NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Citas y pedidos", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun cancelVisible(context: Context, project: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val prefix = tagPrefix(project)
        manager.activeNotifications.filter { it.tag?.startsWith(prefix) == true }.forEach {
            manager.cancel(it.tag, it.id)
        }
    }

    private fun canDeliver(context: Context, project: String, scope: SessionScope): Boolean =
        activeScope(context, project) == scope && isEnabled(context, project, scope.userId) &&
            hasPermission(context) && channelAllowed(context)

    private fun channelAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 ||
            context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(CHANNEL)?.importance !=
            NotificationManager.IMPORTANCE_NONE

    private fun activeScope(context: Context, project: String): SessionScope? {
        val raw = preferences(context).getString(activeScopeKey(project), null) ?: return null
        val userId = raw.substringBefore(':').toLongOrNull()?.takeIf { it > 0 } ?: return null
        return SessionScope(userId, raw.substringAfter(':'))
    }

    @Synchronized
    private fun deactivateIfCurrent(context: Context, project: String, scope: SessionScope) {
        if (activeScope(context, project) == scope) deactivate(context, project)
    }

    private fun authDigest(auth: String) = MessageDigest.getInstance("SHA-256")
        .digest(auth.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun preferences(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private fun activeScopeKey(project: String) = "active:$project"
    private fun preferenceKey(project: String, userId: Long) = "enabled:$project:$userId"
    private fun cursorKey(project: String, userId: Long) = "cursor:$project:$userId"
    private fun tagPrefix(project: String) = "edmotor:business:$project:"
}
