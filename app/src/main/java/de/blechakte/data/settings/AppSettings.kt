package de.blechakte.data.settings

import android.content.Context
import de.blechakte.domain.fuelprice.FuelGrade
import de.blechakte.domain.update.ReleaseInfo

/**
 * Kleine Einstellungen auf SharedPreferences. Bewusst NICHT in der Room-Datenbank: Der Tankerkönig-Schlüssel
 * soll nicht in Datenbank-Exporten und Backups landen, und der Stand der Update-Prüfung gehört zum Gerät.
 */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("einstellungen", Context.MODE_PRIVATE)

    /** Leer = kein Schlüssel hinterlegt. Wird getrimmt gespeichert. */
    var tankerkoenigApiKey: String
        get() = prefs.getString(KEY_API, null)?.trim().orEmpty()
        set(value) {
            prefs.edit().putString(KEY_API, value.trim()).apply()
        }

    /** Beim Öffnen einer neuen Tankung von selbst Tankstelle und Preis suchen (nur mit Schlüssel und Standortfreigabe). */
    var autoStationSearch: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SEARCH, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_SEARCH, value).apply()
        }

    /** Höchstens einmal am Tag beim Start bei GitHub nach einer neueren Version fragen (Standard an). */
    var updateCheckEnabled: Boolean
        get() = prefs.getBoolean(KEY_UPDATE_CHECK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_UPDATE_CHECK, value).apply()
        }

    /** Zeitpunkt der letzten Abfrage bei GitHub (auch einer gescheiterten), 0 = noch nie. */
    var updateLastCheckMillis: Long
        get() = prefs.getLong(KEY_UPDATE_LAST_CHECK, 0L)
        set(value) {
            prefs.edit().putLong(KEY_UPDATE_LAST_CHECK, value).apply()
        }

    /** Zuletzt gefundene neuere Version, damit die Karte auch ohne Netz und nach einem Neustart erscheint. */
    var availableUpdate: ReleaseInfo?
        get() {
            val tag = prefs.getString(KEY_UPDATE_TAG, null) ?: return null
            val url = prefs.getString(KEY_UPDATE_URL, null) ?: return null
            return ReleaseInfo(tag, prefs.getString(KEY_UPDATE_TITLE, null) ?: tag, url, prefs.getBoolean(KEY_UPDATE_PRE, false))
        }
        set(value) {
            prefs.edit().apply {
                if (value == null) {
                    remove(KEY_UPDATE_TAG).remove(KEY_UPDATE_TITLE).remove(KEY_UPDATE_URL).remove(KEY_UPDATE_PRE)
                } else {
                    putString(KEY_UPDATE_TAG, value.tag).putString(KEY_UPDATE_TITLE, value.title)
                    putString(KEY_UPDATE_URL, value.url).putBoolean(KEY_UPDATE_PRE, value.preRelease)
                }
            }.apply()
        }

    /** Tag der Version, deren Karte weggeklickt wurde; eine noch neuere Version erscheint wieder. */
    var dismissedUpdateTag: String?
        get() = prefs.getString(KEY_UPDATE_DISMISSED, null)
        set(value) {
            prefs.edit().putString(KEY_UPDATE_DISMISSED, value).apply()
        }

    /** An ein Backup erinnern, wenn Änderungen lange ungesichert sind (Standard an). */
    var backupReminderEnabled: Boolean
        get() = prefs.getBoolean(KEY_BACKUP_REMINDER, true)
        set(value) {
            prefs.edit().putBoolean(KEY_BACKUP_REMINDER, value).apply()
        }

    /** Stand des letzten geschriebenen oder eingespielten Backups; 0 = keins bekannt (gemerkt wird er seit Version 0.9). */
    val lastBackupMillis: Long get() = prefs.getLong(KEY_BACKUP_LAST, 0L)

    var backupSnoozedUntilMillis: Long
        get() = prefs.getLong(KEY_BACKUP_SNOOZED, 0L)
        set(value) {
            prefs.edit().putLong(KEY_BACKUP_SNOOZED, value).apply()
        }

    /** Sofort geschrieben (commit), weil die App nach einer Wiederherstellung gleich neu startet. */
    fun storeBackupTime(millis: Long) {
        prefs.edit().putLong(KEY_BACKUP_LAST, millis).remove(KEY_BACKUP_SNOOZED).commit()
    }

    /** Zuletzt gewählte Sorte je Fahrzeug; unbekannte gespeicherte Werte ergeben null. */
    fun fuelGrade(vehicleId: String): FuelGrade? =
        prefs.getString(KEY_GRADE + vehicleId, null)?.let { name -> FuelGrade.entries.firstOrNull { it.name == name } }

    fun setFuelGrade(vehicleId: String, grade: FuelGrade) {
        prefs.edit().putString(KEY_GRADE + vehicleId, grade.name).apply()
    }

    companion object {
        private const val KEY_API = "tankerkoenig_api_key"
        private const val KEY_GRADE = "kraftstoffsorte_"
        private const val KEY_AUTO_SEARCH = "tankstelle_automatisch_suchen"
        private const val KEY_UPDATE_CHECK = "update_pruefen"
        private const val KEY_UPDATE_LAST_CHECK = "update_letzte_pruefung"
        private const val KEY_UPDATE_TAG = "update_tag"
        private const val KEY_UPDATE_TITLE = "update_titel"
        private const val KEY_UPDATE_URL = "update_url"
        private const val KEY_UPDATE_PRE = "update_vorabversion"
        private const val KEY_UPDATE_DISMISSED = "update_ausgeblendet"
        private const val KEY_BACKUP_REMINDER = "backup_erinnern"
        private const val KEY_BACKUP_LAST = "backup_letztes"
        private const val KEY_BACKUP_SNOOZED = "backup_spaeter_bis"
        private val UUID_FORM = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

        /** Tankerkönig-Schlüssel haben UUID-Form (8-4-4-4-12 Hex-Zeichen). */
        fun isValidKey(key: String): Boolean = UUID_FORM.matches(key)
    }
}
