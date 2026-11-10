package de.blechakte.domain

import java.time.LocalDate

/**
 * Einheitliche Sicht auf alle Einträge eines Fahrzeugs (Tankungen und Kosten).
 * Zeitleiste, Suche, Statistik und CSV-Export arbeiten nur auf dieser Liste.
 */
data class LedgerEntry(
    val id: String,
    val vehicleId: String,
    val kind: EntryKind,
    val date: LocalDate,
    val odometerKm: Int?,
    /** Tankstelle bzw. Anbieter/Werkstatt. */
    val title: String,
    val amountCents: Long,
    /** Nur bei Kosten. */
    val category: CostCategory? = null,
    val execution: Execution? = null,
    // Nur bei Tankungen:
    val quantity: Double? = null,
    val unit: EnergyUnit? = null,
    val unitPriceMilli: Long? = null,
    val fullTank: Boolean = true,
    val missedPrevious: Boolean = false,
    val paymentMethod: PaymentMethod? = null,
    val fuelCard: String = "",
    val excludeFromCosts: Boolean = false,
    // Gemeinsam:
    val note: String = "",
    /** Rechnungspositionen (Kosten) als Text, für Suche und CSV. */
    val lineItemsText: String = "",
    val attachmentNames: List<String> = emptyList(),
) {
    val group: CostGroup get() = if (kind == EntryKind.FUEL) CostGroup.FUEL else category?.group ?: CostGroup.OTHER

    val categoryLabel: String get() = if (kind == EntryKind.FUEL) EntryKind.FUEL.label else category?.label.orEmpty()

    /** Zählt dieser Eintrag in der Kostenrechnung? Tankkarten-Tankungen lassen sich ausschließen. */
    fun countsAsCost(includeExcluded: Boolean): Boolean = includeExcluded || !excludeFromCosts
}
