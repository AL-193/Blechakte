package de.blechakte.data.settings

import android.content.Context
import de.blechakte.domain.fuelprice.FuelGrade

/**
 * Kleine Einstellungen auf SharedPreferences. Bewusst NICHT in der Room-Datenbank: Der Tankerkönig-Schlüssel
 * soll nicht in Datenbank-Exporten und Backups landen.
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
        private val UUID_FORM = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

        /** Tankerkönig-Schlüssel haben UUID-Form (8-4-4-4-12 Hex-Zeichen). */
        fun isValidKey(key: String): Boolean = UUID_FORM.matches(key)
    }
}
