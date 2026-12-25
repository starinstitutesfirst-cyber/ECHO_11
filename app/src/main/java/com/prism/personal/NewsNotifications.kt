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
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.ExistingWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

internal object NewsNotifications {
    private const val PREFS = "prism_final"
    private const val ENABLED_KEY = "notifications_enabled"
    private const val CHANNEL_ID = "echo_daily_briefing"
    private const val WORK_NAME = "echo_half_hour_headline_digest"
    private const val LEGACY_WORK_NAME = "echo_daily_briefing_check"
    private const val NOTIFICATION_ID = 1108
    private const val IMMEDIATE_WORK_NAME = "echo_briefing_check_now"
    private const val KNOWN_STORY_IDS_KEY = "notification_known_story_ids"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ENABLED_KEY, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(ENABLED_KEY, enabled).apply()
    }

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL_ID)
            if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) return false
        }
        return true
    }

    fun schedule(context: Context) {
        createChannel(context)
        if (!isEnabled(context) || !canPost(context)) return
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val periodic = PeriodicWorkRequestBuilder<NewsBriefingWorker>(30, TimeUnit.MINUTES)
            .setConstraints(constraints).build()
        val manager = WorkManager.getInstance(context)
        manager.cancelUniqueWork(LEGACY_WORK_NAME)
        manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, periodic)
        val immediate = OneTimeWorkRequestBuilder<NewsBriefingWorker>()
            .setConstraints(constraints).setInitialDelay(30, TimeUnit.SECONDS).build()
        manager.enqueueUniqueWork(IMMEDIATE_WORK_NAME, ExistingWorkPolicy.KEEP, immediate)
    }

    fun cancel(context: Context) {
        val manager = WorkManager.getInstance(context)
        manager.cancelUniqueWork(WORK_NAME)
        manager.cancelUniqueWork(LEGACY_WORK_NAME)
        manager.cancelUniqueWork(IMMEDIATE_WORK_NAME)
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ECHO headline digest",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "One consolidated digest of fresh headlines from your ECHO topics, checked every 30 minutes."
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun knownStoryIds(context: Context): Set<String>? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains(KNOWN_STORY_IDS_KEY)) return null
        return p.getStringSet(KNOWN_STORY_IDS_KEY, emptySet())?.toSet() ?: emptySet()
    }

    fun saveKnownStoryIds(context: Context, ids: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(KNOWN_STORY_IDS_KEY, ids.toList().takeLast(2000).toSet()).apply()
    }

    fun storyId(story: NewsStory): String = "${story.category.lowercase()}|${story.key}"

    fun notifyNewStories(context: Context, stories: List<NewsStory>): Boolean {
        if (stories.isEmpty() || !isEnabled(context) || !canPost(context)) return false
        val manager = NotificationManagerCompat.from(context)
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
        val inbox = NotificationCompat.InboxStyle()
            .setBigContentTitle("$count fresh headlines in ECHO")
            .setSummaryText("Chennai · your selected topics")
        stories.take(5).forEach { inbox.addLine(it.title) }
        if (count > 5) inbox.addLine("+ ${count - 5} more stories")
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_echo_notification)
            .setContentTitle("$count fresh headlines")
            .setContentText(stories.first().title)
            .setStyle(inbox)
            .setNumber(count)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return runCatching { manager.notify(NOTIFICATION_ID, notification); true }.getOrDefault(false)
    }
}

internal class NewsBriefingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!NewsNotifications.isEnabled(context) || !NewsNotifications.canPost(context)) return Result.success()
        return runCatching {
            val knownBefore = NewsNotifications.knownStoryIds(context)
            val latest = NewsRepository.refresh(context, NewsRepository.loadTopics(context), resolveImages = false)
                .filter { it.isFreshForNotification() }
            val currentIds = latest.map { NewsNotifications.storyId(it) }.toSet()
            if (knownBefore == null) {
                NewsNotifications.saveKnownStoryIds(context, currentIds)
                return@runCatching Result.success()
            }
            val newStories = latest.filter { NewsNotifications.storyId(it) !in knownBefore }
                .sortedByDescending { it.publishedAt ?: 0L }
            val delivered = newStories.isEmpty() || NewsNotifications.notifyNewStories(context, newStories)
            if (delivered) NewsNotifications.saveKnownStoryIds(context, (knownBefore + currentIds).toSet())
            if (delivered) Result.success() else Result.retry()
        }.getOrElse { Result.retry() }
    }
}

private fun NewsStory.isFreshForNotification(now: Long = System.currentTimeMillis()): Boolean {
    val published = publishedAt ?: return false
    return published >= now - 48L * 60L * 60L * 1000L && published <= now + 5L * 60L * 1000L
}
