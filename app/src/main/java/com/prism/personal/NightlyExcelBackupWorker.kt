package com.prism.personal

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

internal class NightlyExcelBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = runCatching {
        val prefs = applicationContext.getSharedPreferences("echo_automatic_backup", Context.MODE_PRIVATE)
        val treeText = prefs.getString("tree_uri", null) ?: return Result.failure()
        val treeUri = Uri.parse(treeText)
        val root = DocumentsContract.buildDocumentUriUsingTree(
            treeUri, DocumentsContract.getTreeDocumentId(treeUri)
        )
        val stamp = ZonedDateTime.now(ZoneId.of("Asia/Kolkata"))
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm"))
        val destination = DocumentsContract.createDocument(
            applicationContext.contentResolver, root,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "ECHO_AutoBackup_$stamp.xlsx"
        ) ?: error("Android could not create the Excel file in the selected folder.")
        ExcelBackup.write(
            applicationContext, destination,
            NewsRepository.loadCache(applicationContext),
            NewsRepository.loadSaved(applicationContext),
            NewsRepository.loadHistory(applicationContext),
            NewsRepository.loadTopics(applicationContext),
            NewsRepository.loadViewed(applicationContext),
            NewsRepository.loadSelectedTopic(applicationContext)
        )
        prefs.edit().putString("last_backup_at", System.currentTimeMillis().toString())
            .putString("last_backup_status", "success").apply()
    }.fold(
        onSuccess = { Result.success() },
        onFailure = {
            applicationContext.getSharedPreferences("echo_automatic_backup", Context.MODE_PRIVATE)
                .edit().putString("last_backup_status", it.message ?: "failed").apply()
            Result.retry()
        }
    )

    companion object {
        private const val UNIQUE_NAME = "echo_nightly_excel_backup"

        fun schedule(context: Context) {
            val zone = ZoneId.of("Asia/Kolkata")
            val now = ZonedDateTime.now(zone)
            var next = now.withHour(23).withMinute(0).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val delay = Duration.between(now, next).toMillis()
            val request = PeriodicWorkRequestBuilder<NightlyExcelBackupWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        }
    }
}
