package com.prism.personal

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

internal object NewsNotifications {
    private const val PREFS = "prism_final"
    private const val ENABLED_KEY = "notifications_enabled"
    private const val CHANNEL_ID = "echo_daily_briefing"
    private const val WORK_NAME = "echo_daily_briefing_check"
    private const val NOTIFICATION_ID = 1108

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ENABLED_KEY, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(ENABLED_KEY, enabled).apply()
    }

    fun schedule(context: Context) {
        createChannel(context)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<NewsBriefingWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Daily briefing",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when new stories arrive in your ECHO topics."
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun notifyNewStories(context: Context, stories: List<NewsStory>) {
        if (stories.isEmpty() || !isEnabled(context)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        createChannel(context)

        val openApp = PendingIntent.getActivity(
            context,
            1108,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val count = stories.size
        val firstHeadline = stories.first().title
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_echo)
            .setContentTitle("$count new " + if (count == 1) "story in ECHO" else "stories in ECHO")
            .setContentText(firstHeadline)
            .setStyle(NotificationCompat.BigTextStyle().bigText(firstHeadline))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }
}

internal class NewsBriefingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!NewsNotifications.isEnabled(context)) return Result.success()
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        return runCatching {
            val before = NewsRepository.loadCache(context)
            val previousIds = before.map { "\${it.category.lowercase()}|\${it.key}" }.toSet()
            val latest = NewsRepository.refresh(context, NewsRepository.loadTopics(context))
            val newStories = latest
                .filter { "\${it.category.lowercase()}|\${it.key}" !in previousIds }
                .sortedByDescending { it.publishedAt ?: 0L }
            NewsNotifications.notifyNewStories(context, newStories)
            Result.success()
        }.getOrElse { Result.retry() }
    }
}
