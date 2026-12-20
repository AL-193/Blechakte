package de.blechakte.domain

/** Antriebsart eines Fahrzeugs. Bestimmt, welche Einheiten beim Tanken/Laden angeboten werden. */
enum class FuelType(val label: String, val units: List<EnergyUnit>) {
    PETROL("Benzin", listOf(EnergyUnit.LITER)),
    DIESEL("Diesel", listOf(EnergyUnit.LITER)),
    ELECTRIC("Strom", listOf(EnergyUnit.KWH)),
    PLUGIN_HYBRID("Plug-in-Hybrid", listOf(EnergyUnit.LITER, EnergyUnit.KWH)),
    HYBRID("Hybrid", listOf(EnergyUnit.LITER)),
}

enum class EnergyUnit(val label: String, val consumptionLabel: String) {
    LITER("l", "l/100 km"),
    KWH("kWh", "kWh/100 km"),
}

/** Gängige Tankkarten für die Auswahlliste. Selbst eingetragene Karten kommen beim nächsten Mal dazu. */
object FuelCards {
    val presets = listOf("UTA", "DKV", "Firmenkreditkarte")
    const val OTHER = "Sonstiges"

    /** Voreinstellungen plus früher selbst eingetragene Karten (ohne Dubletten), „Sonstiges“ zuletzt. */
    fun options(known: List<String>): List<String> {
        val custom = known.map { it.trim() }
            .filter { k -> k.isNotEmpty() && presets.none { it.equals(k, ignoreCase = true) } && !k.equals(OTHER, ignoreCase = true) }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
        return presets + custom + OTHER
    }
}

/**
 * Wie viel der Strecke seit der vorigen Tankung mit Anhänger gefahren wurde. Die Reihenfolge ist die
 * Stärke: Fasst die Statistik mehrere Tankungen zu einer Strecke zusammen, gilt die höchste Stufe.
 */
enum class TrailerUse(val label: String) {
    NONE("ohne"),
    PARTLY("teilweise"),
    MOSTLY("überwiegend"),
}

enum class PaymentMethod(val label: String) {
    CASH("Bar"),
    DEBIT_CARD("EC-Karte"),
    CREDIT_CARD("Kreditkarte"),
    FUEL_CARD("Tankkarte"),
    OTHER("Sonstiges"),
}

/** Grobe Kostengruppen für Auswertung und Filter („nur Sprit“, „Sprit + Wartung“ …). */
enum class CostGroup(val label: String) {
    FUEL("Kraftstoff/Strom"),
    MAINTENANCE("Wartung & Reparatur"),
    /** Versicherung und Kfz-Steuer; in der Statistik anteilig auf die Monate des Zeitraums verteilt. */
    FIXED("Versicherung & Steuer"),
    /** Rechnungen, die einem Unfall zugeordnet sind, abzüglich Erstattungen. */
    ACCIDENT("Unfall"),
    OTHER("Sonstiges"),
}

enum class CostCategory(val label: String, val group: CostGroup) {
    SERVICE("Service/Inspektion", CostGroup.MAINTENANCE),
    REPAIR("Reparatur", CostGroup.MAINTENANCE),
    PARTS("Teile", CostGroup.MAINTENANCE),
    TIRES("Reifen", CostGroup.MAINTENANCE),
    CARE("Pflege/Wäsche", CostGroup.OTHER),
    PARKING("Parken", CostGroup.OTHER),
    TOLL("Maut/Vignette", CostGroup.OTHER),
    ACCESSORIES("Zubehör", CostGroup.OTHER),
    OTHER("Sonstiges", CostGroup.OTHER),
}

enum class Execution(val label: String) {
    DIY("DIY"),
    WORKSHOP("Werkstatt"),
}

enum class EntryKind(val label: String) {
    FUEL("Tankung"),
    COST("Kosten"),
    INSURANCE("Versicherung"),
    TAX("Kfz-Steuer"),
    /** Der Unfall selbst (ohne Betrag); seine Kosten sind zugeordnete Kosten-Einträge. */
    ACCIDENT("Unfall"),
    /** Erstattung zu einem Unfall, als negativer Betrag. */
    REIMBURSEMENT("Erstattung"),
}

/** Wem ein Beleg gehört. */
enum class OwnerType {
    FUEL,
    COST,
    INSURANCE,
    TAX,
    ACCIDENT,
}

enum class Coverage(val label: String) {
    LIABILITY("Haftpflicht"),
    PARTIAL("Teilkasko"),
    COMPREHENSIVE("Vollkasko"),
}

enum class PaymentInterval(val label: String) {
    YEARLY("jährlich"),
    HALF_YEARLY("halbjährlich"),
    QUARTERLY("vierteljährlich"),
    MONTHLY("monatlich"),
}

enum class Fault(val label: String) {
    UNCLEAR("Ungeklärt"),
    OWN("Eigene Schuld"),
    OTHER("Fremde Schuld"),
    SHARED("Teilschuld"),
}

enum class AccidentStatus(val label: String) {
    OPEN("Offen"),
    IN_PROGRESS("In Regulierung"),
    CLOSED("Abgeschlossen"),
}

/** Art eines Termins mit üblicher Wiederholung als Vorschlag. */
enum class ReminderType(val label: String, val defaultRepeatMonths: Int?) {
    INSPECTION("HU/AU", 24),
    SERVICE("Service/Inspektion", 12),
    TIRES("Reifenwechsel", 6),
    INSURANCE("Versicherung", 12),
    TAX("Kfz-Steuer", 12),
    CUSTOM("Eigener Termin", null),
}
