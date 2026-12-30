package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.model.ExploreDate
import com.example.data.model.ReleaseNotificationAction
import com.example.data.model.ReleaseReminder
import com.example.data.model.ReleaseReminderLogic
import com.example.data.tmdb.TmdbPreferences
import com.example.data.tmdb.TmdbRepository
import kotlinx.coroutines.CancellationException
import java.util.Calendar
import java.util.concurrent.TimeUnit

object ReleaseReminderScheduler {
    const val UNIQUE_WORK_NAME = "release_reminders"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<ReleaseReminderWorker>(24L, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    fun syncSchedule(context: Context, hasReminders: Boolean) {
        if (hasReminders) schedule(context) else cancel(context)
    }
}

class ReleaseReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val reminders = ReleaseReminderPreferences.getReminders(applicationContext)
        if (reminders.isEmpty()) {
            ReleaseReminderScheduler.cancel(applicationContext)
            return Result.success()
        }

        val apiKey = TmdbPreferences.resolveEffectiveKey(applicationContext)
        val shouldRefresh = apiKey.isNotBlank() && isNetworkConnected(applicationContext)
        val tmdbApi = if (shouldRefresh) TmdbRepository().tmdbApi() else null

        val refreshed = reminders.map { reminder ->
            if (tmdbApi == null) {
                reminder
            } else {
                refreshReleaseDateOrKeep(tmdbApi, apiKey, reminder)
            }
        }

        val evaluation = ReleaseReminderLogic.evaluateReminders(refreshed, todayDate())
        ReleaseReminderPreferences.replaceReminders(applicationContext, evaluation.remainingReminders)

        if (evaluation.notifications.isNotEmpty()) {
            ensureNotificationChannel(applicationContext)
            if (hasNotificationPermission(applicationContext)) {
                evaluation.notifications.forEach { action ->
                    postNotification(applicationContext, action)
                }
            }
        }

        return Result.success()
    }

    private suspend fun refreshReleaseDateOrKeep(
        api: com.example.data.tmdb.TmdbApi,
        apiKey: String,
        reminder: ReleaseReminder
    ): ReleaseReminder {
        return try {
            val freshDate = if (reminder.mediaType == "tv") {
                val tv = api.getTvDetails(reminder.tmdbId, apiKey, append = "")
                val nextAir = tv.nextEpisodeToAir?.airDate?.takeIf { ExploreDate.parseIso(it) != null }
                nextAir ?: tv.firstAirDate?.takeIf { ExploreDate.parseIso(it) != null }
            } else {
                val movie = api.getMovieDetails(reminder.tmdbId, apiKey, append = "")
                movie.releaseDate?.takeIf { ExploreDate.parseIso(it) != null }
            }
            if (!freshDate.isNullOrBlank()) {
                reminder.copy(releaseDate = freshDate)
            } else {
                reminder
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            reminder
        }
    }

    private fun todayDate(): ExploreDate {
        val cal = Calendar.getInstance()
        return ExploreDate(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    private fun isNetworkConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Upcoming movie, series, and anime release reminders"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun postNotification(context: Context, action: ReleaseNotificationAction) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_REMINDER, true)
            putExtra(EXTRA_TMDB_ID, action.tmdbId)
            putExtra(EXTRA_MEDIA_TYPE, action.mediaType)
            putExtra(EXTRA_TITLE, action.title)
        }
        val notificationId = ("${action.mediaType}_${action.tmdbId}").hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_afterglow_icon)
            .setContentTitle(action.title)
            .setContentText(action.message)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        }
    }

    companion object {
        const val CHANNEL_ID = "release_reminders"
        const val CHANNEL_NAME = "Release reminders"
        const val EXTRA_OPEN_REMINDER = "zenix_open_release_reminder"
        const val EXTRA_TMDB_ID = "zenix_reminder_tmdb_id"
        const val EXTRA_MEDIA_TYPE = "zenix_reminder_media_type"
        const val EXTRA_TITLE = "zenix_reminder_title"

        fun parseDeepLink(intent: Intent?): com.example.data.model.ReleaseReminderDeepLink? {
            if (intent == null || !intent.getBooleanExtra(EXTRA_OPEN_REMINDER, false)) return null
            val tmdbId = intent.getIntExtra(EXTRA_TMDB_ID, 0)
            val mediaType = intent.getStringExtra(EXTRA_MEDIA_TYPE).orEmpty().trim()
            val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().trim()
            if (tmdbId <= 0 || (mediaType != "movie" && mediaType != "tv")) return null
            return com.example.data.model.ReleaseReminderDeepLink(
                tmdbId = tmdbId,
                mediaType = mediaType,
                title = title.ifBlank { "Upcoming Release" }
            )
        }
    }
}
