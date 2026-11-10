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
}

/** Wem ein Beleg gehört. Weitere Typen (Versicherung, Unfall …) kommen mit M2. */
enum class OwnerType {
    FUEL,
    COST,
}
