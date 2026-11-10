package de.blechakte

import android.app.Application
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.BlechakteDatabase
import de.blechakte.data.export.ExportService
import de.blechakte.data.files.AttachmentStore
import de.blechakte.data.location.LocationService

/** Hält die app-weiten Objekte. Bewusst ohne DI-Framework: wenige Abhängigkeiten, schneller Build. */
class BlechakteApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(app: Application) {
    val database: BlechakteDatabase = BlechakteDatabase.open(app)
    val attachmentStore = AttachmentStore(app)
    val repository = BlechakteRepository(database, attachmentStore)
    val exportService = ExportService(app, database, repository, attachmentStore)
    val locationService = LocationService(app)
}
