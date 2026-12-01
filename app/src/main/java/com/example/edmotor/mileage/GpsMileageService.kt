package com.example.edmotor.mileage

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

internal class GpsMileageService : Service(), LocationListener {
    private val handler = Handler(Looper.getMainLooper())
    private var locationManager: LocationManager? = null
    private var session: GpsMileageSession? = null
    private var distance = GpsTripDistance()
    private var tripMeters = 0.0
    private var baseMeters = 0L
    private var startedAtMillis = 0L
    private val onSignalTimeout = Runnable { session?.let { GpsMileageTracker.onSignalLost(it.id) } }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val requestedSession = intent?.getStringExtra(EXTRA_SESSION)
        if (intent?.action == ACTION_STOP) {
            return if (GpsMileageTracker.disableFromNotification(this, requestedSession)) START_NOT_STICKY
            else keepExistingService(startId)
        }

        if (intent != null && (intent.action != ACTION_START || requestedSession == null)) return keepExistingService(startId)
        val next = GpsMileageTracker.sessionForStart(this, requestedSession) ?: return keepExistingService(startId)
        if (session == next) return START_STICKY

        stopLocationUpdates()
        session = next
        distance = GpsTripDistance()
        tripMeters = 0.0
        baseMeters = GpsMileageTracker.totalMeters(this, next.vehicleKey)
        startedAtMillis = SystemClock.elapsedRealtime()
        if (!GpsMileageTracker.hasPrecisePermission(this)) {
            endTracking("Activa la ubicación precisa para reanudar el seguimiento GPS.")
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, trackingNotification(next.id),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
            val manager = getSystemService(LocationManager::class.java)
            if (manager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true) {
                locationManager = manager
                manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 8_000L, 0f, this, Looper.getMainLooper())
            } else {
                endTracking("Activa la ubicación del celular para reanudar el seguimiento.")
            }
        } catch (_: SecurityException) {
            endTracking("Revisa el permiso de ubicación para reanudar el seguimiento GPS.")
        } catch (_: IllegalStateException) {
            endTracking("Vuelve a abrir EdMotor para reanudar el seguimiento GPS.")
        } catch (_: IllegalArgumentException) {
            endTracking("El GPS no está disponible en este dispositivo.")
        }
        return if (session == null) START_NOT_STICKY else START_STICKY
    }

    override fun onLocationChanged(location: Location) {
        val currentSession = session?.id ?: return
        if (!GpsMileageTracker.isActive(currentSession)) return
        if (!location.hasAccuracy()) return
        val observedAt = location.elapsedRealtimeNanos / 1_000_000L
        if (observedAt < startedAtMillis || SystemClock.elapsedRealtime() - observedAt !in 0L..15_000L) return

        val traveled = distance.add(
            GpsTripFix(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = location.accuracy,
                elapsedMillis = observedAt,
                speedMetersPerSecond = location.speed.takeIf { location.hasSpeed() },
                speedAccuracyMetersPerSecond = if (Build.VERSION.SDK_INT >= 26 && location.hasSpeedAccuracy()) {
                    location.speedAccuracyMetersPerSecond
                } else null
            )
        ) ?: return
        tripMeters += traveled
        GpsMileageTracker.update(this, currentSession, tripMeters.toLong(), baseMeters)
        handler.removeCallbacks(onSignalTimeout)
        handler.postDelayed(onSignalTimeout, 25_000L)
    }

    override fun onProviderEnabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) {
            startedAtMillis = SystemClock.elapsedRealtime()
            session?.let { GpsMileageTracker.onSignalLost(it.id) }
        }
    }

    override fun onProviderDisabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) {
            handler.removeCallbacks(onSignalTimeout)
            distance = GpsTripDistance()
            session?.let {
                GpsMileageTracker.onSignalLost(it.id, "El seguimiento se reanudará cuando actives la ubicación del celular.")
            }
        }
    }

    @Deprecated("Location provider status is no longer reported on Android Q and later.")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    override fun onDestroy() {
        stopLocationUpdates()
        session?.let { GpsMileageTracker.finish(this, it.id) }
        session = null
        super.onDestroy()
    }

    private fun endTracking(error: String) {
        stopLocationUpdates()
        session?.let { GpsMileageTracker.finish(this, it.id, error) }
        session = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun keepExistingService(startId: Int): Int {
        if (session != null) return START_STICKY
        stopSelf(startId)
        return START_NOT_STICKY
    }

    private fun stopLocationUpdates() {
        handler.removeCallbacks(onSignalTimeout)
        // Android can revoke location permission while the service is active.
        runCatching { locationManager?.removeUpdates(this) }
        locationManager = null
    }

    private fun trackingNotification(session: String): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Seguimiento de kilometraje", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val stop = PendingIntent.getService(
            this, 1, Intent(this, GpsMileageService::class.java)
                .setAction(ACTION_STOP)
                .putExtra(EXTRA_SESSION, session), flags
        )
        val launch = packageManager.getLaunchIntentForPackage(packageName)
            ?.putExtra(MileageReminderNotifier.OPEN_GARAGE, true)?.let {
                PendingIntent.getActivity(this, 2, it, flags)
            }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Kilometraje automático activo")
            .setContentText("EdMotor está estimando la distancia del vehículo.")
            .setContentIntent(launch)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0, "Desactivar GPS", stop)
            .build()
    }

    internal companion object {
        const val ACTION_START = "com.example.edmotor.mileage.START"
        const val EXTRA_SESSION = "mileage_session"
        private const val ACTION_STOP = "com.example.edmotor.mileage.STOP"
        private const val CHANNEL_ID = "edmotor_gps_trip"
        private const val NOTIFICATION_ID = 6130
    }
}
