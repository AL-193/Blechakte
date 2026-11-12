package de.blechakte.domain.fuelprice

/** Kraftstoffsorten, für die Tankerkönig Preise liefert. */
enum class FuelGrade(val label: String) {
    DIESEL("Diesel"),
    E5("Super E5"),
    E10("Super E10"),
}

/** Tankstelle aus der Umkreissuche, schon in Anzeigeform (Schreibweise bereinigt). */
data class Station(
    val id: String,
    /** Anzeigename: Marke, sonst Name der Station, z. B. „Aral“. */
    val name: String,
    /** „Hauptstraße 5, 10115 Berlin“ */
    val address: String,
    val distanceKm: Double,
    val isOpen: Boolean,
    /** Preise in Tausendstel Euro je Liter; fehlt eine Sorte, führt die Station sie nicht oder meldet keinen Preis. */
    val pricesMilli: Map<FuelGrade, Long>,
)

/** Ergebnis einer Umkreissuche. */
sealed interface StationLookup {
    data class Found(val stations: List<Station>, val fetchedAtMillis: Long) : StationLookup

    data class Failed(val reason: Reason, val detail: String? = null) : StationLookup

    enum class Reason(val message: String) {
        NO_KEY("Kein Tankerkönig-Schlüssel hinterlegt (Einstellungen)"),
        NO_NETWORK("Keine Verbindung zu Tankerkönig"),
        REJECTED("Tankerkönig hat die Anfrage abgelehnt"),
        INVALID_RESPONSE("Antwort von Tankerkönig nicht lesbar"),
    }
}
