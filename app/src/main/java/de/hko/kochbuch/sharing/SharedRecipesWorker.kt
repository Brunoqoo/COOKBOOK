package de.hko.kochbuch.sharing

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
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.hko.kochbuch.KochbuchApp
import de.hko.kochbuch.MainActivity
import de.hko.kochbuch.R
import de.hko.kochbuch.util.AppText
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** Schaut regelmäßig nach neuen geteilten Rezepten und meldet sie per Benachrichtigung. */
class SharedRecipesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as KochbuchApp).container
        if (container.sharing.currentAccount() == null) return Result.success()
        if (!container.settings.notifyShared.first()) return Result.success()
        if (!canNotify(applicationContext)) return Result.success()
        val fresh = try {
            container.sharing.takeNewForNotification()
        } catch (e: Exception) {
            return Result.retry()
        }
        if (fresh.isNotEmpty()) show(applicationContext, fresh)
        return Result.success()
    }

    companion object {
        private const val WORK = "shared-recipes-check"
        private const val CHANNEL = "shared_recipes"
        private const val NOTIFICATION_ID = 4711
        const val ACTION_OPEN_SHARED = "de.hko.kochbuch.OPEN_SHARED"

        /** Stündlich prüfen, sobald Internet da ist (Android legt den genauen Zeitpunkt fest). */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SharedRecipesWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun canNotify(context: Context): Boolean =
            (Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
                NotificationManagerCompat.from(context).areNotificationsEnabled()

        fun cancelNotification(context: Context) {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }

        private fun show(context: Context, items: List<SharingManager.FeedItem>) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, AppText.get(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT),
            )
            val intent = Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_SHARED)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pending = PendingIntent.getActivity(
                context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val title: String
            val text: String
            if (items.size == 1) {
                title = AppText.get(R.string.notif_one_title, items[0].ownerName)
                text = items[0].recipe.title
            } else {
                title = AppText.get(R.string.notif_many_title, items.size)
                text = items.joinToString(", ") { it.recipe.title }
            }
            val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
            items.take(6).forEach { style.addLine("${it.recipe.title} · ${it.ownerName}") }
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(if (items.size > 1) style else NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
                // Erlaubnis wurde inzwischen entzogen
            }
        }
    }
}
