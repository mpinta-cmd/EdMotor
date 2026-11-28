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
    private var session: String? = null
    private var distance = GpsTripDistance()
    private var tripMeters = 0.0
    private var baseMeters = 0L
    private var startedAtMillis = 0L
    private val onSignalTimeout = Runnable { session?.let(GpsMileageTracker::onSignalLost) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val requestedSession = intent?.getStringExtra(EXTRA_SESSION)
        if (intent?.action == ACTION_STOP) {
            if (requestedSession != null && requestedSession == session) endTrip()
            else if (session == null) stopSelf(startId)
            return START_NOT_STICKY
        }

        val vehicleKey = intent?.getStringExtra(EXTRA_VEHICLE)
        if (intent?.action != ACTION_START || requestedSession == null || vehicleKey == null ||
            !GpsMileageTracker.isActive(requestedSession)
        ) {
            if (session == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (session == requestedSession) return START_NOT_STICKY

        stopLocationUpdates()
        session = requestedSession
        distance = GpsTripDistance()
        tripMeters = 0.0
        baseMeters = GpsMileageTracker.totalMeters(this, vehicleKey)
        startedAtMillis = SystemClock.elapsedRealtime()
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, tripNotification(requestedSession),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
            val manager = getSystemService(LocationManager::class.java)
            if (manager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true) {
                locationManager = manager
                manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5_000L, 0f, this, Looper.getMainLooper())
            } else {
                endTrip("Activa el GPS del celular y vuelve a iniciar el viaje.")
            }
        } catch (_: SecurityException) {
            endTrip("Revisa el permiso de ubicación para iniciar el viaje.")
        } catch (_: IllegalStateException) {
            endTrip("Abre Mi Garaje para iniciar el viaje por GPS.")
        } catch (_: IllegalArgumentException) {
            endTrip("El GPS no está disponible en este dispositivo.")
        }
        return START_NOT_STICKY
    }

    override fun onLocationChanged(location: Location) {
        val currentSession = session ?: return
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
                speedMetersPerSecond = location.speed.takeIf { location.hasSpeed() }
            )
        ) ?: return
        tripMeters += traveled
        GpsMileageTracker.update(this, currentSession, tripMeters.toLong(), baseMeters)
        handler.removeCallbacks(onSignalTimeout)
        handler.postDelayed(onSignalTimeout, 25_000L)
    }

    override fun onProviderEnabled(provider: String) = Unit

    override fun onProviderDisabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) {
            endTrip("El GPS se apagó. Cuando vuelvas a activarlo, inicia otro viaje desde Mi Garaje.")
        }
    }

    @Deprecated("Location provider status is no longer reported on Android Q and later.")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    override fun onDestroy() {
        stopLocationUpdates()
        session?.let { GpsMileageTracker.finish(it) }
        session = null
        super.onDestroy()
    }

    private fun endTrip(error: String? = null) {
        stopLocationUpdates()
        session?.let { GpsMileageTracker.finish(it, error) }
        session = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopLocationUpdates() {
        handler.removeCallbacks(onSignalTimeout)
        // Android can revoke location permission while the service is active.
        runCatching { locationManager?.removeUpdates(this) }
        locationManager = null
    }

    private fun tripNotification(session: String): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Viajes por GPS", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val stop = PendingIntent.getService(
            this, 1, Intent(this, GpsMileageService::class.java)
                .setAction(ACTION_STOP)
                .putExtra(EXTRA_SESSION, session), flags
        )
        val launch = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 2, it, flags)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Viaje por GPS en curso")
            .setContentText("EdMotor está estimando la distancia del vehículo.")
            .setContentIntent(launch)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0, "Terminar viaje", stop)
            .build()
    }

    internal companion object {
        const val ACTION_START = "com.example.edmotor.mileage.START"
        const val EXTRA_SESSION = "mileage_session"
        const val EXTRA_VEHICLE = "mileage_vehicle"
        private const val ACTION_STOP = "com.example.edmotor.mileage.STOP"
        private const val CHANNEL_ID = "edmotor_gps_trip"
        private const val NOTIFICATION_ID = 6130
    }
}
