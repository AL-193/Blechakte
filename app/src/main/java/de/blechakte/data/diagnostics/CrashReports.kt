package de.blechakte.data.diagnostics

import android.content.Context
import android.os.Build
import de.blechakte.BuildConfig
import de.blechakte.domain.diagnostics.DeviceInfo
import de.blechakte.domain.diagnostics.ErrorReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Hält den letzten Absturz in einer Datei auf dem Gerät fest. Gesendet wird nichts; der Nutzer kann den Bericht ansehen und
 * kopieren. Es gibt immer nur einen Bericht, der nächste Absturz ersetzt ihn. Abstürze in nativem Code und „App reagiert
 * nicht“ erfasst dieser Weg nicht.
 */
class CrashReports(context: Context) {
    // Außerhalb der Belege und damit nicht Teil von Backups.
    private val directory = File(context.applicationContext.noBackupFilesDir, "fehler")
    private val report = File(directory, "absturz.txt")
    private val unread = File(directory, "ungelesen")

    private val _pending = MutableStateFlow(unread.exists() && report.exists())

    /** true = seit dem letzten Absturz wurde der Hinweis noch nicht weggeklickt. */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    fun install() {
        val current = Thread.getDefaultUncaughtExceptionHandler()
        // In Tests entsteht die App mehrfach im selben Prozess; Handler nicht ineinander verschachteln.
        val next = (current as? Handler)?.next ?: current
        Thread.setDefaultUncaughtExceptionHandler(Handler(this, next))
    }

    fun record(error: Throwable) {
        directory.mkdirs()
        val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
        // Die Version steht mit im Bericht, weil bis zum Ansehen ein Update installiert sein kann.
        report.writeText(ErrorReport.crash(error, "$time in Version ${BuildConfig.VERSION_NAME}"))
        unread.writeText("")
    }

    fun text(): String = ErrorReport.full(deviceInfo(), runCatching { report.readText() }.getOrNull()?.takeIf { it.isNotBlank() })

    fun markSeen() {
        unread.delete()
        _pending.value = false
    }

    private fun deviceInfo() = DeviceInfo(
        appVersion = BuildConfig.VERSION_NAME,
        debug = BuildConfig.DEBUG,
        androidRelease = Build.VERSION.RELEASE.orEmpty(),
        apiLevel = Build.VERSION.SDK_INT,
        model = "${Build.MANUFACTURER} ${Build.MODEL}",
    )

    private class Handler(private val reports: CrashReports, val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            // Ein Fehler beim Festhalten darf den eigentlichen Absturz nicht verdecken.
            runCatching { reports.record(error) }
            next?.uncaughtException(thread, error)
        }
    }
}
