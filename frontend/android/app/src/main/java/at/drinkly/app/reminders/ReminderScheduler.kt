package at.drinkly.app.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import at.drinkly.app.data.AppSettings
import java.util.concurrent.TimeUnit

object ReminderScheduler {

    const val CHANNEL_ID = "reminders"
    const val BATTERY_CHANNEL_ID = "battery"
    private const val WORK_NAME = "drink-reminders"

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_ID, "Drink reminders", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(BATTERY_CHANNEL_ID, "Bottle battery", NotificationManager.IMPORTANCE_HIGH),
            ),
        )
    }

    fun apply(context: Context, settings: AppSettings) {
        val work = WorkManager.getInstance(context)
        val hours = settings.reminderPlan.intervalHours
        if (hours == null) {
            work.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(hours.toLong(), TimeUnit.HOURS)
            .setInitialDelay(hours.toLong(), TimeUnit.HOURS)
            .build()
        work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}
