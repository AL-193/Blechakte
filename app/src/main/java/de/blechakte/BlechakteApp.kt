package de.blechakte

import android.app.Application
import android.util.Log
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.backup.BackupReminder
import de.blechakte.data.db.BlechakteDatabase
import de.blechakte.data.diagnostics.CrashReports
import de.blechakte.data.export.ExportService
import de.blechakte.data.files.AttachmentStore
import de.blechakte.data.fuelprice.FuelPriceService
import de.blechakte.data.fuelprice.TankerkoenigClient
import de.blechakte.data.location.LocationService
import de.blechakte.data.ocr.MlKitTextRecognizer
import de.blechakte.data.ocr.OcrBackfillWorker
import de.blechakte.data.ocr.TextRecognizer
import de.blechakte.data.reminders.ReminderNotifier
import de.blechakte.data.reminders.ReminderWorker
import de.blechakte.data.settings.AppSettings
import de.blechakte.data.update.GitHubReleaseSource
import de.blechakte.data.update.ReleaseSource
import de.blechakte.data.update.UpdateChecker

/** Hält die app-weiten Objekte. Bewusst ohne DI-Framework: wenige Abhängigkeiten, schneller Build. */
open class BlechakteApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Zuerst, damit auch ein Fehler beim Öffnen der Datenbank festgehalten wird.
        val crashReports = CrashReports(this).apply { install() }
        container = AppContainer(this, crashReports)
        // Fällige Termine auch ohne geöffnete App melden. Scheitert die Einrichtung (z. B. in Tests ohne
        // WorkManager), startet die App trotzdem; geprüft wird dann nur beim Öffnen.
        try {
            ReminderWorker.schedule(this)
            OcrBackfillWorker.schedule(this)
        } catch (e: IllegalStateException) {
            Log.w("Blechakte", "Hintergrundarbeiten nicht eingerichtet", e)
        }
    }
}

class AppContainer(
    app: Application,
    /** Letzter Absturz; in Tests ersetzbar, um den nächsten Start nachzustellen. */
    var crashReports: CrashReports,
) {
    val database: BlechakteDatabase = BlechakteDatabase.open(app)
    val attachmentStore = AttachmentStore(app)
    val repository = BlechakteRepository(database, attachmentStore)
    val exportService = ExportService(app, database, repository, attachmentStore)
    /** Standort; in Tests durch eine Unterklasse ersetzbar. */
    var locationService = LocationService(app)
    val reminderNotifier = ReminderNotifier(app, repository)

    /** Texterkennung für Belege; in Tests durch eine Attrappe ersetzbar. */
    var textRecognizer: TextRecognizer = MlKitTextRecognizer(app)

    val settings = AppSettings(app)

    /** Erinnert an ein Backup, wenn Änderungen lange ungesichert sind. */
    val backupReminder = BackupReminder(settings, database.backupState())

    /** Tankstellensuche mit Preisen; in Tests durch eine Attrappe ersetzbar. */
    var fuelPriceService: FuelPriceService = TankerkoenigClient(settings)

    /** Releases auf GitHub; in Tests durch eine Attrappe ersetzbar. */
    var releaseSource: ReleaseSource = GitHubReleaseSource()

    /** Die Testversion meldet immer auch Vorabversionen, die Release-Version nur, solange sie selbst eine ist. */
    val updateChecker = UpdateChecker(settings, { releaseSource }, BuildConfig.VERSION_NAME, includePreReleases = BuildConfig.DEBUG)
}
