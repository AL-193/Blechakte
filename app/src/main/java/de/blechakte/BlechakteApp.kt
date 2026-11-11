package de.blechakte

import android.app.Application
import android.util.Log
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.BlechakteDatabase
import de.blechakte.data.export.ExportService
import de.blechakte.data.files.AttachmentStore
import de.blechakte.data.location.LocationService
import de.blechakte.data.reminders.ReminderNotifier
import de.blechakte.data.reminders.ReminderWorker

/** Hält die app-weiten Objekte. Bewusst ohne DI-Framework: wenige Abhängigkeiten, schneller Build. */
class BlechakteApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Fällige Termine auch ohne geöffnete App melden. Scheitert die Einrichtung (z. B. in Tests ohne
        // WorkManager), startet die App trotzdem; geprüft wird dann nur beim Öffnen.
        try {
            ReminderWorker.schedule(this)
        } catch (e: IllegalStateException) {
            Log.w("Blechakte", "Hintergrundprüfung der Termine nicht eingerichtet", e)
        }
    }
}

class AppContainer(app: Application) {
    val database: BlechakteDatabase = BlechakteDatabase.open(app)
    val attachmentStore = AttachmentStore(app)
    val repository = BlechakteRepository(database, attachmentStore)
    val exportService = ExportService(app, database, repository, attachmentStore)
    val locationService = LocationService(app)
    val reminderNotifier = ReminderNotifier(app, repository)
}
