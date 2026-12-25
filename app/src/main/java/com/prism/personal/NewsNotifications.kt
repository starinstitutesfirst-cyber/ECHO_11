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
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

internal object NewsNotifications {
    private const val PREFS = "prism_final"
    private const val ENABLED_KEY = "notifications_enabled"
    private const val CHANNEL_ID = "echo_headline_briefing_v2"
    private const val WORK_NAME = "echo_daily_briefing_check"
    private const val NOTIFICATION_ID = 1108
    private const val IMMEDIATE_WORK_NAME = "echo_briefing_check_now"
    private const val KNOWN_STORY_IDS_KEY = "notification_known_story_ids"
    private const val LAST_SLOT_KEY = "notification_last_slot"
    private val INDIA_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")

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
        val now = ZonedDateTime.now(INDIA_ZONE)
        val next = nextHalfHourSlot(now)
        val initialDelay = Duration.between(now, next).toMillis().coerceAtLeast(1L)
        val periodic = PeriodicWorkRequestBuilder<NewsBriefingWorker>(30, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
            .build()
        val manager = WorkManager.getInstance(context)
        manager.cancelUniqueWork(IMMEDIATE_WORK_NAME)
        manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, periodic)
    }

    private fun nextHalfHourSlot(now: ZonedDateTime): ZonedDateTime {
        var next = now.withSecond(0).withNano(0)
        next = if (next.minute < 30) next.withMinute(30) else next.withMinute(0).plusHours(1)
        if (next.hour < 6) next = next.withHour(6).withMinute(0)
        if (next.hour > 23 || (next.hour == 23 && next.minute > 30)) {
            next = next.plusDays(1).withHour(6).withMinute(0)
        }
        return next
    }

    private fun isInsideNotificationWindow(now: ZonedDateTime): Boolean {
        val minutes = now.hour * 60 + now.minute
        return minutes in (6 * 60)..(23 * 60 + 30)
    }

    fun cancel(context: Context) {
        val manager = WorkManager.getInstance(context)
        manager.cancelUniqueWork(WORK_NAME)
        manager.cancelUniqueWork(IMMEDIATE_WORK_NAME)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ECHO headline briefing",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "One consolidated alert every 30 minutes with new headlines from your ECHO topics."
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
            Intent(context, WelcomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val count = stories.size
        val headlineLines = stories.take(6).map { it.title }
        val inbox = NotificationCompat.InboxStyle()
            .setBigContentTitle("$count new headlines in ECHO")
            .setSummaryText("Your 30-minute topic briefing")
        headlineLines.forEach { inbox.addLine(it) }

        // One stable notification replaces the previous briefing at each check.
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_echo_notification)
            .setContentTitle("$count new headlines in ECHO")
            .setContentText(headlineLines.take(2).joinToString(" · ").take(180))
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
        val now = ZonedDateTime.now(ZoneId.of("Asia/Kolkata"))
        val minuteOfDay = now.hour * 60 + now.minute
        if (minuteOfDay !in (6 * 60)..(23 * 60 + 30)) return Result.success()
        val slotMinute = if (now.minute < 30) 0 else 30
        val slotKey = "${now.toLocalDate()}-${now.hour.toString().padStart(2, '0')}:${slotMinute.toString().padStart(2, '0')}"
        val prefs = context.getSharedPreferences("prism_final", Context.MODE_PRIVATE)
        if (prefs.getString("notification_last_slot", null) == slotKey) return Result.success()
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
            if (delivered) {
                NewsNotifications.saveKnownStoryIds(context, (knownBefore + currentIds).toSet())
                prefs.edit().putString("notification_last_slot", slotKey).apply()
            }
            if (delivered) Result.success() else Result.retry()
        }.getOrElse { Result.retry() }
    }
}

private fun NewsStory.isFreshForNotification(now: Long = System.currentTimeMillis()): Boolean {
    val published = publishedAt ?: return false
    return published >= now - 48L * 60L * 60L * 1000L && published <= now + 5L * 60L * 1000L
}
