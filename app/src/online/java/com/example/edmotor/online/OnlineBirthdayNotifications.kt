package com.example.edmotor.online

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.edmotor.BuildConfig
import com.example.edmotor.model.UserRole
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

internal data class OnlineBirthdayLink(val project: String, val userId: Long, val year: Int)

internal class OnlineBirthdayWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val delivered = OnlineBirthdayNotifications.deliver(
            applicationContext,
            inputData.getString("project"),
            inputData.getString("revision"),
            inputData.getInt("year", 0)
        )
        if (delivered) Result.success() else Result.retry()
    }
}

internal object OnlineBirthdayNotifications {
    private const val PREFERENCES = "edmotor_online_birthdays"
    const val CHANNEL = "edmotor_online_birthdays"
    private const val NOTIFICATION_ID = 1
    private const val GREETING_HOUR = 9
    private const val ACTION = "com.example.edmotor.action.OPEN_BIRTHDAY_PROFILE"
    private const val EXTRA_PROJECT = "project"
    private const val EXTRA_ACCOUNT = "account"
    private const val EXTRA_YEAR = "year"
    private val projectFormat = Regex("[a-f0-9]{64}")
    private val dateFormat = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
    private val bogota = TimeZone.getTimeZone("America/Bogota")

    private data class Birthday(val month: Int, val day: Int) {
        fun occurrence(year: Int): GregorianCalendar = GregorianCalendar(bogota).apply {
            // February 29 birthdays are celebrated on February 28 in non-leap years.
            val dayOfMonth = if (month == 2 && day == 29 && !isLeapYear(year)) 28 else day
            clear()
            set(year, month - 1, dayOfMonth, GREETING_HOUR, 0)
        }
    }

    private data class Scope(val userId: Long, val birthday: Birthday, val revision: String)

    fun celebrationYear(birthDate: String?): Int? {
        val now = GregorianCalendar(bogota)
        val birthday = parseBirthday(birthDate) ?: return null
        val year = now.get(Calendar.YEAR)
        return year.takeIf { birthday.occurrence(year).get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) }
    }

    fun hasPermission(context: Context): Boolean = OnlineBusinessNotifications.hasPermission(context) &&
        (Build.VERSION.SDK_INT < 26 ||
            context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)?.importance !=
            NotificationManager.IMPORTANCE_NONE)

    @Synchronized
    fun update(context: Context, project: String, user: OnlineUser, birthDate: String?) {
        if (!projectFormat.matches(project) || user.id <= 0 ||
            user.role !in setOf(UserRole.CLIENT.name, UserRole.WORKSHOP.name)
        ) return
        val birthday = parseBirthday(birthDate)
        if (birthday == null) {
            cancel(context, project)
            return
        }
        ensureChannel(context)
        setBirthday(context, project, user.id, birthday)
    }

    @Synchronized
    fun cancel(context: Context, project: String) {
        activeScope(context, project)?.let { cancel(context, project, it.userId) }
    }

    @Synchronized
    fun cancel(context: Context, project: String, userId: Long) {
        if (activeScope(context, project)?.userId == userId) {
            preferences(context).edit().remove(activeKey(project)).commit()
        }
        val tag = accountTag(project, userId)
        WorkManager.getInstance(context.applicationContext).cancelAllWorkByTag(tag)
        NotificationManagerCompat.from(context).cancel(tag, NOTIFICATION_ID)
    }

    fun link(intent: Intent?): OnlineBirthdayLink? {
        if (intent?.action != ACTION) return null
        val project = intent.getStringExtra(EXTRA_PROJECT) ?: return null
        val userId = intent.getLongExtra(EXTRA_ACCOUNT, 0)
        val year = intent.getIntExtra(EXTRA_YEAR, 0)
        if (!projectFormat.matches(project) || userId <= 0 || year !in 1..9999) return null
        return OnlineBirthdayLink(project, userId, year)
    }

    fun isScheduledLink(context: Context, link: OnlineBirthdayLink): Boolean {
        val scope = activeScope(context, link.project) ?: return false
        val today = GregorianCalendar(bogota)
        return scope.userId == link.userId && today.get(Calendar.YEAR) == link.year &&
            scope.birthday.occurrence(link.year).get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
    }

    /** Returns false when WorkManager should retry a temporary error. */
    suspend fun deliver(context: Context, project: String?, revision: String?, year: Int): Boolean {
        if (project == null || !projectFormat.matches(project) || year !in 1..9999) return true
        val scope = activeScope(context, project)?.takeIf { it.revision == revision } ?: return true
        val now = System.currentTimeMillis()
        val start = scope.birthday.occurrence(year)
        val end = (start.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
        }.timeInMillis
        if (now < start.timeInMillis) return false
        if (now >= end || sentYear(context, project, scope.userId) >= year || !hasPermission(context)) {
            return finish(context, project, scope, year)
        }

        val api = OnlineApi.fromUrl(BuildConfig.EDMOTOR_ONLINE_URL, BuildConfig.DEBUG)
            ?.takeIf { it.project == project } ?: return true
        val session = OnlineSession(context, project)
        val token = try {
            session.load() ?: return cancelCurrent(context, project, scope)
        } catch (_: IOException) {
            return false
        } catch (_: GeneralSecurityException) {
            return false
        }
        val updatedBirthday = try {
            val auth = "Bearer $token"
            val user = api.service.me(auth)
            if (user.id != scope.userId || user.role !in setOf(UserRole.CLIENT.name, UserRole.WORKSHOP.name)) {
                return cancelCurrent(context, project, scope)
            }
            val date = api.service.accountProfile(auth).birthDate
            parseBirthday(date)
        } catch (_: IOException) {
            scope.birthday
        } catch (error: HttpException) {
            error.response()?.errorBody()?.close()
            when (error.code()) {
                // A generic local reminder can still greet a profile whose API session timed out.
                401, 408, 429, in 500..599 -> scope.birthday
                403 -> return cancelCurrent(context, project, scope)
                else -> return finish(context, project, scope, year)
            }
        }
        try {
            if (session.load() != token) return true
        } catch (_: IOException) {
            return false
        } catch (_: GeneralSecurityException) {
            return false
        }
        return if (updatedBirthday != scope.birthday) {
            reconcile(context, project, scope, updatedBirthday)
        } else {
            deliverVerified(context, project, scope, year, start.timeInMillis, end)
        }
    }

    @Synchronized
    private fun reconcile(context: Context, project: String, scope: Scope, birthday: Birthday?): Boolean {
        if (activeScope(context, project) == scope) {
            if (birthday == null) cancel(context, project, scope.userId)
            else setBirthday(context, project, scope.userId, birthday)
        }
        return true
    }

    @Synchronized
    private fun cancelCurrent(context: Context, project: String, scope: Scope): Boolean {
        if (activeScope(context, project) == scope) cancel(context, project, scope.userId)
        return true
    }

    @Synchronized
    private fun finish(context: Context, project: String, scope: Scope, year: Int): Boolean {
        if (activeScope(context, project) == scope) schedule(context, project, scope, year + 1)
        return true
    }

    private fun setBirthday(context: Context, project: String, userId: Long, birthday: Birthday) {
        val previous = activeScope(context, project)
        val scope = previous?.takeIf { it.userId == userId && it.birthday == birthday } ?: run {
            previous?.let { cancel(context, project, it.userId) }
            val newScope = Scope(userId, birthday, UUID.randomUUID().toString())
            val packed = "$userId:${birthday.month}:${birthday.day}:${newScope.revision}"
            if (!preferences(context).edit().putString(activeKey(project), packed).commit()) return
            newScope
        }
        schedule(context, project, scope)
    }

    private fun schedule(context: Context, project: String, scope: Scope, firstYear: Int = 0) {
        val now = GregorianCalendar(bogota)
        val nowMillis = now.timeInMillis
        val date = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var year = maxOf(now.get(Calendar.YEAR), sentYear(context, project, scope.userId) + 1, firstYear)
        var next = scope.birthday.occurrence(year).timeInMillis
        if (next < date.timeInMillis || (next <= nowMillis && !hasPermission(context))) {
            year++
            next = scope.birthday.occurrence(year).timeInMillis
        }
        val tag = accountTag(project, scope.userId)
        val request = OneTimeWorkRequestBuilder<OnlineBirthdayWorker>()
            .setInputData(workDataOf("project" to project, "revision" to scope.revision, "year" to year))
            .setInitialDelay((next - nowMillis).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
            .addTag(tag)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork("$tag:${scope.revision}:$year", ExistingWorkPolicy.KEEP, request)
    }

    @Synchronized
    private fun deliverVerified(
        context: Context, project: String, scope: Scope, year: Int, start: Long, end: Long
    ): Boolean {
        if (activeScope(context, project) != scope) return true
        val now = System.currentTimeMillis()
        val previousYear = sentYear(context, project, scope.userId)
        if (now in start until end && previousYear < year && hasPermission(context)) {
            val key = sentKey(project, scope.userId)
            val preferences = preferences(context)
            val saved = preferences.edit().putInt(key, year).commit()
            if (!saved || !post(context, project, scope.userId, year, end - now)) {
                if (!preferences.edit().putInt(key, previousYear).commit()) return false
                if (!saved) return false
            }
        }
        return if (now < start) false else finish(context, project, scope, year)
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, project: String, userId: Long, year: Int, duration: Long): Boolean {
        val intent = Intent(context, OnlineActivity::class.java).apply {
            action = ACTION
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.Builder().scheme("edmotor").authority("birthday")
                .appendPath(project).appendPath(userId.toString()).appendPath(year.toString()).build()
            putExtra(EXTRA_PROJECT, project)
            putExtra(EXTRA_ACCOUNT, userId)
            putExtra(EXTRA_YEAR, year)
        }
        val openProfile = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val publicNotification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("EdMotor")
            .setContentText("Tienes un mensaje.")
            .build()
        val message = "EdMotor quiere desearte un feliz cumpleaños. ¡Que tengas muchos motivos para celebrar! 🎉"
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("¡Feliz cumpleaños!")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openProfile)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setAutoCancel(true)
            .setTimeoutAfter(duration)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(accountTag(project, userId), NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Cumpleaños", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun parseBirthday(value: String?): Birthday? {
        if (value == null || !dateFormat.matches(value)) return null
        val year = value.substring(0, 4).toInt()
        val month = value.substring(5, 7).toInt()
        val day = value.substring(8, 10).toInt()
        val date = GregorianCalendar(bogota).apply {
            isLenient = false
            clear()
            set(year, month - 1, day)
        }
        val millis = try {
            date.timeInMillis
        } catch (_: IllegalArgumentException) {
            return null
        }
        return Birthday(month, day).takeIf { millis <= System.currentTimeMillis() }
    }

    private fun activeScope(context: Context, project: String): Scope? {
        val parts = preferences(context).getString(activeKey(project), null)?.split(':', limit = 4) ?: return null
        if (parts.size != 4) return null
        val userId = parts[0].toLongOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val day = parts[2].toIntOrNull() ?: return null
        return Scope(userId, Birthday(month, day), parts[3])
    }

    private fun preferences(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private fun sentYear(context: Context, project: String, userId: Long) =
        preferences(context).getInt(sentKey(project, userId), 0)
    private fun activeKey(project: String) = "active:$project"
    private fun sentKey(project: String, userId: Long) = "year:$project:$userId"
    private fun accountTag(project: String, userId: Long) = "edmotor:birthday:$project:$userId"
}
