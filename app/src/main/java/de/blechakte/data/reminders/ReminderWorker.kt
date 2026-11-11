package de.blechakte.data.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.blechakte.BlechakteApp
import java.util.concurrent.TimeUnit

/** Prüft zweimal täglich im Hintergrund, ob Termine fällig geworden sind. Übersteht Neustarts des Geräts. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as BlechakteApp).container.reminderNotifier.check()
        return Result.success()
    }

    companion object {
        private const val NAME = "termine-pruefen"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ReminderWorker>(12, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
