package de.blechakte.data.reminders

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
import de.blechakte.MainActivity
import de.blechakte.R
import de.blechakte.data.BlechakteRepository
import de.blechakte.domain.ReminderLogic
import de.blechakte.domain.ReminderState
import java.time.LocalDate

/**
 * Prüft offene Termine und benachrichtigt je Termin höchstens zweimal: wenn er „bald fällig“ wird
 * und wenn er überfällig ist. Läuft beim App-Start und regelmäßig im Hintergrund ([ReminderWorker]).
 */
class ReminderNotifier(private val context: Context, private val repository: BlechakteRepository) {

    /** Dürfen Benachrichtigungen gezeigt werden (Berechtigung ab Android 13, nicht in den Einstellungen abgeschaltet)? */
    fun canNotify(): Boolean {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** @return Anzahl der neu gezeigten Benachrichtigungen */
    suspend fun check(today: LocalDate = LocalDate.now()): Int {
        // Ohne Erlaubnis nichts als „benachrichtigt“ vermerken: sobald sie da ist, wird nachgeholt.
        if (!canNotify()) return 0
        ensureChannel()
        val odometers = mutableMapOf<String, Int?>()
        val names = mutableMapOf<String, String>()
        var shown = 0
        for (reminder in repository.openReminders()) {
            val km = odometers.getOrPut(reminder.vehicleId) { repository.currentOdometer(reminder.vehicleId) }
            val stage = when (ReminderLogic.state(reminder.dueDate, reminder.dueOdometerKm, reminder.notifyDaysBefore, today, km)) {
                ReminderState.OVERDUE -> 2
                ReminderState.DUE_SOON -> 1
                ReminderState.UPCOMING -> 0
            }
            if (stage <= reminder.notifiedStage) continue
            val vehicle = names.getOrPut(reminder.vehicleId) { repository.getVehicle(reminder.vehicleId)?.nickname.orEmpty() }
            show(
                id = reminder.id,
                vehicleId = reminder.vehicleId,
                title = listOf(vehicle, reminder.title).filter { it.isNotBlank() }.joinToString(": "),
                text = (if (stage == 2) "Überfällig: " else "Fällig ") +
                    ReminderLogic.dueText(reminder.dueDate, reminder.dueOdometerKm, today, km),
            )
            repository.setReminderNotified(reminder.id, stage)
            shown++
        }
        return shown
    }

    fun cancel(reminderId: String) = NotificationManagerCompat.from(context).cancel(reminderId.hashCode())

    private fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Termine", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Fällige Termine wie HU, Service oder Kündigungsfristen"
                },
            )
        }
    }

    @Suppress("MissingPermission") // in check() über canNotify() geprüft
    private fun show(id: String, vehicleId: String, title: String, text: String) {
        val open = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_VEHICLE_ID, vehicleId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context, id.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        NotificationManagerCompat.from(context).notify(id.hashCode(), notification)
    }

    companion object {
        const val CHANNEL = "termine"
        /** Fahrzeug, dessen Termine beim Antippen der Benachrichtigung geöffnet werden. */
        const val EXTRA_VEHICLE_ID = "de.blechakte.extra.VEHICLE_ID"
    }
}
