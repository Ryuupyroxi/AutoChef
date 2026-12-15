package com.autochef.app.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.autochef.app.MainActivity
import com.autochef.app.R
import com.autochef.app.data.repository.AutoChefRepository
import com.autochef.app.domain.KitchenHistoryEngine
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Daily expiry reminder (Phase 4).
 *
 * Reads the same Room inventory the UI uses, asks the pure-Kotlin
 * [KitchenHistoryEngine] which dated items are overdue or due within the
 * 3-day horizon, and posts ONE grouped notification. It never deletes or
 * mutates inventory — Senpai still decides what to cook or discard.
 *
 * Scheduling is idempotent: [schedule] uses KEEP policy, so repeated app
 * starts do not stack duplicate periodic workers.
 */
class ExpiryReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val repo = AutoChefRepository(applicationContext)
            val today = LocalDate.now().toEpochDay()
            val notices = KitchenHistoryEngine.expiryNotices(repo.inventory.first(), today)
            if (notices.isEmpty()) {
                Result.success()
            } else {
                notifyExpiry(applicationContext, notices.map { it.itemName })
                Result.success()
            }
        } catch (e: Exception) {
            // Transient DB/notification failures should be retried by WorkManager.
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "autochef-expiry-reminders"
        private const val CHANNEL_ID = "autochef-expiry"
        private const val NOTIFICATION_ID = 4201

        /** Enqueue the daily reminder. Safe to call on every app start. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ExpiryReminderWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(1, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Expiring soon",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Ingredients expiring soon or already past their date"
            }
            manager.createNotificationChannel(channel)
        }

        private fun notifyExpiry(context: Context, names: List<String>) {
            ensureChannel(context)

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = if (names.size == 1) {
                "Use soon: ${names.first()}"
            } else {
                "${names.size} ingredients need attention"
            }
            val body = names.take(4).joinToString(", ") +
                if (names.size > 4) " +${names.size - 4} more" else ""

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                // Android 13+: no runtime permission yet. The manifest declares it;
                // the UI can request it later. Failing silently here would just
                // surface as a confusing SecurityException crash.
                return
            }
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }
}
