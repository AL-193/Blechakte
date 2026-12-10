package de.blechakte.domain

import java.time.LocalDate

/**
 * Einheitliche Sicht auf alle Einträge eines Fahrzeugs (Tankungen, Kosten, Versicherung, Steuer, Unfälle).
 * Zeitleiste, Suche, Statistik und CSV-Export arbeiten nur auf dieser Liste.
 */
data class LedgerEntry(
    val id: String,
    val vehicleId: String,
    val kind: EntryKind,
    /** Buchungsdatum; bei Versicherung und Steuer der Beginn des Zeitraums. */
    val date: LocalDate,
    /** Ende des Zeitraums (Versicherung, Steuer). Die Statistik verteilt den Betrag von [date] bis hierhin. */
    val periodEnd: LocalDate? = null,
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
    val trailer: TrailerUse = TrailerUse.NONE,
    // Gemeinsam:
    val note: String = "",
    /** Rechnungspositionen (Kosten) als Text, für Suche und CSV. */
    val lineItemsText: String = "",
    val attachmentNames: List<String> = emptyList(),
    /** Per Texterkennung gelesener Text aller Belege des Eintrags, nur für die Suche. */
    val attachmentText: String = "",
    /** Bei mindestens einem Beleg ist die Texterkennung endgültig gescheitert. */
    val ocrFailed: Boolean = false,
    /** Zugehöriger Unfall: bei zugeordneten Kosten, Erstattungen und dem Unfall selbst. */
    val accidentId: String? = null,
) {
    val group: CostGroup
        get() = when {
            kind == EntryKind.FUEL -> CostGroup.FUEL
            kind == EntryKind.INSURANCE || kind == EntryKind.TAX -> CostGroup.FIXED
            accidentId != null -> CostGroup.ACCIDENT
            else -> category?.group ?: CostGroup.OTHER
        }

    val categoryLabel: String get() = if (kind == EntryKind.COST) category?.label.orEmpty() else kind.label

    /** Zählt dieser Eintrag in der Kostenrechnung? Tankkarten-Tankungen lassen sich ausschließen. */
    fun countsAsCost(includeExcluded: Boolean): Boolean = includeExcluded || !excludeFromCosts
}
